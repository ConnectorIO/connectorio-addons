// Run with: node --test .github/workflows/scripts/backport-status.test.js
'use strict';

const test = require('node:test');
const assert = require('node:assert');
const {
  compareBranches, backportTargets, parseGitLog, scanBranches, addAncestors, addSubjects, indexBackportPrs, resolveCell, buildRows, render,
  withoutTimestamp, supportedBranches, mirrorBranches,
} = require('./backport-status.js').internal;

const DAY = 24 * 60 * 60 * 1000;
const NOW = Date.parse('2027-01-10T12:00:00Z');
const REPO = 'https://github.com/example/repo';

function source(number, labels, extra = {}) {
  return {
    number, title: `Change ${number}`, url: `${REPO}/pull/${number}`, merged: true, mergedAt: '2027-01-01T10:00:00Z',
    baseRefName: 'master', headRefName: `feature-${number}`, mergeCommit: `${number}`.padEnd(40, 'a'),
    labels, ...extra,
  };
}

function backport(number, sourceNumber, target, extra = {}) {
  return {
    number, url: `${REPO}/pull/${number}`, headRefName: `backport-pr${sourceNumber}-to-${target}`, state: 'OPEN',
    isDraft: false, merged: false, createdAt: new Date(NOW - DAY).toISOString(), ...extra,
  };
}

test('branches are sorted by version, newest first', () => {
  assert.deepStrictEqual(['3.0.x', '4.3.x', '3.10.x', '5.0.x', '4.0.x'].sort(compareBranches),
    ['5.0.x', '4.3.x', '4.0.x', '3.10.x', '3.0.x']);
});

test('targets are taken from backport labels only', () => {
  assert.deepStrictEqual(backportTargets(source(1, ['bug', 'backport-3.0.x', 'backport-', 'backport-4.3.x'])), ['3.0.x', '4.3.x']);
});

test('git log parsing finds cherry-pick trailers and conflict commits', () => {
  const full = 'b'.repeat(40);
  const log = [
    `${'1'.repeat(40)}\x1fFix thing\n\nSigned-off-by: X\n(cherry picked from commit ${full})\n\x1e`,
    `${'2'.repeat(40)}\x1fconflict: cherry-pick of ccccccc onto 3.0.x\n\x1e`,
    `${'3'.repeat(40)}\x1fUnrelated\n\x1e`,
  ].join('\n');
  const found = parseGitLog(log);
  assert.strictEqual(found.get(full), '1'.repeat(40));
  assert.strictEqual(found.get('bbbbbbb'), '1'.repeat(40));
  assert.strictEqual(found.get('ccccccc'), '2'.repeat(40));
  assert.strictEqual(found.get("subject:Fix thing"), "1".repeat(40));
  assert.strictEqual(found.get("subject:Unrelated"), "3".repeat(40));
  assert.strictEqual(found.size, 6);
});

test('missing branches are reported as null', () => {
  const result = scanBranches(['4.3.x', '9.9.x'], new Date(NOW), () => '', (branch) => branch !== '9.9.x');
  assert.ok(result.get('4.3.x') instanceof Map);
  assert.strictEqual(result.get('9.9.x'), null);
});

test('backport PR index prefers merged over open over closed', () => {
  const index = indexBackportPrs([
    backport(10, 1, '3.0.x', { state: 'CLOSED' }),
    backport(11, 1, '3.0.x', { state: 'MERGED', merged: true }),
    backport(12, 1, '3.0.x'),
    backport(13, 2, '3.0.x', { state: 'CLOSED' }),
    backport(14, 2, '3.0.x'),
    { number: 15, headRefName: 'feature-x', state: 'OPEN' },
  ]);
  assert.strictEqual(index.get('1:3.0.x').number, 11);
  assert.strictEqual(index.get('2:3.0.x').number, 14);
  assert.strictEqual(index.size, 2);
});

