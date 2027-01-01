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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.EvidenceMeta;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.HealthMetricsService;
import com.reportdesk.service.MaintenanceService;
import com.reportdesk.service.ReportService;
import com.reportdesk.service.WatchlistService;
import com.reportdesk.storage.AuditStorage;
import com.reportdesk.web.WebAgentConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Verifies that slash commands operate the agent without any configured LLM. */
class WebAgentCommandModeTest {

  private static final PluginConfig DEFAULTS =
      new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

  /** Fails the test if any code path attempts an LLM request. */
  private static final WebAgentRuntime.LlmClient NO_LLM =
      (config, messages, tools) -> {
        throw new AssertionError("command mode must not call the LLM");
      };

  private static WebAgentConfig commandOnly() {
    return new WebAgentConfig(
        true,
        "",
        "",
        "",
        "",
        30,
        4,
        20,
        40,
        10,
        2000,
        262144,
        120,
        300,
        true,
        0.2);
  }

  @Test
  void statusAdvertisesCommandModeAndCatalogueWithoutModel() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime = new WebAgentRuntime(commandOnly(), NO_LLM, bridge.clock::get);
    Map<String, Object> status = runtime.status(bridge);
    assertEquals(true, status.get("enabled"));
    assertEquals(false, status.get("configured"));
    assertEquals(true, status.get("commandMode"));
    assertEquals(24, ((List<?>) status.get("commands")).size());
  }

  @Test
  void helpAndReadCommandsExecuteWithoutCallingLlm() {
    FakeBridge bridge = new FakeBridge();
    bridge.seed(report(12L));
    WebAgentRuntime runtime = new WebAgentRuntime(commandOnly(), NO_LLM, bridge.clock::get);

    WebAgentRuntime.Response help = runtime.command(bridge, "/help");
    assertTrue(help.reply().contains("/overview"), help.reply());
    assertTrue(help.steps().isEmpty());

    WebAgentRuntime.Response overview = runtime.command(bridge, "/overview");
    assertEquals(1, overview.steps().size());
    assertEquals("get_overview", overview.steps().get(0).name());
    assertTrue(overview.steps().get(0).ok());
    assertTrue(overview.reply().contains("总计 1 条举报"), overview.reply());
    assertEquals(4, overview.history().size());
  }

  @Test
  void destructiveCommandRequiresConfirmationAndSupportsUndo() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime = new WebAgentRuntime(commandOnly(), NO_LLM, bridge.clock::get);

    WebAgentRuntime.Response pending = runtime.command(bridge, "/setconfig web-api.agent.undo-ttl-seconds 600");
    assertTrue(pending.steps().get(0).confirmationRequired());
    assertEquals(1, pending.pending().size());
    assertTrue(bridge.configWrites.isEmpty());

    WebAgentRuntime.Response confirmed =
        runtime.confirm(bridge, (String) pending.pending().get(0).get("id"), true);
    assertEquals(List.of("web-api.agent.undo-ttl-seconds=600"), bridge.configWrites);
    String undoId = undoId(confirmed);
    assertNotNull(undoId);

    runtime.undo(bridge, undoId);
    assertEquals(
        List.of("web-api.agent.undo-ttl-seconds=600", "web-api.agent.undo-ttl-seconds=300"),
        bridge.configWrites);
    assertTrue(bridge.audits.contains("WEB_AGENT_UNDO 撤回配置修改 web-api.agent.undo-ttl-seconds"));
  }

  @Test
  void invalidAndUnauthorizedCommandsReturnReadableErrors() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime = new WebAgentRuntime(commandOnly(), NO_LLM, bridge.clock::get);

    assertTrue(runtime.command(bridge, "/unknown").reply().contains("未知命令"));
    assertTrue(runtime.command(bridge, "/claim 0").reply().contains("参数错误"));
    assertTrue(runtime.command(bridge, "自然语言但没有模型").reply().contains("仅支持以 / 开头"));

    bridge.permissions = Set.of("admin");
    assertTrue(runtime.command(bridge, "/setconfig server-name X").reply().contains("缺少权限"));
    assertTrue(bridge.configWrites.isEmpty());
  }

  @Test
  void disabledRuntimeRejectsCommands() {
    WebAgentRuntime disabled = new WebAgentRuntime(WebAgentConfig.DISABLED, NO_LLM, () -> 0L);
    assertThrows(IllegalStateException.class, () -> disabled.command(new FakeBridge(), "/help"));
  }

  @SuppressWarnings("unchecked")
  private static String undoId(WebAgentRuntime.Response response) {
    List<Map<String, Object>> history = response.history();
    for (int i = history.size() - 1; i >= 0; i--) {
      if ("assistant".equals(history.get(i).get("role"))) {
        List<Map<String, Object>> steps = (List<Map<String, Object>>) history.get(i).get("steps");
        if (steps != null && !steps.isEmpty() && steps.get(steps.size() - 1).get("undo") instanceof Map<?, ?> undo) {
          return (String) undo.get("id");
        }
      }
    }
    return null;
  }

  private static Report report(long id) {
    long now = 1_700_000_000_000L;
    return new Report(
        id,
        UUID.randomUUID(),
        "Steve",
        UUID.randomUUID(),
        "ShadowFox",
        "grief",
        "破坏建筑",
        ReportStatus.OPEN,
        now,
        now,
        null,
        null,
        0L,
        null,
        null,
        0L,
        null,
        "",
        List.of(),
        EvidenceMeta.none(),
        false,
        "survival",
        ReportPriority.HIGH,
        now + 3_600_000L,
        0L,
        List.of(),
        0L,
        List.of(),
        0,
        "web",
        "",
        "");
  }

  /** In-memory bridge double: no Bukkit server, no sockets, no disk IO. */
  private static final class FakeBridge implements WebAgentBridge {
    final ReportRepository repository = new ReportRepository();
    final List<String> audits = new ArrayList<>();
    final List<String> configWrites = new ArrayList<>();
    final AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    Set<String> permissions = Set.of("admin", "close", "assign", "delete", "config", "watch", "evidence", "maintenance");

    void seed(Report... items) {
      repository.seed(List.of(items));
    }

    @Override public boolean has(String permission) { return permissions.contains(permission); }
    @Override public void require(String permission) {
      if (!has(permission)) throw new ForbiddenException(permission);
    }
    @Override public <T> T onMain(Callable<T> task) {
      try { return task.call(); }
      catch (RuntimeException e) { throw e; }
      catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Override public ReportRepository repository() { return repository; }
    @Override public PluginConfig config() { return DEFAULTS; }
    @Override public ReportService reportService() { return null; }
    @Override public ConfigEditService configEditor() { return null; }
    @Override public WatchlistService watchlist() { return null; }
    @Override public MaintenanceService maintenance() { return null; }
    @Override public void reloadConfig() {}
    @Override
    public CompletableFuture<ConfigEditService.Result> setConfig(ConfigKey key, String value) {
      configWrites.add(key.path() + "=" + value);
      return CompletableFuture.completedFuture(
          new ConfigEditService.Result(ConfigEditService.Status.OK, key.path(), "", value, "", false, false));
    }
    @Override
    public CompletableFuture<MaintenanceService.MaintenanceResult> purgeOlderThan(int days) {
      return CompletableFuture.completedFuture(new MaintenanceService.MaintenanceResult(0, 0, 0, 0));
    }
    @Override public void flush() {}
    @Override public HealthMetricsService healthMetrics() { return null; }
    @Override public AuditStorage auditStorage() { return null; }
    @Override public int pageSize() { return 20; }
    @Override public int snapshotLimit() { return 1000; }
    @Override public UUID staffId() { return UUID.nameUUIDFromBytes("web:admin".getBytes()); }
    @Override public String actor() { return "admin"; }
    @Override public void audit(String action, String detail) { audits.add(action + " " + detail); }
    @Override public void broadcast(String event) {}
    @Override public Set<String> onlineNames() { return Set.of("steve"); }
    @Override public List<String> onlineStaff() { return List.of("Admin1"); }
    @Override public boolean validPlayerName(String name) { return name != null && name.matches("[A-Za-z0-9_]{3,16}"); }
    @Override public String categoryDisplay(String id) { return id; }
  }
}
