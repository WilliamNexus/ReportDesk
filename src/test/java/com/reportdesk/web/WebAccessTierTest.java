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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.web.WebApiConfig.WebAccount;
import com.reportdesk.web.agent.WebAgentBridge;
import com.reportdesk.web.agent.WebAgentCommands;
import com.reportdesk.web.agent.WebAgentTools;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Guards the three-tier permission system across config, sessions, HTTP gate and agent tools. */
class WebAccessTierTest {

  private static final String HASH = WebAuth.digest("pw");
  private static final Path SERVER = Path.of("src/main/java/com/reportdesk/web/WebApiServer.java");
  private static final Path PANEL = Path.of("src/main/resources/web/index.html");

  @Test
  void tierParsingAndLegacyPermissionDerivation() {
    assertEquals(WebAccessTier.READONLY, WebAccessTier.from("readonly"));
    assertEquals(WebAccessTier.OPERATOR, WebAccessTier.from(" OPERATOR "));
    assertEquals(WebAccessTier.FULL, WebAccessTier.from("full"));
    assertNull(WebAccessTier.from("superadmin"));
    assertNull(WebAccessTier.from(null));

    assertEquals(WebAccessTier.READONLY, WebAccessTier.fromPermissions(Set.of("evidence", "watch")));
    assertEquals(WebAccessTier.OPERATOR, WebAccessTier.fromPermissions(Set.of("admin", "close")));
    assertEquals(WebAccessTier.FULL, WebAccessTier.fromPermissions(Set.of("config")));
    assertEquals(WebAccessTier.FULL, WebAccessTier.fromPermissions(Set.of("maintenance")));
    assertEquals(WebAccessTier.FULL, WebAccessTier.fromPermissions(Set.of("delete")));
    assertEquals(WebAccessTier.READONLY, WebAccessTier.fromPermissions(Set.of()));
  }

  @Test
  void configLoaderReadsTierAndKeepsLegacyAccountsWorking() {
    List<String> warnings = new ArrayList<>();
    PluginConfig config =
        new ConfigLoader(warnings::add)
            .load(
                new MapConfigSource(
                    Map.of(
                        "web-api",
                        Map.of(
                            "accounts",
                            Map.of(
                                "viewer",
                                Map.of("tier", "readonly", "password-sha256", HASH),
                                "operator",
                                Map.of("tier", "operator", "password-sha256", HASH),
                                "admin",
                                Map.of("tier", "full", "password-sha256", HASH),
                                "legacy_op",
                                Map.of("password-sha256", HASH, "permissions", List.of("admin", "close")),
                                "legacy_full",
                                Map.of("password-sha256", HASH, "permissions", List.of("config")),
                                "invalid_tier",
                                Map.of("tier", "root", "password-sha256", HASH, "permissions", List.of("admin")))))));

    Map<String, WebAccount> accounts = new java.util.LinkedHashMap<>();
    for (WebAccount account : config.webApi().users()) {
      accounts.put(account.username(), account);
      assertTrue(account.valid(), account.username() + " should be valid");
    }
    assertEquals(6, accounts.size());
    assertEquals(WebAccessTier.READONLY, accounts.get("viewer").tier());
    assertEquals(WebAccessTier.OPERATOR, accounts.get("operator").tier());
    assertEquals(WebAccessTier.FULL, accounts.get("admin").tier());
    assertEquals(WebAccessTier.OPERATOR, accounts.get("legacy_op").tier());
    assertEquals(WebAccessTier.FULL, accounts.get("legacy_full").tier());
    assertEquals(WebAccessTier.OPERATOR, accounts.get("invalid_tier").tier());
    // Tier-only accounts receive all read permission nodes; the tier caps writes.
    assertEquals(WebApiConfig.VALID_PERMISSIONS, accounts.get("viewer").permissions());
    assertTrue(warnings.stream().anyMatch(w -> w.contains("invalid_tier") && w.contains("tier")));
  }