test('cell resolution covers all states', () => {
  const src = source(1, ['backport-3.0.x']);
  const onBranch = new Map([[src.mergeCommit, 'd'.repeat(40)]]);
  const commits = new Map([['3.0.x', new Map()], ['3.1.x', onBranch], ['9.9.x', null]]);
  const prs = (pr) => new Map(pr ? [[`1:${pr.target}`, pr]] : []);

  assert.strictEqual(resolveCell(src, '3.0.x', prs(backport(2, 1, '3.0.x', { merged: true, target: '3.0.x' })), commits).state, 'merged');
  assert.strictEqual(resolveCell(src, '3.0.x', prs(backport(2, 1, '3.0.x', { target: '3.0.x' })), commits).state, 'open');
  assert.strictEqual(resolveCell(src, '3.0.x', prs(backport(2, 1, '3.0.x', { isDraft: true, target: '3.0.x' })), commits).state, 'conflict');
  assert.strictEqual(resolveCell(src, '3.0.x', prs(backport(2, 1, '3.0.x', { state: 'CLOSED', target: '3.0.x' })), commits).state, 'closed');
  assert.strictEqual(resolveCell(src, '3.0.x', prs(), commits).state, 'missing');
  assert.deepStrictEqual(resolveCell(src, '3.1.x', prs(), commits), { state: 'merged', sha: 'd'.repeat(40) });
  // backported by hand while bot PR is still open or got closed
  assert.strictEqual(resolveCell(src, '3.1.x', prs(backport(2, 1, '3.1.x', { isDraft: true, target: '3.1.x' })), commits).sha, 'd'.repeat(40));
  assert.strictEqual(resolveCell(src, '3.1.x', prs(backport(2, 1, '3.1.x', { state: 'CLOSED', target: '3.1.x' })), commits).sha, 'd'.repeat(40));
  assert.deepStrictEqual(resolveCell(src, '9.9.x', prs(), commits), { state: 'missing', reason: 'no such branch' });
});

function fixture() {
  const sources = [
    source(1, ['backport-3.0.x', 'backport-4.3.x'], { mergedAt: '2027-01-05T10:00:00Z' }), // done
    source(2, ['backport-4.3.x'], { mergedAt: '2027-01-06T10:00:00Z' }), // in progress
    source(3, ['backport-3.0.x', 'backport-4.3.x'], { mergedAt: '2027-01-07T10:00:00Z', title: 'Pipe | and <tag>' }), // conflict
    source(4, ['backport-4.3.x'], { mergedAt: '2027-01-02T10:00:00Z' }), // stale open
    source(5, ['backport-3.0.x'], { mergedAt: '2027-01-03T10:00:00Z' }), // missing
  ];
  const backportPrs = indexBackportPrs([
    backport(11, 1, '3.0.x', { merged: true, state: 'MERGED' }),
    backport(21, 2, '4.3.x'),
    backport(31, 3, '3.0.x', { isDraft: true }),
    backport(32, 3, '4.3.x', { merged: true, state: 'MERGED' }),
    backport(41, 4, '4.3.x', { createdAt: new Date(NOW - 5 * DAY).toISOString() }),
  ]);
  const commits = new Map([
    ['3.0.x', new Map()],
    ['4.3.x', new Map([[sources[0].mergeCommit, 'e'.repeat(40)]])],
  ]);
  return buildRows(sources, backportPrs, commits, NOW);
}

test('rows are categorized and sorted by merge date', () => {
  const rows = fixture();
  assert.deepStrictEqual(rows.map((row) => [row.source.number, row.category]),
    [[3, 'attention'], [2, 'progress'], [1, 'done'], [5, 'attention'], [4, 'attention']]);
});

