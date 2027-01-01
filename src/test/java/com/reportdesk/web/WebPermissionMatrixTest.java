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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * E3 regression guard for the embedded console's permission matrix. Every privileged endpoint must
 * stay coupled to its {@code require(session, ...)} gate, and only the small documented public
 * surface may be reachable before authentication.
 */
class WebPermissionMatrixTest {

  private static final Path SOURCE =
      Path.of("src/main/java/com/reportdesk/web/WebApiServer.java");
  private static final Path DOCS = Path.of("docs/08-web-console.md");

  private static final List<String> PUBLIC_BEFORE_AUTH =
      List.of(
          "/api/login",
          "/api/turnstile",
          "/api/health",
          "/api/i18n/languages",
          "/api/i18n/");

  /** Static route literal -> required permission node. */
  private static final Map<String, String> PRIVILEGED =
      Map.ofEntries(
          Map.entry("/api/metrics", "admin"),
          Map.entry("/api/sessions", "admin"),
          Map.entry("/api/sessions/revoke", "admin"),
          Map.entry("/api/reports/bulk-close", "close"),
          Map.entry("/api/audit", "admin"),
          Map.entry("/api/export", "maintenance"),
          Map.entry("/api/config", "config"),
          Map.entry("/api/config/set", "config"),
          Map.entry("/api/config/reload", "config"),
          Map.entry("/api/config/backups", "config"),
          Map.entry("/api/config/restore", "config"));

  /** Dynamic /api/reports/{id}/<action> switch branch -> required permission node. */
  private static final Map<String, String> REPORT_ACTIONS =
      Map.ofEntries(
          Map.entry("claim", "admin"),
          Map.entry("release", "admin"),
          Map.entry("reopen", "close"),
          Map.entry("delete", "delete"),
          Map.entry("close", "close"),
          Map.entry("assign", "assign"),
          Map.entry("transfer", "assign"),
          Map.entry("note", "admin"),
          Map.entry("reply", "admin"));

  @Test
  void unauthenticatedSurfaceIsExactlyTheDocumentedPublicEndpoints() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);
    int auth = source.indexOf("WebAuth.Session session = auth.authenticate(token);");
    assertTrue(auth > 0, "authentication boundary missing");
    String beforeAuth = source.substring(0, auth);

    for (String endpoint : PUBLIC_BEFORE_AUTH) {
      assertTrue(
          beforeAuth.contains("\"" + endpoint + "\""),
          endpoint + " must remain reachable before authentication");
    }
    // Authenticated-only routes must not appear ahead of the authentication boundary.
    assertTrue(!beforeAuth.contains("\"/api/audit\""));
    assertTrue(!beforeAuth.contains("\"/api/export\""));
    assertTrue(!beforeAuth.contains("\"/api/sessions\""));
    assertTrue(!beforeAuth.contains("\"/api/metrics\""));
    assertTrue(
        source.contains("sendJson(exchange, 401, Map.of(\"error\", \"unauthorized\"));"),
        "missing session must be rejected with 401");
  }

  @Test
  void everyPrivilegedEndpointIsCoupledToItsPermissionGate() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);
    String expected = "require(session, \"";

    for (Map.Entry<String, String> entry : PRIVILEGED.entrySet()) {
      assertTrue(
          routeBlock(source, entry.getKey()).contains(expected + entry.getValue() + "\")"),
          entry.getKey() + " must require " + entry.getValue());
    }
    assertEquals(11, PRIVILEGED.size(), "static permission matrix size changed unexpectedly");

    int watch = source.indexOf("private void watchRoutes(");
    assertTrue(watch > 0, "watchRoutes missing");
    int watchGate = source.indexOf("require(session, \"watch\");", watch);
    int firstWatchRoute = source.indexOf("\"/api/watchlist\".equals(path)", watch);
    assertTrue(
        watchGate > 0 && watchGate < firstWatchRoute,
        "/api/watchlist* must be gated by watch before any route branch");

    int maintenance = source.indexOf("private void maintenanceRoutes(");
    assertTrue(maintenance > 0, "maintenanceRoutes missing");
    int maintenanceGate = source.indexOf("require(session, \"maintenance\");", maintenance);
    int firstMaintenanceRoute = source.indexOf("\"/api/maintenance/purge\"", maintenance);
    assertTrue(
        maintenanceGate > 0 && maintenanceGate < firstMaintenanceRoute,
        "/api/maintenance/* must be gated by maintenance before any route branch");

    int fullEvidence = source.indexOf("\"full-evidence\".equals(segments[1])");
    assertTrue(fullEvidence > 0, "full-evidence route missing");
    assertTrue(
        blockAt(source, fullEvidence).contains(expected + "evidence\")"),
        "/api/reports/{id}/full-evidence must require evidence");

    int actionSwitch = source.indexOf("switch (action) {");
    assertTrue(actionSwitch > 0, "reportRoutes action switch missing");
    String switchSource = source.substring(actionSwitch, source.indexOf("\n  }", actionSwitch));
    for (Map.Entry<String, String> entry : REPORT_ACTIONS.entrySet()) {
      assertTrue(
          actionBlock(switchSource, entry.getKey()).contains(expected + entry.getValue() + "\")"),
          "/api/reports/{id}/" + entry.getKey() + " must require " + entry.getValue());
    }
    assertEquals(9, REPORT_ACTIONS.size(), "report action matrix size changed unexpectedly");
  }

  @Test
  void readEndpointsDocumentTheirOwnerScopingOrDegradation() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);
    String docs = Files.readString(DOCS, StandardCharsets.UTF_8);

    assertTrue(
        source.contains("tasks.snapshot(session.username(), session.has(\"admin\"))"),
        "/api/tasks must scope non-admin tasks to their owner");
    assertTrue(
        source.contains("if (session.has(\"config\"))"),
        "/api/bootstrap must gate the full config catalog");
    assertTrue(docs.contains("`/api/tasks`") && docs.contains("`/api/metrics`"));
    assertTrue(docs.contains("`/api/sessions/revoke`") && docs.contains("`/api/audit`"));
    assertTrue(docs.contains("`WEB_SESSION_REVOKE`"));
  }

  private static String actionBlock(String source, String action) {
    int at = source.indexOf("case \"" + action + "\"");
    if (at < 0) {
      at = source.indexOf(", \"" + action + "\"");
    }
    assertTrue(at >= 0, "action branch not found: " + action);
    return blockAt(source, at);
  }

  private static String blockAt(String source, int at) {
    int open = source.indexOf('{', at);
    assertTrue(open >= 0, "no block at offset " + at);
    int depth = 0;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (c == '{') {
        depth++;
      } else if (c == '}' && --depth == 0) {
        return source.substring(open, i + 1);
      }
    }
    return source.substring(open);
  }

  private static String routeBlock(String source, String endpoint) {
    int at = source.indexOf("\"" + endpoint + "\".equals(path)");
    assertTrue(at >= 0, "endpoint not found: " + endpoint);
    return blockAt(source, at);
  }
}