  @Test
  void authCarriesTierIntoSessionViewsAndStreamToken() {
    WebApiConfig cfg =
        new WebApiConfig(
            true,
            "127.0.0.1",
            8888,
            List.of(
                new WebAccount("viewer", HASH, Set.of(), WebAccessTier.READONLY),
                new WebAccount("admin", HASH, Set.of(), WebAccessTier.FULL)),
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
            "");
    AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    WebAuth auth = new WebAuth(cfg, clock::get);
    String viewerToken = auth.login("viewer", "pw", "127.0.0.1").token();
    String adminToken = auth.login("admin", "pw", "127.0.0.1").token();

    assertEquals(WebAccessTier.READONLY, auth.authenticate(viewerToken).tier());
    assertEquals(WebAccessTier.FULL, auth.authenticate(adminToken).tier());
    String streamToken = auth.issueStreamToken(viewerToken);
    assertNotNull(streamToken);
    assertEquals(WebAccessTier.READONLY, auth.authenticateStream(streamToken).tier());

    List<WebAuth.SessionView> views = auth.sessionViews(viewerToken);
    assertEquals(2, views.size());
    assertTrue(views.stream().anyMatch(v -> v.username().equals("viewer") && v.tier() == WebAccessTier.READONLY));
    assertTrue(views.stream().anyMatch(v -> v.username().equals("admin") && v.tier() == WebAccessTier.FULL));
  }

  @Test
  void httpGateCapsMutationsByTier() {
    WebAccessTier ro = WebAccessTier.READONLY;
    WebAccessTier op = WebAccessTier.OPERATOR;
    WebAccessTier full = WebAccessTier.FULL;

    for (String path :
        List.of("/api/audit", "/api/metrics", "/api/sessions", "/api/config", "/api/agent", "/api/export")) {
      assertTrue(ro.allowsRequest("GET", path), "readonly must read " + path);
      assertTrue(op.allowsRequest("GET", path), "operator must read " + path);
      assertTrue(full.allowsRequest("GET", path), "full must read " + path);
    }
    assertTrue(ro.allowsRequest("POST", "/api/logout"));
    assertTrue(ro.allowsRequest("POST", "/api/stream-token"));

    for (String path :
        List.of(
            "/api/config/set",
            "/api/config/reload",
            "/api/config/restore",
            "/api/maintenance/purge",
            "/api/maintenance/backup",
            "/api/maintenance/clear-all",
            "/api/sessions/revoke",
            "/api/export",
            "/api/reports/1/delete",
            "/api/reports/bulk-close",
            "/api/watchlist",
            "/api/agent/chat",
            "/api/agent/confirm",
            "/api/agent/undo")) {
      assertFalse(ro.allowsRequest("POST", path), "readonly must not POST " + path);
    }
    assertFalse(ro.allowsRequest("DELETE", "/api/watchlist/Steve"));
    assertFalse(op.allowsRequest("POST", "/api/config/set"));
    assertFalse(op.allowsRequest("POST", "/api/config/reload"));
    assertFalse(op.allowsRequest("POST", "/api/maintenance/purge"));
    assertFalse(op.allowsRequest("POST", "/api/sessions/revoke"));
    assertFalse(op.allowsRequest("POST", "/api/export"));
    assertFalse(op.allowsRequest("POST", "/api/reports/1/delete"));
    assertFalse(op.allowsRequest("POST", "/api/agent/confirm"));
    assertFalse(op.allowsRequest("POST", "/api/agent/undo"));
    assertTrue(op.allowsRequest("DELETE", "/api/watchlist/Steve"), "operator may manage watchlist");

    assertTrue(op.allowsRequest("POST", "/api/reports/1/claim"));
    assertTrue(op.allowsRequest("POST", "/api/reports/1/close"));
    assertTrue(op.allowsRequest("POST", "/api/reports/1/note"));
    assertTrue(op.allowsRequest("POST", "/api/reports/bulk-close"));
    assertTrue(op.allowsRequest("POST", "/api/watchlist"));
    assertTrue(op.allowsRequest("POST", "/api/agent/chat"));
    assertTrue(full.allowsRequest("POST", "/api/config/set"));
    assertTrue(full.allowsRequest("POST", "/api/maintenance/purge"));
    assertTrue(full.allowsRequest("POST", "/api/reports/1/delete"));
    assertTrue(full.allowsRequest("POST", "/api/agent/confirm"));
  }

