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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Verifies deterministic slash-command parsing and its one-to-one tool mapping. */
class WebAgentCommandsTest {

  private static final PluginConfig DEFAULTS =
      new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

  private static final WebAgentBridge BRIDGE = new MinimalBridge(Set.of("admin", "close", "assign", "config", "watch", "maintenance"));

  @Test
  void catalogueCoversEveryAgentToolPlusHelp() {
    List<Map<String, Object>> payload = WebAgentCommands.payload(BRIDGE);
    assertEquals(24, payload.size());
    Set<String> tools = new HashSet<>();
    for (Map<String, Object> item : payload) {
      Object tool = item.get("tool");
      if (tool == null) {
        assertEquals("help", item.get("command"));
        continue;
      }
      assertNotNull(WebAgentTools.find((String) tool), () -> "unknown tool " + tool);
      tools.add((String) tool);
    }
    assertEquals(WebAgentTools.catalog().size(), tools.size());
    assertEquals(WebAgentTools.catalog().size(), WebAgentTools.catalog().stream()
        .filter(spec -> payload.stream().anyMatch(c -> spec.name().equals(c.get("tool"))))
        .count());
    assertEquals(5, payload.stream().filter(c -> Boolean.TRUE.equals(c.get("destructive"))).count());
  }

  @Test
  void parsesReadCommandsWithOptionsAndQuotedValues() {
    WebAgentCommands.Parsed overview = WebAgentCommands.parse("/overview", BRIDGE);
    assertEquals("get_overview", overview.tool());
    assertEquals(0, overview.arguments().size());

    WebAgentCommands.Parsed reports =
        WebAgentCommands.parse("/reports status=overdue q=\"Shadow Fox\" limit=5 mine=true", BRIDGE);
    assertEquals("search_reports", reports.tool());
    assertEquals("overdue", reports.arguments().get("status").getAsString());
    assertEquals("Shadow Fox", reports.arguments().get("q").getAsString());
    assertEquals(5, reports.arguments().get("limit").getAsInt());
    assertTrue(reports.arguments().get("mine").getAsBoolean());

    WebAgentCommands.Parsed config = WebAgentCommands.parse("/config prefix=web-api.agent", BRIDGE);
    assertEquals("get_config", config.tool());
    assertEquals("web-api.agent", config.arguments().get("prefix").getAsString());

    assertEquals("get_report", WebAgentCommands.parse("/report 128", BRIDGE).tool());
    assertEquals(128L, WebAgentCommands.parse("/report 128", BRIDGE).arguments().get("id").getAsLong());
    assertEquals("get_players", WebAgentCommands.parse("/players q=Steve", BRIDGE).tool());
    assertEquals("get_watchlist", WebAgentCommands.parse("/watchlist", BRIDGE).tool());
    assertEquals("get_audit", WebAgentCommands.parse("/audit limit=3", BRIDGE).tool());
    assertEquals("get_staff", WebAgentCommands.parse("/staff", BRIDGE).tool());
  }

  @Test
  void parsesTriageAndSystemCommands() {
    WebAgentCommands.Parsed close =
        WebAgentCommands.parse("/close 12 resolved 已确认并警告", BRIDGE);
    assertEquals("close_report", close.tool());
    assertEquals(12L, close.arguments().get("id").getAsLong());
    assertEquals("resolved", close.arguments().get("verdict").getAsString());
    assertEquals("已确认并警告", close.arguments().get("note").getAsString());

    WebAgentCommands.Parsed bulk =
        WebAgentCommands.parse("/bulkclose rejected 12,13,14 批量说明", BRIDGE);
    assertEquals("bulk_close", bulk.tool());
    assertEquals(3, bulk.arguments().getAsJsonArray("ids").size());
    assertEquals("批量说明", bulk.arguments().get("note").getAsString());

    WebAgentCommands.Parsed set =
        WebAgentCommands.parse("/setconfig server-name Survival 2027", BRIDGE);
    assertEquals("set_config", set.tool());
    assertEquals("server-name", set.arguments().get("path").getAsString());
    assertEquals("Survival 2027", set.arguments().get("value").getAsString());

    WebAgentCommands.Parsed purge = WebAgentCommands.parse("/purge", BRIDGE);
    assertEquals("purge_old_reports", purge.tool());
    assertTrue(purge.arguments().get("days").getAsInt() > 0);
    assertEquals(45, WebAgentCommands.parse("/purge 45", BRIDGE).arguments().get("days").getAsInt());

    assertEquals("claim_report", WebAgentCommands.parse("/claim 12", BRIDGE).tool());
    assertEquals("release_report", WebAgentCommands.parse("/release 12", BRIDGE).tool());
    assertEquals("reopen_report", WebAgentCommands.parse("/reopen 12", BRIDGE).tool());
    assertEquals("add_note", WebAgentCommands.parse("/note 12 内部标记", BRIDGE).tool());
    assertEquals("add_reply", WebAgentCommands.parse("/reply 12 已处理", BRIDGE).tool());
    assertEquals("assign_report", WebAgentCommands.parse("/assign 12 Admin1", BRIDGE).tool());
    assertEquals("transfer_report", WebAgentCommands.parse("/transfer 12 Admin1", BRIDGE).tool());
    assertEquals("watch_player", WebAgentCommands.parse("/watch ShadowFox", BRIDGE).tool());
    assertEquals("unwatch_player", WebAgentCommands.parse("/unwatch ShadowFox", BRIDGE).tool());
    assertEquals("reload_config", WebAgentCommands.parse("/reload", BRIDGE).tool());
    assertEquals("backup_flush", WebAgentCommands.parse("/backup", BRIDGE).tool());
  }

