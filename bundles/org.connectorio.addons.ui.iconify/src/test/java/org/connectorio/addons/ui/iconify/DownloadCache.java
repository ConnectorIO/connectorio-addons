/*
 * Copyright (C) 2026-2026 ConnectorIO Sp. z o.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.connectorio.addons.ui.iconify;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;

/**
 * Simple file cache for downloaded resources.
 *
 * Resources are stored under given directory, using path of source URL as a key. Cache entries are considered fresh
 * for configured time-to-live. Failed downloads are retried, and in case if all attempts fail an expired cache entry is
 * used, if one exists.
 */
class DownloadCache {

  private static final int CONNECT_TIMEOUT_MS = 15_000;
  private static final int READ_TIMEOUT_MS = 60_000;
  private static final long[] RETRY_DELAYS_MS = {2_000, 5_000, 10_000};
  private static final long MAX_RETRY_AFTER_MS = 60_000;

  private final File directory;
  private final Duration ttl;
  private boolean sourceUnavailable;

  DownloadCache(File directory, Duration ttl) {
    this.directory = directory;
    this.ttl = ttl;
  }

  URL fetch(URL source) throws IOException {
    File cacheFile = new File(directory, source.getHost() + source.getPath());

    if (cacheFile.exists() && isFresh(cacheFile)) {
      System.out.println("Using cached " + cacheFile + " for " + source);
      return cacheFile.toURI().toURL();
    }

    if (sourceUnavailable && cacheFile.exists()) {
      // previous download exhausted all retries, do not delay build further with requests which will most likely fail
      System.err.println("WARNING: Source unavailable, using expired cache entry " + cacheFile + " for " + source);
      return cacheFile.toURI().toURL();
    }

    try {
      download(source, cacheFile.toPath());
      sourceUnavailable = false;
      return cacheFile.toURI().toURL();
    } catch (IOException e) {
      sourceUnavailable = true;
      if (cacheFile.exists()) {
        System.err.println("WARNING: Could not download " + source + " (" + e.getMessage() + "), using expired cache entry " + cacheFile);
        return cacheFile.toURI().toURL();
      }
      throw new IOException("Could not download " + source + " and no cached copy exists at " + cacheFile, e);
    }
  }

  private boolean isFresh(File file) {
    Instant modified = Instant.ofEpochMilli(file.lastModified());
    return Duration.between(modified, Instant.now()).compareTo(ttl) < 0;
  }

  private void download(URL source, Path target) throws IOException {
    Files.createDirectories(target.getParent());
    IOException last = null;
    for (int attempt = 0; attempt <= RETRY_DELAYS_MS.length; attempt++) {
      long delay = attempt < RETRY_DELAYS_MS.length ? RETRY_DELAYS_MS[attempt] : 0;
      try {
        System.out.println("Downloading " + source + (attempt > 0 ? " (attempt " + (attempt + 1) + ")" : ""));
        downloadOnce(source, target);
        return;
      } catch (RetryableException e) {
        last = e;
        if (e.retryAfterMs > 0) {
          delay = Math.max(delay, e.retryAfterMs);
        }
      } catch (IOException e) {
        last = e;
      }

      if (attempt < RETRY_DELAYS_MS.length) {
        System.err.println("WARNING: Download of " + source + " failed: " + last.getMessage() + ", retrying in " + delay + " ms");
        try {
          Thread.sleep(delay);
        } catch (InterruptedException ie) {
          Thread.currentThread().interrupt();
          throw new IOException("Interrupted while waiting to retry " + source, ie);
        }
      }
    }
    throw last;
  }

  private void downloadOnce(URL source, Path target) throws IOException {
    URLConnection connection = source.openConnection();
    connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
    connection.setReadTimeout(READ_TIMEOUT_MS);

    if (connection instanceof HttpURLConnection) {
      HttpURLConnection http = (HttpURLConnection) connection;
      int status = http.getResponseCode();
      if (status != HttpURLConnection.HTTP_OK) {
        String message = "Server returned HTTP response code: " + status + " for URL: " + source;
        http.disconnect();
        if (status == 429 || status >= 500) {
          throw new RetryableException(message, parseRetryAfter(http.getHeaderField("Retry-After")));
        }
        throw new IOException(message);
      }
    }

    // write into temporary file first, so interrupted download does not leave broken cache entry behind
    Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".part");
    try {
      try (InputStream stream = connection.getInputStream()) {
        Files.copy(stream, temp, StandardCopyOption.REPLACE_EXISTING);
      }
      try {
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  private static long parseRetryAfter(String value) {
    if (value == null) {
      return 0;
    }
    try {
      return Math.min(Long.parseLong(value.trim()) * 1000, MAX_RETRY_AFTER_MS);
    } catch (NumberFormatException e) {
      // HTTP-date form is not supported, fall back to default backoff
      return 0;
    }
  }

  static class RetryableException extends IOException {
    final long retryAfterMs;

    RetryableException(String message, long retryAfterMs) {
      super(message);
      this.retryAfterMs = retryAfterMs;
    }
  }

}
