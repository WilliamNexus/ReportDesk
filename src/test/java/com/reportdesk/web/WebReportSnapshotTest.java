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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for the stale-snapshot bug. {@code reportRoutes} captures a Report on the HTTP
 * worker thread, but the mutation runs later on the server thread via {@code callOnMain}. Writing
 * the captured snapshot back would silently undo a concurrent claim/close/reply. Every write route
 * must therefore re-read the current report inside the main-thread task via {@code currentReport}.
 */
class WebReportSnapshotTest {

  private static final Path SOURCE =
      Path.of("src", "main", "java", "com", "reportdesk", "web", "WebApiServer.java");

  @Test
  void writeRoutesReReadTheCurrentReportInsideTheMainThreadTask() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    String routes = body(source, "void reportRoutes(");

    // The helper itself must read from the in-memory repository on whatever thread calls it.
    String helper = body(source, "Report currentReport(");
    assertTrue(
        helper.contains("repository().get(id)"),
        "currentReport must read the live repository state");

    // Write operations (POST) must use the helper, never the HTTP-thread snapshot variable.
    for (String call :
        new String[] {
          ".claim(", ".release(", ".reopen(", ".delete(", ".close(", ".assign(", ".transfer(",
          ".addNote(", ".addReply("
        }) {
      int at = routes.indexOf(call);
      assertTrue(at >= 0, "write call not found: " + call);
      // Look at the statement/expression window following the call for a fresh read.
      int end = Math.min(routes.length(), at + 140);
      assertTrue(
          routes.substring(at, end).contains("currentReport(id)"),
          "write call " + call + " must operate on currentReport(id), not the stale snapshot");
    }
  }

  @Test
  void readOnlyRoutesMayUseTheCapturedSnapshot() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);
    String routes = body(source, "void reportRoutes(");

    // GET / report detail / full-evidence are read-only and intentionally use the snapshot; assert
    // the snapshot variable still exists so the guard above cannot pass by deleting it wholesale.
    assertTrue(routes.contains("Report report = found.get()"));
    assertFalse(routes.contains(".claim(report,"));
  }

  /** Returns the source of a method body located by its full signature prefix. */
  private static String body(String source, String signature) {
    int nameAt = source.indexOf(signature);
    assertTrue(nameAt >= 0, "method not found: " + signature);

    int open = source.indexOf('{', nameAt);
    assertTrue(open >= 0, "no body for " + signature);

    int depth = 0;
    boolean inString = false;
    boolean escaped = false;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (escaped) {
        escaped = false;
      } else if (inString) {
        if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
      } else if (c == '"') {
        inString = true;
      } else if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) return source.substring(open, i + 1);
      }
    }
    return source.substring(open);
  }
}
