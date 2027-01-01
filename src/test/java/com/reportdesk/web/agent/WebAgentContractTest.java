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

package com.reportdesk.web.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigKeys;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Structural contracts for the optional web admin LLM agent. */
class WebAgentContractTest {

  private static final Path SERVER =
      Path.of("src/main/java/com/reportdesk/web/WebApiServer.java");
  private static final Path PANEL = Path.of("src/main/resources/web/index.html");
  private static final Path CONFIG = Path.of("src/main/resources/config.yml");

  @Test
  void apiVersionRemains120AndAgentKeysAreRegistered() throws IOException {
    String descriptor =
        Files.readString(Path.of("src/main/resources/paper-plugin.yml"), StandardCharsets.UTF_8);
    assertTrue(descriptor.contains("api-version: '1.20'"));

    List<String> agentKeys =
        ConfigKeys.all().stream()
            .map(key -> key.path())
            .filter(path -> path.startsWith("web-api.agent."))
            .toList();
    assertEquals(16, agentKeys.size());
    String yaml = Files.readString(CONFIG, StandardCharsets.UTF_8);
    for (String key : agentKeys) {
      String leaf = key.substring("web-api.agent.".length());
      assertTrue(yaml.contains(leaf + ":"), () -> "config.yml missing " + key);
    }
    assertTrue(yaml.contains("  agent:\n"));
    assertTrue(yaml.contains("enabled: false"));
  }

  @Test
  void agentRoutesShortCircuitWhenDisabledAndGateAdminPermission() throws IOException {
    String source = Files.readString(SERVER, StandardCharsets.UTF_8);
    int method = source.indexOf("private void agentRoutes(");
    assertTrue(method > 0, "agentRoutes missing");
    String body = source.substring(method, source.indexOf("\n  }", method));

    int disabled = body.indexOf("if (!config.agent().enabled())");
    int forbidden = body.indexOf("require(session, \"admin\");");
    int firstRoute = body.indexOf("\"/api/agent\".equals(path)");
    assertTrue(disabled > 0 && forbidden > disabled && firstRoute > forbidden,
        "disabled short-circuit must precede admin gate and route branches");
    assertTrue(body.contains("sendJson(exchange, 404, Map.of(\"error\", \"agent_disabled\"))"));
    assertTrue(body.contains("WebAgentRuntime.RateLimitedException"));
    for (String endpoint : List.of("/api/agent", "/api/agent/chat", "/api/agent/command", "/api/agent/confirm", "/api/agent/undo", "/api/agent/reset")) {
      assertTrue(body.contains("\"" + endpoint + "\""), "missing " + endpoint);
    }
  }

  @Test
  void agentClassesPerformNoDirectFileOrDatabaseIo() throws IOException {
    List<String> forbidden =
        List.of("java/nio/file/Files", "java/io/FileInputStream", "java/io/FileOutputStream", "java/sql/");
    Path dir = Path.of("build/classes/java/main/com/reportdesk/web/agent");
    assertTrue(Files.isDirectory(dir), "compiled agent classes missing");
    try (var stream = Files.list(dir)) {
      List<Path> classes = stream.filter(p -> p.toString().endsWith(".class")).toList();
      assertTrue(classes.size() >= 4, "compiled agent classes missing");
      for (Path file : classes) {
        String constantPool =
            new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        for (String ref : forbidden) {
          assertFalse(constantPool.contains(ref), file.getFileName() + " must not reference " + ref);
        }
      }
    }
  }

  @Test
  void consoleExposesTheAgentWorkspaceAndEndpoints() throws IOException {
    String html = Files.readString(PANEL, StandardCharsets.UTF_8);
    for (String marker :
        List.of(
            "data-view=\"agent\"",
            "id=\"view-agent\"",
            "id=\"agentChat\"",
            "id=\"agentInput\"",
            "data-ag-confirm",
            "data-ag-undo",
            "id=\"agentCmdRef\"",
            "api('/api/agent')",
            "'/api/agent/chat'",
            "'/api/agent/command'",
            "api('/api/agent/confirm'",
            "api('/api/agent/undo'",
            "api('/api/agent/reset'",
            "web-api.agent.enabled")) {
      assertTrue(html.contains(marker), "console missing " + marker);
    }
  }
}
