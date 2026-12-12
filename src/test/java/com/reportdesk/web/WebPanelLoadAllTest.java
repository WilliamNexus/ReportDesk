/*
 * ReportDesk - Enterprise-grade player reporting and evidence system.
 * Copyright (C) 2026 William
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published
 * by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.reportdesk.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Guards the browser console's login-time loading against a permission regression. The server now
 * gates {@code /api/audit} (admin) and the watchlist/config endpoints (watch/config), so an account
 * with only a subset of permissions receives 403 for those reads. Previously {@code loadAll()}
 * fetched every collection inside one {@code Promise.all}; a single 403 rejected the whole batch,
 * leaving {@code boot}/{@code reports} unset and making a successful login look like a credential
 * error. A source guard keeps the optional reads isolated from the core ones.
 */
class WebPanelLoadAllTest {

  private static String panel() throws IOException {
    try (InputStream stream = WebPanelLoadAllTest.class.getResourceAsStream("/web/index.html")) {
      assertTrue(stream != null, "web/index.html must be bundled");
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /** Extracts the body of {@code async function loadAll()}. */
  private static String loadAll(String html) {
    int at = html.indexOf("async function loadAll()");
    assertTrue(at >= 0, "loadAll must exist in the console");
    int open = html.indexOf('{', at);
    int depth = 0;
    for (int i = open; i < html.length(); i++) {
      char c = html.charAt(i);
      if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) {
          return html.substring(at, i + 1);
        }
      }
    }
    return html.substring(at);
  }

  @Test
  void coreEndpointsAreLoadedTogether() throws IOException {
    String body = loadAll(panel());
    assertTrue(body.contains("Promise.all("), "core reads share one Promise.all");
    assertTrue(body.contains("api('/api/bootstrap')"), "bootstrap is a core read");
    assertTrue(body.contains("api('/api/snapshot')"), "snapshot is a core read");
  }

  @Test
  void permissionGatedReadsAreIsolatedAndDegradeToEmpty() throws IOException {
    String body = loadAll(panel());
    assertTrue(
        body.contains("api('/api/watchlist')"),
        "watchlist must still be fetched for accounts that have the permission");
    assertTrue(
        body.contains("api('/api/audit?page=1')"),
        "audit must still be fetched for accounts that have the permission");

    // The gated reads must not sit inside the core Promise.all batch: a 403 there would abort
    // bootstrap/snapshot. Assert each is wrapped in its own try/catch with an empty fallback.
    int coreBatchEnd = body.indexOf("]);", body.indexOf("Promise.all("));
    assertTrue(coreBatchEnd > 0, "core Promise.all batch must close");
    String gatedRegion = body.substring(coreBatchEnd + 3);
    assertTrue(
        gatedRegion.contains("api('/api/watchlist')")
            && gatedRegion.contains("catch (_) { watch = []; }"),
        "watchlist read must be isolated with an empty-array fallback");
    assertTrue(
        gatedRegion.contains("api('/api/audit?page=1')")
            && gatedRegion.contains("catch (_) { audit = []; }"),
        "audit read must be isolated with an empty-array fallback");

    // Guard against reintroducing the single-batch regression.
    assertFalse(
        body.contains("snapshot, watchlist, auditData"),
        "gated reads must not be destructured from the core Promise.all batch");
  }
}
