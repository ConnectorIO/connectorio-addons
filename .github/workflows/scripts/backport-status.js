/*
 * Builds overview of backports requested via `backport-<branch>` labels and publishes it as pinned issue.
 *
 * Sources of information:
 *  - merged pull requests with `backport-*` labels (requested targets),
 *  - pull requests created by backport workflow (head branch `backport-pr<N>-to-<target>`),
 *  - `(cherry picked from commit <sha>)` trailers on target branches, to catch backports made by hand.
 *
 * Invoked from actions/github-script, see .github/workflows/backport-status.yml.
 */
'use strict';

const { execFileSync } = require('child_process');

const LABEL_PREFIX = 'backport-';
const BACKPORT_HEAD = /^backport-pr(\d+)-to-(.+)$/;
const SUPPORTED_BRANCH = /^\d+\.\d+\.x$/;
const UNSYNCED = '⏳';
const CHERRY_PICK_TRAILER = /\(cherry picked from commit ([0-9a-f]{7,40})\)/g;
const CONFLICT_SUBJECT = /^conflict: cherry-pick of ([0-9a-f]{7,40}) onto /;
const ISSUE_LABEL = 'backport-status';
const ISSUE_TITLE = 'Backport status';
const MAX_BODY = 65000; // GitHub limit is 65536 characters
const STALE_OPEN_DAYS = 3;
const DAY_MS = 24 * 60 * 60 * 1000;

const STATE = {
  merged: '✅',
  open: '🔄',
  conflict: '⚠️',
  closed: '❌',
  missing: '⛔',
};

/** Sorts branch names by version, newest first (5.0.x, 4.3.x, ..., 3.0.x). */
function compareBranches(a, b) {
  const pa = a.split(/[^0-9]+/).filter(Boolean).map(Number);
  const pb = b.split(/[^0-9]+/).filter(Boolean).map(Number);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const diff = (pb[i] ?? -1) - (pa[i] ?? -1);
    if (diff !== 0) {
      return diff;
    }
  }
  return a.localeCompare(b);
}

function backportTargets(pr) {
  return pr.labels
    .filter((label) => label.startsWith(LABEL_PREFIX) && label.length > LABEL_PREFIX.length)
    .map((label) => label.substring(LABEL_PREFIX.length));
}

/**
 * Parses `git log --format=%H%x1f%B%x1e` output, returns map of source commit (full sha and 7 char prefix) to commit
 * on the branch which brought it. Subjects are indexed too (`subject:<first line>`, newest commit wins), to recognize
 * changes cherry-picked by hand without -x.
 */
function parseGitLog(output) {
  const found = new Map();
  for (const record of output.split('\x1e')) {
    const [sha, message] = record.trim().split('\x1f');
    if (!sha || message === undefined) {
      continue;
    }
    const subject = message.split('\n')[0].trim();
    if (subject && !found.has(`subject:${subject}`)) {
      found.set(`subject:${subject}`, sha);
    }
    const sources = [...message.matchAll(CHERRY_PICK_TRAILER)].map((match) => match[1]);
    const conflict = message.match(CONFLICT_SUBJECT);
    if (conflict) {
      sources.push(conflict[1]);
    }
    for (const source of sources) {
      found.set(source, sha);
      found.set(source.substring(0, 7), sha);
    }
  }
  return found;
}

function gitLog(branch, since) {
  return execFileSync('git', ['log', `origin/${branch}`, `--since=${since.toISOString()}`, '--format=%H%x1f%B%x1e'],
    { encoding: 'utf8', maxBuffer: 256 * 1024 * 1024 });
}

function branchExists(branch) {
  try {
    execFileSync('git', ['rev-parse', '--verify', '--quiet', `origin/${branch}`], { stdio: 'ignore' });
    return true;
  } catch (e) {
    return false;
  }
}

/** Returns map of target branch to map produced by parseGitLog. */
function scanBranches(targets, since, git = gitLog, exists = branchExists) {
  const result = new Map();
  for (const target of targets) {
    result.set(target, exists(target) ? parseGitLog(git(target, since)) : null);
  }
  return result;
}

function commitSubject(sha) {
  try {
    return execFileSync('git', ['log', '-1', '--format=%s', sha], { encoding: 'utf8' }).trim();
  } catch (e) {
    return null;
  }
}

/** Resolves subject of source merge commits, used for matching backports made without -x. */
function addSubjects(sources, subject = commitSubject) {
  for (const source of sources) {
    if (source.mergeCommit && source.subject === undefined) {
      source.subject = subject(source.mergeCommit);
    }
  }
  return sources;
}

function isAncestor(sha, branch) {
  try {
    execFileSync('git', ['merge-base', '--is-ancestor', sha, `origin/${branch}`], { stdio: 'ignore' });
    return true;
  } catch (e) {
    return false;
  }
}

