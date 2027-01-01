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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.i18n.Messages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for the missing authorization on the two read-only bulk endpoints. Every other
 * mutating or data-rich route in {@code route(...)} is gated by {@code require(session, ...)}; the
 * audit trail and the full CSV export were the only two that read the complete repository/audit
 * log without any permission check, letting a restricted account exfiltrate data.
 *
 * <p>The checks are source guards in the spirit of {@code GuiBinaryCompatibilityTest}: a real HTTP
 * integration test needs a live plugin instance, but a source assertion is enough to keep the
 * require() call coupled to the endpoint definition.
 */
class WebApiAuthorizationTest {

  private static final Path SOURCE =
      Path.of("src", "main", "java", "com", "reportdesk", "web", "WebApiServer.java");

  @Test
  void auditEndpointRequiresAdminPermission() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    assertTrue(
        routeBlock(source, "/api/audit").contains("require(session, \"admin\")"),
        "/api/audit exposes the full audit log and must require the admin permission");
  }

  @Test
  void exportEndpointRequiresMaintenancePermission() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    assertTrue(
        routeBlock(source, "/api/export").contains("require(session, \"maintenance\")"),
        "/api/export exports all reports including IP hashes and must require the maintenance permission");
  }

  @Test
  void bootstrapGatesFullConfigCatalogOnConfigPermission() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    assertTrue(
        source.contains("if (session.has(\"config\"))")
            && source.contains("result.put(\"configKeys\", configKeysPayload"),
        "/api/bootstrap must only send the config catalog to sessions with the config permission");
    assertTrue(
        source.contains("result.put(\"publicConfig\", publicConfigPayload(config))"),
        "restricted sessions must receive only the non-sensitive public UI subset");

    String setBlock = routeBlock(source, "/api/config/set");
    assertTrue(
        setBlock.contains("key.get().secret() && ConfigKey.isMask(value)"),
        "/api/config/set must reject the masked placeholder for secret keys");
    assertTrue(
        setBlock.contains("configAuditDetail(key.get(), value)"),
        "/api/config/set must redact secret values from the audit log");
  }

  @Test
  void configPayloadsNeverLeakSecretValues() {

    String webhook = "https://discord.com/api/webhooks/123456789/SECRET-WEBHOOK-TOKEN";
    String secondary = "https://discord.com/api/webhooks/987654321/SECONDARY-WEBHOOK-TOKEN";
    String salt = "IP-HASH-SALT-SECRET-VALUE";
    String shared = "shared/report-journal";
    String llmKey = "sk-llm-agent-secret-token";
    List<String> secrets = List.of(webhook, secondary, salt, shared, llmKey);

    PluginConfig defaults = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));
    PluginConfig config =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of(
                        "notifications",
                        Map.of("webhook", Map.of("url", webhook, "secondary-url", secondary)),
                        "security",
                        Map.of("ip-hash-salt", salt),
                        "network",
                        Map.of("shared-directory", shared),
                        "web-api",
                        Map.of("agent", Map.of("api-key", llmKey)))));

    List<Map<String, Object>> keys =
        WebApiServer.configKeysPayload(config, defaults, Messages.empty());

    String payload = keys.toString();
    for (String secret : secrets) {
      assertFalse(payload.contains(secret), () -> "clear-text secret leaked in configKeys: " + secret);
    }

    for (Map<String, Object> item : keys) {
      if (Boolean.TRUE.equals(item.get("secret"))) {
        assertEquals(ConfigKey.MASK, item.get("value"), () -> "secret value not masked: " + item.get("path"));
        assertTrue(
            ConfigKey.MASK.equals(item.get("defaultValue"))
                || "".equals(item.get("defaultValue")),
            () -> "secret default must never be clear text: " + item.get("path"));
      }
    }

    Map<String, Object> publicConfig = WebApiServer.publicConfigPayload(config);

    assertEquals(ConfigKeys.PUBLIC_UI_KEYS.size(), publicConfig.size());
    for (String secret : secrets) {
      assertFalse(
          publicConfig.toString().contains(secret),
          () -> "clear-text secret leaked in publicConfig: " + secret);
    }
    for (String path : ConfigKeys.PUBLIC_UI_KEYS) {
      assertFalse(publicConfig.containsKey(path) && ConfigKeys.find(path).orElseThrow().secret());
    }
  }

  @Test
  void configAuditDetailRedactsSecretValuesOnly() {

    ConfigKey salt = ConfigKeys.find("security.ip-hash-salt").orElseThrow();
    ConfigKey serverName = ConfigKeys.find("server-name").orElseThrow();

    assertEquals(
        "security.ip-hash-salt = <redacted>",
        WebApiServer.configAuditDetail(salt, "SALT-VALUE"));
    assertEquals(
        "server-name = My Server",
        WebApiServer.configAuditDetail(serverName, "My Server"));
  }

  @Test
  void webUiMasksSecretInputsAndNeverSubmitsThePlaceholder() throws IOException {
    String html =
        Files.readString(Path.of("src", "main", "resources", "web", "index.html"), StandardCharsets.UTF_8);

    assertTrue(html.contains("type=\"password\""), "secret config inputs must use password fields");
    assertTrue(
        html.contains("if (d.secret && CFG[d.path] === '********') continue;"),
        "the web UI must never submit the masked placeholder back to /api/config/set");
  }

  /** Returns the source window from an endpoint's route branch up to its closing brace. */
  private static String routeBlock(String source, String endpoint) {
    int at = source.indexOf("\"" + endpoint + "\".equals(path)");
    assertTrue(at >= 0, "endpoint not found: " + endpoint);

    int open = source.indexOf('{', at);
    assertTrue(open >= 0, "no block for " + endpoint);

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
}
