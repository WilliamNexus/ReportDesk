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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.storage.AuditQuery;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Contract guards for R6 (Web console refinement): endpoints, permissions, config and UI. */
class WebR6ContractTest {

  private static final Path SERVER =
      Path.of("src", "main", "java", "com", "reportdesk", "web", "WebApiServer.java");

  private static final Path PANEL = Path.of("src", "main", "resources", "web", "index.html");

  private static final Path DOCS = Path.of("docs", "08-web-console.md");

  @Test
  void newEndpointsArePresentAndPermissionGated() throws IOException {
    String source = Files.readString(SERVER, StandardCharsets.UTF_8);

    assertTrue(source.contains("\"/api/metrics\".equals(path)"), "/api/metrics must exist");
    assertTrue(source.contains("\"/api/sessions\".equals(path)"), "/api/sessions must exist");
    assertTrue(
        source.contains("\"/api/sessions/revoke\".equals(path)"),
        "/api/sessions/revoke must exist");
    assertTrue(source.contains("\"/api/tasks\".equals(path)"), "/api/tasks must exist");
    assertTrue(
        source.contains("plugin.healthMetrics().snapshot()"),
        "health view must reuse the R1 metrics service and cache");

    String metricsBlock = block(source, "/api/metrics");
    assertTrue(metricsBlock.contains("require(session, \"admin\")"));
    String sessionsBlock = block(source, "/api/sessions");
    assertTrue(sessionsBlock.contains("require(session, \"admin\")"));
    String revokeBlock = block(source, "/api/sessions/revoke");
    assertTrue(revokeBlock.contains("require(session, \"admin\")"));
    assertTrue(source.contains("WEB_SESSION_REVOKE"), "session revocation must write an audit entry");
    String auditBlock = block(source, "/api/audit");
    assertTrue(auditBlock.contains("require(session, \"admin\")"));
    String exportBlock = block(source, "/api/export");
    assertTrue(exportBlock.contains("require(session, \"maintenance\")"));
    String tasksBlock = block(source, "/api/tasks");
    assertTrue(tasksBlock.contains("session.has(\"admin\")"), "tasks are owner-scoped unless admin");
  }

  @Test
  void defaultBindAndRateLimitsStayConfigDriven() {
    WebApiConfig defaults = loadWebApi(Map.of());
    assertEquals("127.0.0.1", defaults.bind());
    assertEquals(50, defaults.taskHistoryLimit());
    assertEquals(120, defaults.rateLimitPerMinute());
    assertEquals(
        1,
        loadWebApi(Map.of("web-api", Map.of("task-history-limit", -3))).taskHistoryLimit(),
        "invalid task history limit is clamped to the configured minimum with a warning");
    assertEquals(
        50,
        new WebApiConfig(
                true,
                "127.0.0.1",
                8888,
                List.of(),
                480,
                120,
                10,
                10,
                65_536,
                20,
                1_000,
                false,
                25,
                25,
                false,
                "",
                "",
                "",
                -3)
            .taskHistoryLimit(),
        "non-positive constructor value falls back to the default");
  }

  @Test
  void auditQueryParsesEpochIsoAndIgnoresInvalidBounds() {
    Map<String, String> valid =
        Map.of(
            "type", "WEB",
            "actor", "admin",
            "action", "WEB_CLOSE",
            "q", "spam",
            "from", "1700000000000",
            "to", "2023-11-14T22:13:20Z");
    AuditQuery query = WebApiServer.auditQuery(valid);
    assertEquals(AuditEntry.ActorType.WEB, query.actorType());
    assertEquals("admin", query.actor());
    assertEquals("WEB_CLOSE", query.action());
    assertEquals("spam", query.keyword());
    assertEquals(1_700_000_000_000L, query.fromMillis());
    assertEquals(1_700_000_000_000L, query.toMillis());

    AuditQuery ignored = WebApiServer.auditQuery(Map.of("from", "bad", "to", "-9", "type", "??"));
    assertEquals(0L, ignored.fromMillis());
    assertEquals(0L, ignored.toMillis());
    assertEquals(null, ignored.actorType());
    assertEquals("", WebApiServer.auditQuery(Map.of("action", "all")).action());
    assertEquals(0L, WebApiServer.parseTimeBound(null));
    assertEquals(0L, WebApiServer.parseTimeBound("nonsense"));
  }

  @Test
  void consoleUiExposesRefinementPanelsWithGracefulDegradation() throws IOException {
    String html = Files.readString(PANEL, StandardCharsets.UTF_8);
    for (String id :
        List.of(
            "id=\"auditActor\"",
            "id=\"auditRange\"",
            "id=\"auditAction\"",
            "id=\"healthPanel\"",
            "id=\"healthCards\"",
            "id=\"sessionPanel\"",
            "id=\"sessionBody\"",
            "id=\"taskBody\"")) {
      assertTrue(html.contains(id), () -> "missing R6 UI element: " + id);
    }
    assertTrue(html.contains("api('/api/metrics')"), "health view must call /api/metrics");
    assertTrue(html.contains("api('/api/sessions')"), "session view must call /api/sessions");
    assertTrue(html.contains("api('/api/tasks')"), "task panel must call /api/tasks");
    assertTrue(
        html.contains("catch (_) { health = null; }"),
        "restricted accounts must degrade the health panel, not fail login");
    assertTrue(
        html.contains("catch (_) { sessions = []; }"),
        "restricted accounts must degrade the session panel, not fail login");
    assertTrue(
        html.contains("else exportReports(filteredReports(), '当前可见')"),
        "export must gracefully degrade for accounts without maintenance permission");
  }

  @Test
  void documentationListsNewEndpoints() throws IOException {
    String doc = Files.readString(DOCS, StandardCharsets.UTF_8);
    for (String endpoint :
        List.of("/api/metrics", "/api/sessions", "/api/sessions/revoke", "/api/tasks")) {
      assertTrue(doc.contains(endpoint), () -> "docs/08 must document " + endpoint);
    }
    assertTrue(doc.contains("task-history-limit") || doc.contains("任务状态"));
  }

  /** Extracts a route branch up to its closing brace for permission assertions. */
  private static String block(String source, String endpoint) {
    int at = source.indexOf("\"" + endpoint + "\".equals(path)");
    assertTrue(at >= 0, "endpoint not found: " + endpoint);
    int open = source.indexOf('{', at);
    int depth = 0;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) {
          return source.substring(open, i + 1);
        }
      }
    }
    return source.substring(open);
  }

  private static WebApiConfig loadWebApi(Map<String, Object> root) {
    List<String> warnings = new java.util.ArrayList<>();
    WebApiConfig config = new ConfigLoader(warnings::add).load(new MapConfigSource(root)).webApi();
    assertNotNull(config);
    return config;
  }
}