  @Test
  void rejectsMalformedCommandsWithHelpfulErrors() {
    assertNull(WebAgentCommands.parse("help", BRIDGE).tool());
    assertTrue(WebAgentCommands.parse("help", BRIDGE).message().contains("/"));
    assertTrue(WebAgentCommands.parse("/help", BRIDGE).help());
    assertTrue(WebAgentCommands.parse("/help", BRIDGE).message().contains("/overview"));

    assertTrue(WebAgentCommands.parse("/unknown", BRIDGE).message().contains("未知命令"));
    assertTrue(WebAgentCommands.parse("/claim", BRIDGE).message().contains("参数错误"));
    assertTrue(WebAgentCommands.parse("/claim 0", BRIDGE).message().contains("正整数"));
    assertTrue(WebAgentCommands.parse("/overview extra", BRIDGE).message().contains("不接受位置参数"));
    assertTrue(WebAgentCommands.parse("/reports bad=1", BRIDGE).message().contains("未知选项"));
    assertTrue(WebAgentCommands.parse("/note 12 \"未闭合", BRIDGE).message().contains("引号未闭合"));
    assertTrue(WebAgentCommands.parse("", BRIDGE).message().contains("/"));
  }

  @Test
  void helpAndPayloadRespectSessionPermissions() {
    WebAgentBridge limited = new MinimalBridge(Set.of("admin", "config"));
    String help = WebAgentCommands.helpText(limited);
    assertTrue(help.contains("/overview"), help);
    assertTrue(help.contains("/setconfig"), help);
    assertTrue(help.contains("/claim"), help);
    assertFalse(help.contains("/watch"), help);
    assertFalse(help.contains("/close"), help);

    WebAgentCommands.Parsed denied = WebAgentCommands.parse("/watch ShadowFox", limited);
    assertNull(denied.tool());
    assertTrue(denied.message().contains("缺少权限"));

    List<Map<String, Object>> payload = WebAgentCommands.payload(limited);
    assertTrue(payload.stream().anyMatch(c -> "set_config".equals(c.get("tool")) && Boolean.TRUE.equals(c.get("allowed"))));
    assertTrue(payload.stream().anyMatch(c -> "watch_player".equals(c.get("tool")) && Boolean.FALSE.equals(c.get("allowed"))));
  }

  /** Minimal bridge double for pure parser tests. */
  private static final class MinimalBridge implements WebAgentBridge {
    private final Set<String> permissions;

    MinimalBridge(Set<String> permissions) {
      this.permissions = permissions;
    }

    @Override public boolean has(String permission) { return permissions.contains(permission); }
    @Override public void require(String permission) {
      if (!has(permission)) throw new ForbiddenException(permission);
    }
    @Override public <T> T onMain(java.util.concurrent.Callable<T> task) { throw new UnsupportedOperationException(); }
    @Override public com.reportdesk.core.ReportRepository repository() { return null; }
    @Override public PluginConfig config() { return DEFAULTS; }
    @Override public com.reportdesk.service.ReportService reportService() { return null; }
    @Override public com.reportdesk.service.ConfigEditService configEditor() { return null; }
    @Override public com.reportdesk.service.WatchlistService watchlist() { return null; }
    @Override public com.reportdesk.service.MaintenanceService maintenance() { return null; }
    @Override public void reloadConfig() {}
    @Override public java.util.concurrent.CompletableFuture<com.reportdesk.service.ConfigEditService.Result> setConfig(
        com.reportdesk.config.ConfigKey key, String value) {
      return java.util.concurrent.CompletableFuture.completedFuture(null);
    }
    @Override public java.util.concurrent.CompletableFuture<com.reportdesk.service.MaintenanceService.MaintenanceResult> purgeOlderThan(int days) {
      return java.util.concurrent.CompletableFuture.completedFuture(null);
    }
    @Override public void flush() {}
    @Override public com.reportdesk.service.HealthMetricsService healthMetrics() { return null; }
    @Override public com.reportdesk.storage.AuditStorage auditStorage() { return null; }
    @Override public int pageSize() { return 20; }
    @Override public int snapshotLimit() { return 1000; }
    @Override public java.util.UUID staffId() { return java.util.UUID.nameUUIDFromBytes("web:admin".getBytes()); }
    @Override public String actor() { return "admin"; }
    @Override public void audit(String action, String detail) {}
    @Override public void broadcast(String event) {}
    @Override public Set<String> onlineNames() { return Set.of(); }
    @Override public List<String> onlineStaff() { return List.of(); }
    @Override public boolean validPlayerName(String name) { return name != null && name.matches("[A-Za-z0-9_]{3,16}"); }
    @Override public String categoryDisplay(String id) { return id; }
  }
}