  @Test
  void agentToolsAndCommandsRespectTier() throws Exception {
    TierBridge readonly = new TierBridge(WebAccessTier.READONLY);
    TierBridge operator = new TierBridge(WebAccessTier.OPERATOR);
    TierBridge full = new TierBridge(WebAccessTier.FULL);

    List<String> roTools = WebAgentTools.permitted(readonly).stream().map(WebAgentTools.ToolSpec::name).toList();
    assertEquals(8, roTools.size(), "readonly may only use insight tools");
    assertTrue(roTools.contains("get_config"));
    assertFalse(roTools.contains("claim_report"));

    List<String> opTools = WebAgentTools.permitted(operator).stream().map(WebAgentTools.ToolSpec::name).toList();
    assertTrue(opTools.contains("claim_report"));
    assertTrue(opTools.contains("watch_player"));
    assertFalse(opTools.contains("bulk_close"), "destructive tools stay full-access");
    assertFalse(opTools.contains("set_config"));
    assertFalse(opTools.contains("reload_config"));

    assertTrue(WebAgentTools.permitted(full).stream()
        .anyMatch(s -> "set_config".equals(s.name())));

    assertEquals("get_config", WebAgentCommands.parse("/config", operator).tool(),
        "operator may read configuration");
    assertEquals("claim_report", WebAgentCommands.parse("/claim 1", operator).tool());
    assertTrue(WebAgentCommands.parse("/setconfig debug.log-level DEBUG", operator).message()
        .contains("权限档位不允许"));
    assertTrue(WebAgentCommands.parse("/claim 1", readonly).message()
        .contains("权限档位不允许"));
    assertTrue(WebAgentCommands.helpText(readonly).contains("/overview"));
    assertFalse(WebAgentCommands.helpText(readonly).contains("/claim"));
    assertTrue(WebAgentCommands.helpText(operator).contains("/claim"));
    assertFalse(WebAgentCommands.helpText(operator).contains("/setconfig"));

    // Direct tool execution is also guarded, not just catalogue visibility.
    assertFalse(WebAgentTools.execute("claim_report", null, readonly).ok());
    assertFalse(WebAgentTools.execute("set_config", null, operator).ok());
    assertTrue(WebAgentTools.payload(readonly).stream()
        .noneMatch(m -> Boolean.TRUE.equals(m.get("allowed")) && !"insight".equals(m.get("group"))));
  }

  @Test
  void serverAndPanelEnforceTierAcrossConsole() throws Exception {
    String server = Files.readString(SERVER);
    String panel = Files.readString(PANEL);
    assertTrue(server.contains("if (!session.tier().allowsRequest(method, path))"));
    assertTrue(server.contains("response.put(\"tier\""));
    assertTrue(server.contains("public WebAccessTier tier()"));
    assertTrue(panel.contains("function applyTierUi()"));
    assertTrue(panel.contains("data-tier-write=\"config\""));
    assertTrue(panel.contains("data-tier-write=\"maintenance\""));
    assertTrue(panel.contains("const TIER_LABELS ="));
  }

  /** Bridge double with an explicit console tier; unused services stay null. */
  private static final class TierBridge implements WebAgentBridge {
    private final WebAccessTier tier;
    private final Set<String> permissions = WebApiConfig.VALID_PERMISSIONS;

    TierBridge(WebAccessTier tier) {
      this.tier = tier;
    }

    @Override public WebAccessTier tier() { return tier; }
    @Override public boolean has(String permission) { return permissions.contains(permission); }
    @Override public void require(String permission) {
      if (!has(permission)) throw new ForbiddenException(permission);
    }
    @Override public <T> T onMain(Callable<T> task) { throw new UnsupportedOperationException(); }
    @Override public ReportRepository repository() { return null; }
    @Override public PluginConfig config() { return null; }
    @Override public com.reportdesk.service.ReportService reportService() { return null; }
    @Override public com.reportdesk.service.ConfigEditService configEditor() { return null; }
    @Override public com.reportdesk.service.WatchlistService watchlist() { return null; }
    @Override public com.reportdesk.service.MaintenanceService maintenance() { return null; }
    @Override public void reloadConfig() {}
    @Override public CompletableFuture<com.reportdesk.service.ConfigEditService.Result> setConfig(
        com.reportdesk.config.ConfigKey key, String value) {
      return CompletableFuture.completedFuture(null);
    }
    @Override public CompletableFuture<com.reportdesk.service.MaintenanceService.MaintenanceResult> purgeOlderThan(int days) {
      return CompletableFuture.completedFuture(null);
    }
    @Override public void flush() {}
    @Override public com.reportdesk.service.HealthMetricsService healthMetrics() { return null; }
    @Override public com.reportdesk.storage.AuditStorage auditStorage() { return null; }
    @Override public int pageSize() { return 20; }
    @Override public int snapshotLimit() { return 1000; }
    @Override public UUID staffId() { return UUID.nameUUIDFromBytes("web:admin".getBytes()); }
    @Override public String actor() { return "admin"; }
    @Override public void audit(String action, String detail) {}
    @Override public void broadcast(String event) {}
    @Override public Set<String> onlineNames() { return Set.of(); }
    @Override public List<String> onlineStaff() { return List.of(); }
    @Override public boolean validPlayerName(String name) { return name != null && name.matches("[A-Za-z0-9_]{3,16}"); }
    @Override public String categoryDisplay(String id) { return id; }
  }
}