test('rendered issue lists problems first and links PRs and commits', () => {
  const body = render({ rows: fixture(), repoUrl: REPO, sinceDays: 365, now: NOW });
  const attention = body.indexOf('## Needs attention (3)');
  const progress = body.indexOf('## In progress (1)');
  const done = body.indexOf('## Done (1)');
  assert.ok(attention > 0 && attention < progress && progress < done, body);
  assert.match(body, /\| # \| Title \| PR \| 4\.3\.x \| 3\.0\.x \|\n\|---\|---\|---\|---\|---\|/);
  assert.match(body, /\| 3 \| Pipe \\\| and &lt;tag> \| \[PR\]\(https:\/\/github.com\/example\/repo\/pull\/3\) \| ✅ \[#32\]\(.*\) \| ⚠️ \[#31\]\(.*\) \|/);
  assert.match(body, /\| 4 \| .* \| 🔄 \[#41\]\(.*\) 5d \|  \|/);
  assert.match(body, /\| 5 \| .* \|  \| ⛔ missing \|/);
  assert.match(body, /\| 1 \| .* \| ✅ \[`eeeeeee`\]\(https:\/\/github.com\/example\/repo\/commit\/e{40}\) \| ✅ \[#11\]/);
  assert.match(body, /✅ merged: 3 · 🔄 open: 2 · ⚠️ conflict: 1 · ❌ closed: 0 · ⛔ missing: 1/);
});

test('oldest completed rows are dropped when body is too long', () => {
  const sources = [];
  const commits = new Map([['4.3.x', new Map()]]);
  for (let i = 1; i <= 50; i++) {
    const src = source(i, ['backport-4.3.x'], { mergedAt: `2026-12-${String(1 + (i % 28)).padStart(2, '0')}T00:00:00Z` });
    commits.get('4.3.x').set(src.mergeCommit, 'f'.repeat(40));
    sources.push(src);
  }
  const rows = buildRows(sources, new Map(), commits, NOW);
  const full = render({ rows, repoUrl: REPO, sinceDays: 30, now: NOW });
  const limited = render({ rows, repoUrl: REPO, sinceDays: 30, now: NOW, maxLength: Math.floor(full.length / 2) });
  assert.ok(limited.length <= full.length / 2);
  assert.match(limited, /_\d+ older completed rows omitted to fit issue size limit._/);
  assert.match(limited, /## Done \(50\)/);
  assert.doesNotMatch(full, /omitted/);
});

test('commits reachable from target branch count as present', () => {
  const src = source(1, ['backport-5.0.x', 'backport-4.3.x', 'backport-9.9.x']);
  const trailer = new Map([[src.mergeCommit, 'a'.repeat(40)]]);
  const commits = new Map([['5.0.x', new Map()], ['4.3.x', trailer], ['9.9.x', null]]);
  const checked = [];
  addAncestors([src], commits, (sha, branch) => {
    checked.push(branch);
    return branch === '5.0.x';
  });
  assert.strictEqual(commits.get('5.0.x').get(src.mergeCommit), src.mergeCommit);
  assert.strictEqual(commits.get('4.3.x').get(src.mergeCommit), 'a'.repeat(40));
  assert.deepStrictEqual(checked, ['5.0.x']); // trailer match and missing branch are not checked
});

test('issue comparison ignores timestamp but not content', () => {
  const rows = fixture();
  const a = render({ rows, repoUrl: REPO, sinceDays: 365, now: NOW });
  const b = render({ rows, repoUrl: REPO, sinceDays: 365, now: NOW + 60 * 1000 });
  assert.notStrictEqual(a, b);
  assert.strictEqual(withoutTimestamp(a), withoutTimestamp(b));
  assert.notStrictEqual(withoutTimestamp(a), withoutTimestamp(render({ rows: rows.slice(1), repoUrl: REPO, sinceDays: 365, now: NOW })));
});

test('commit with same subject counts as approximate match unless bot PR is still open', () => {
  const src = addSubjects([source(1, ['backport-3.0.x'])], () => 'Fix thing')[0];
  assert.strictEqual(src.subject, 'Fix thing');
  const commits = new Map([['3.0.x', parseGitLog(`${'9'.repeat(40)}\x1fFix thing\n\nSigned-off-by: X\n\x1e`)]]);
  assert.deepStrictEqual(resolveCell(src, '3.0.x', new Map(), commits), { state: 'merged', sha: '9'.repeat(40), approximate: true });
  const open = new Map([['1:3.0.x', backport(2, 1, '3.0.x', { isDraft: true })]]);
  assert.strictEqual(resolveCell(src, '3.0.x', open, commits).state, 'conflict');
  const other = addSubjects([source(2, ['backport-3.0.x'])], () => 'Other change')[0];
  assert.strictEqual(resolveCell(other, '3.0.x', new Map(), commits).state, 'missing');
  const rows = buildRows([src], new Map(), commits, NOW);
  assert.match(render({ rows, repoUrl: REPO, sinceDays: 30, now: NOW }), /✅≈ \[`9999999`\]/);
});

test('supported branches are release branches sorted newest first', () => {
  assert.deepStrictEqual(supportedBranches(['master', '2.x', '3.0.x', 'HEAD', '5.0.x', 'backport-pr1-to-3.0.x', '4.3.x', 'add-spotless']),
    ['5.0.x', '4.3.x', '3.0.x']);
  assert.deepStrictEqual([...mirrorBranches(['5.0.x', '4.3.x'], (branch) => branch === '5.0.x')], ['5.0.x']);
});

test('all supported branches are columns, unrequested ones only show where change is found', () => {
  const src = addSubjects([source(1, ['backport-3.0.x'], { baseRefName: 'master' })], () => 'Fix thing')[0];
  const released = addSubjects([source(2, ['backport-3.0.x'], { baseRefName: '4.3.x', mergedAt: '2027-01-02T10:00:00Z' })], () => 'Other')[0];
  const commits = new Map([
    ['4.3.x', new Map([[src.mergeCommit, 'a'.repeat(40)]])], // trailer, not requested
    ['4.2.x', parseGitLog(`${'b'.repeat(40)}\x1fFix thing\n\x1e`)], // subject only, not requested
    ['3.0.x', new Map()],
  ]);
  const branches = ['4.3.x', '4.2.x', '4.1.x', '3.0.x'];
  const rows = buildRows([src, released], new Map(), commits, NOW, { branches });
  const row = rows.find((r) => r.source.number === 1);
  assert.deepStrictEqual(Object.keys(row.cells), ['3.0.x']);
  assert.deepStrictEqual(row.present['4.3.x'], { state: 'merged', sha: 'a'.repeat(40) });
  assert.strictEqual(row.present['4.2.x'].approximate, true);
  assert.strictEqual(row.present['4.1.x'], undefined);
  assert.strictEqual(row.category, 'attention'); // only the requested (missing) 3.0.x counts
  const other = rows.find((r) => r.source.number === 2);
  assert.strictEqual(other.present['4.3.x'].pr, released); // base branch links the PR itself

  const body = render({ rows, branches, repoUrl: REPO, sinceDays: 30, now: NOW });
  assert.match(body, /\| # \| Title \| PR \| 4\.3\.x \| 4\.2\.x \| 4\.1\.x \| 3\.0\.x \|/);
  assert.match(body, /\| 1 \| Change 1 \| \[PR\]\(.*\) \| ✅ \[`aaaaaaa`\]\(.*\) \| ✅≈ \[`bbbbbbb`\]\(.*\) \|  \| ⛔ missing \|/);
  assert.match(body, /\| 2 \| Change 2 \| \[PR\]\(.*\) \| ✅ \[#2\]\(.*\/pull\/2\) \|  \|  \| ⛔ missing \|/);
  assert.match(body, /✅ merged: 0 · .* · ⛔ missing: 2/); // informational cells are not counted
});

test('mirror branch shows sync state and never needs attention', () => {
  const synced = source(1, ['backport-5.0.x'], { baseRefName: 'master' });
  const pending = source(2, [], { baseRefName: 'master', labels: ['backport-3.0.x'] });
  const onRelease = source(3, ['backport-3.0.x'], { baseRefName: '4.3.x' });
  const commits = new Map([['5.0.x', new Map([[synced.mergeCommit, synced.mergeCommit]])], ['3.0.x', new Map([[pending.mergeCommit, 'c'.repeat(40)], [onRelease.mergeCommit, 'd'.repeat(40)]])]]);
  const mirrors = new Set(['5.0.x']);
  const rows = buildRows([synced, pending, onRelease], new Map(), commits, NOW, { branches: ['5.0.x', '3.0.x'], mirrors });
  const byNumber = (n) => rows.find((r) => r.source.number === n);
  assert.deepStrictEqual(byNumber(1).cells, {}); // backport-5.0.x label is ignored for mirror
  assert.deepStrictEqual(byNumber(1).present['5.0.x'], { state: 'merged', sha: synced.mergeCommit });
  assert.strictEqual(byNumber(1).category, 'done');
  assert.deepStrictEqual(byNumber(2).present['5.0.x'], { state: 'unsynced' });
  assert.strictEqual(byNumber(2).category, 'done');
  assert.strictEqual(byNumber(3).present['5.0.x'], undefined); // change never went to master
  const body = render({ rows, branches: ['5.0.x', '3.0.x'], repoUrl: REPO, sinceDays: 30, now: NOW });
  assert.match(body, /\| 2 \| .* \| ⏳ not synced \| ✅ \[`ccccccc`\]/);
  assert.match(body, /## Needs attention \(0\)/);
});