function remoteBranches() {
  return execFileSync('git', ['for-each-ref', '--format=%(refname:lstrip=3)', 'refs/remotes/origin'], { encoding: 'utf8' })
    .split('\n').filter(Boolean);
}

/** Maintained release branches (3.0.x, 4.3.x, 5.0.x, ...), newest first. */
function supportedBranches(refs = remoteBranches()) {
  return refs.filter((ref) => SUPPORTED_BRANCH.test(ref)).sort(compareBranches);
}

function followsMaster(branch) {
  try {
    execFileSync('git', ['merge-base', '--is-ancestor', `origin/${branch}`, 'origin/master'], { stdio: 'ignore' });
    return true;
  } catch (e) {
    return false;
  }
}

/**
 * Branches which mirror master (head is part of master history, fast-forwarded from time to time, i.e. 5.0.x). Changes
 * reach them through synchronization with master, not through backports.
 */
function mirrorBranches(branches, isMirror = followsMaster) {
  return new Set(branches.filter((branch) => isMirror(branch)));
}

/**
 * Marks source commits reachable from scanned branches as present, i.e. when branch mirrors master or change was
 * merged there directly. Only checked for pairs which have no trailer match.
 */
function addAncestors(sources, commits, ancestor = isAncestor) {
  for (const source of sources) {
    if (!source.mergeCommit) {
      continue;
    }
    for (const target of commits.keys()) {
      const onBranch = commits.get(target);
      if (onBranch && !onBranch.has(source.mergeCommit) && ancestor(source.mergeCommit, target)) {
        onBranch.set(source.mergeCommit, source.mergeCommit);
      }
    }
  }
  return commits;
}

/** Indexes backport PRs by `<source number>:<target>`, preferring merged, then open, then most recent ones. */
function indexBackportPrs(prs) {
  const rank = (pr) => (pr.merged ? 2 : pr.state === 'OPEN' ? 1 : 0);
  const index = new Map();
  for (const pr of prs) {
    const match = pr.headRefName.match(BACKPORT_HEAD);
    if (!match) {
      continue;
    }
    const key = `${match[1]}:${match[2]}`;
    const current = index.get(key);
    if (!current || rank(pr) > rank(current) || (rank(pr) === rank(current) && pr.createdAt > current.createdAt)) {
      index.set(key, pr);
    }
  }
  return index;
}

function resolveCell(source, target, backportPrs, commits) {
  const pr = backportPrs.get(`${source.number}:${target}`);
  if (pr && pr.merged) {
    return { state: 'merged', pr };
  }
  // commit present on branch wins over bot PR which is still open or was closed (change was backported by hand)
  const onBranch = commits.get(target);
  const sha = source.mergeCommit && onBranch && onBranch.get(source.mergeCommit);
  if (sha) {
    return { state: 'merged', sha };
  }
  // weaker match: commit with identical subject, i.e. cherry-picked by hand without -x
  const similar = source.subject && onBranch && onBranch.get(`subject:${source.subject}`);
  if (similar && !(pr && pr.state === 'OPEN')) {
    return { state: 'merged', sha: similar, approximate: true };
  }
  if (pr) {
    if (pr.state === 'OPEN') {
      return { state: pr.isDraft ? 'conflict' : 'open', pr };
    }
    return { state: 'closed', pr };
  }
  return { state: 'missing', reason: onBranch === null ? 'no such branch' : undefined };
}

function categorize(cells, now) {
  const values = Object.values(cells);
  const stale = (cell) => cell.state === 'open' && now - new Date(cell.pr.createdAt).getTime() > STALE_OPEN_DAYS * DAY_MS;
  if (values.some((cell) => ['conflict', 'closed', 'missing'].includes(cell.state) || stale(cell))) {
    return 'attention';
  }
  if (values.some((cell) => cell.state === 'open')) {
    return 'progress';
  }
  return 'done';
}

/**
 * Informational cell for branch without requested backport (or mirror branch): shows where the change is, but does not
 * influence row category nor counts.
 */
function presenceCell(source, branch, commits, mirrors) {
  const onBranch = commits.get(branch);
  if (mirrors.has(branch)) {
    if (onBranch && source.mergeCommit && onBranch.get(source.mergeCommit)) {
      return { state: 'merged', sha: onBranch.get(source.mergeCommit) };
    }
    return source.baseRefName === 'master' ? { state: 'unsynced' } : null;
  }
  if (source.baseRefName === branch) {
    return { state: 'merged', pr: source };
  }
  if (!onBranch) {
    return null;
  }
  const sha = source.mergeCommit && onBranch.get(source.mergeCommit);
  if (sha) {
    return { state: 'merged', sha };
  }
  const similar = source.subject && onBranch.get(`subject:${source.subject}`);
  return similar ? { state: 'merged', sha: similar, approximate: true } : null;
}

function buildRows(sources, backportPrs, commits, now, { branches = [], mirrors = new Set() } = {}) {
  return sources
    .map((source) => {
      const cells = {};
      for (const target of backportTargets(source)) {
        if (!mirrors.has(target)) {
          cells[target] = resolveCell(source, target, backportPrs, commits);
        }
      }
      const present = {};
      for (const branch of branches) {
        const cell = cells[branch] ? null : presenceCell(source, branch, commits, mirrors);
        if (cell) {
          present[branch] = cell;
        }
      }
      return { source, cells, present, category: categorize(cells, now) };
    })
    .sort((a, b) => b.source.mergedAt.localeCompare(a.source.mergedAt));
}

function escape(text) {
  return text.replace(/\|/g, '\\|').replace(/</g, '&lt;').replace(/\r?\n/g, ' ');
}

function renderCell(cell, repoUrl, now) {
  if (!cell) {
    return '';
  }
  if (cell.state === 'unsynced') {
    return `${UNSYNCED} not synced`;
  }
  const symbol = STATE[cell.state];
  if (cell.pr) {
    let text = `${symbol} [#${cell.pr.number}](${cell.pr.url})`;
    if (cell.state === 'open') {
      const days = Math.floor((now - new Date(cell.pr.createdAt).getTime()) / DAY_MS);
      text += ` ${days}d`;
    }
    return text;
  }
  if (cell.sha) {
    return `${symbol}${cell.approximate ? '≈' : ''} [\`${cell.sha.substring(0, 7)}\`](${repoUrl}/commit/${cell.sha})`;
  }
  return `${symbol} ${cell.reason || 'missing'}`;
}

function renderTable(rows, branches, repoUrl, now) {
  const lines = [
    `| # | Title | PR | ${branches.join(' | ')} |`,
    `|---|---|---|${branches.map(() => '---').join('|')}|`,
  ];
  for (const row of rows) {
    const { source } = row;
    // plain number, GitHub turns #<number> into a link on its own
    const cells = branches.map((branch) => renderCell(row.cells[branch] || (row.present || {})[branch], repoUrl, now));
    lines.push(`| ${source.number} | ${escape(source.title)} | [PR](${source.url}) | ${cells.join(' | ')} |`);
  }
  return lines.join('\n');
}

/** Columns: supported branches plus any requested target outside of them (i.e. label for removed branch). */
function render({ rows, branches = [], repoUrl, sinceDays, now = Date.now(), maxLength = MAX_BODY }) {
  const columns = [...new Set([...branches, ...rows.flatMap((row) => Object.keys(row.cells))])].sort(compareBranches);
  const counts = {};
  for (const row of rows) {
    for (const cell of Object.values(row.cells)) {
      counts[cell.state] = (counts[cell.state] || 0) + 1;
    }
  }
  const byCategory = (category) => rows.filter((row) => row.category === category);
  const attention = byCategory('attention');
  const progress = byCategory('progress');
  let done = byCategory('done');

  const build = (omitted) => {
    const parts = [
      `Automatically generated overview of backports requested with \`${LABEL_PREFIX}<branch>\` labels on pull requests merged within last ${sinceDays} days. Do not edit, changes are overwritten.`,
      '',
      `Last changed ${new Date(now).toISOString()} · ${Object.keys(STATE).map((state) => `${STATE[state]} ${state}: ${counts[state] || 0}`).join(' · ')}`,
      '',
      `Legend: ${STATE.merged} merged (PR or commit found on branch) · ${STATE.merged}≈ commit with same subject found (cherry-picked without -x) · ${STATE.open} backport PR open · ${STATE.conflict} draft PR with conflicts to resolve · ${STATE.closed} backport PR closed without merge · ${STATE.missing} nothing found for requested branch · ${UNSYNCED} on master, waiting for next sync of mirror branch · empty: not requested and not found on branch. Only requested (labelled) branches count towards status, other cells show where the change is found.`,
      '',
      `## Needs attention (${attention.length})`,
      '',
      attention.length ? renderTable(attention, columns, repoUrl, now) : '_Nothing to do._',
      '',
      `## In progress (${progress.length})`,
      '',
      progress.length ? renderTable(progress, columns, repoUrl, now) : '_No open backports._',
      '',
      `## Done (${done.length + omitted})`,
      '',
    ];
    if (done.length) {
      parts.push('<details><summary>Show completed backports</summary>', '', renderTable(done, columns, repoUrl, now), '', '</details>', '');
    }
    if (omitted) {
      parts.push(`_${omitted} older completed rows omitted to fit issue size limit._`, '');
    }
    return parts.join('\n');
  };

  let omitted = 0;
  let body = build(omitted);
  while (body.length > maxLength && done.length) {
    done = done.slice(0, -1);
    omitted++;
    body = build(omitted);
  }
  return body;
}

const PR_QUERY = `
query($owner: String!, $repo: String!, $after: String) {
  repository(owner: $owner, name: $repo) {
    pullRequests(first: 100, after: $after, states: [OPEN, CLOSED, MERGED], orderBy: {field: UPDATED_AT, direction: DESC}) {
      pageInfo { hasNextPage endCursor }
      nodes {
        number title url state isDraft merged mergedAt createdAt updatedAt baseRefName headRefName
        mergeCommit { oid }
        labels(first: 50) { nodes { name } }
      }
    }
  }
}`;

/** Fetches pull requests updated since given date (merged PRs are updated when merged or labelled). */
async function fetchPullRequests(github, owner, repo, since) {
  const result = [];
  let after = null;
  for (;;) {
    const response = await github.graphql(PR_QUERY, { owner, repo, after });
    const page = response.repository.pullRequests;
    let reachedEnd = false;
    for (const node of page.nodes) {
      if (new Date(node.updatedAt) < since) {
        reachedEnd = true;
        break;
      }
      result.push({
        ...node,
        mergeCommit: node.mergeCommit ? node.mergeCommit.oid : null,
        labels: node.labels.nodes.map((label) => label.name),
      });
    }
    if (reachedEnd || !page.pageInfo.hasNextPage) {
      return result;
    }
    after = page.pageInfo.endCursor;
  }
}

/** Timestamp changes on every run, ignore it so issue is edited only when overview changes. */
function withoutTimestamp(body) {
  return (body || '').replace(/^Last changed \S+ /m, '');
}

async function upsertIssue(github, core, owner, repo, body) {
  const { data: issues } = await github.rest.issues.listForRepo({ owner, repo, labels: ISSUE_LABEL, state: 'open', per_page: 1 });
  if (issues.length) {
    const issue = issues[0];
    if (withoutTimestamp(issue.body) === withoutTimestamp(body)) {
      core.info(`Issue #${issue.number} is up to date`);
      return issue;
    }
    await github.rest.issues.update({ owner, repo, issue_number: issue.number, body });
    core.info(`Updated issue #${issue.number}`);
    return issue;
  }

  try {
    await github.rest.issues.createLabel({ owner, repo, name: ISSUE_LABEL, color: '0e8a16', description: 'Automatically maintained backport overview' });
  } catch (e) {
    if (e.status !== 422) { // already exists
      throw e;
    }
  }
  const { data: issue } = await github.rest.issues.create({ owner, repo, title: ISSUE_TITLE, body, labels: [ISSUE_LABEL] });
  core.info(`Created issue #${issue.number}`);
  try {
    await github.graphql('mutation($id: ID!) { pinIssue(input: {issueId: $id}) { issue { number } } }', { id: issue.node_id });
  } catch (e) {
    core.warning(`Could not pin issue #${issue.number}, pin it manually: ${e.message}`);
  }
  return issue;
}

async function main({ github, context, core }) {
  const { owner, repo } = context.repo;
  const sinceDays = parseInt(process.env.SINCE_DAYS || '365', 10);
  const dryRun = process.env.DRY_RUN === 'true';
  const now = Date.now();
  const since = new Date(now - sinceDays * DAY_MS);

  const prs = await fetchPullRequests(github, owner, repo, since);
  const sources = prs.filter((pr) => pr.merged && new Date(pr.mergedAt) >= since
    && !BACKPORT_HEAD.test(pr.headRefName) && backportTargets(pr).length);
  const backportPrs = indexBackportPrs(prs);
  const targets = [...new Set(sources.flatMap(backportTargets))].sort(compareBranches);
  const branches = supportedBranches();
  const mirrors = mirrorBranches(branches);
  core.info(`Found ${sources.length} pull requests with backport labels for ${targets.join(', ')} and ${backportPrs.size} backport pull requests`);
  core.info(`Supported branches: ${branches.join(', ')}, mirrors of master: ${[...mirrors].join(', ') || 'none'}`);

  const scanned = [...new Set([...branches, ...targets])];
  const commits = addAncestors(sources, scanBranches(scanned, since));
  addSubjects(sources);
  const rows = buildRows(sources, backportPrs, commits, now, { branches, mirrors });
  const body = render({ rows, branches, repoUrl: `${context.serverUrl}/${owner}/${repo}`, sinceDays, now });

  await core.summary.addRaw(body).write();
  if (dryRun) {
    core.info('Dry run, issue not updated');
    return;
  }
  await upsertIssue(github, core, owner, repo, body);
}

module.exports = main;
module.exports.internal = {
  compareBranches, backportTargets, parseGitLog, scanBranches, addAncestors, addSubjects, indexBackportPrs, resolveCell, categorize,
  supportedBranches, mirrorBranches, presenceCell, buildRows, render,
  withoutTimestamp,
};
