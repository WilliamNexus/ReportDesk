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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.ReportRepository;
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

/** Verifies that AI change traces carry single-use, permission-checked undo tokens. */
class WebAgentUndoTest {

  private static final PluginConfig DEFAULTS =
      new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

  private static WebAgentConfig enabled() {
    return new WebAgentConfig(
        true,
        "https://api.openai.com/v1",
        "sk-test",
        "gpt-4o-mini",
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
  void undoOfSetConfigRestoresPreviousValueAndAuditsRollback() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime =
        new WebAgentRuntime(enabled(), toolThenText(configArgs("web-api.agent.undo-ttl-seconds", "600")), bridge.clock::get);

    WebAgentRuntime.Response chat = confirmedChat(runtime, bridge, "把撤回有效期改成 600");
    String undoId = undoId(chat);
    assertNotNull(undoId);
    assertEquals("撤回配置修改 web-api.agent.undo-ttl-seconds", undoLabel(chat));
    assertEquals(List.of("web-api.agent.undo-ttl-seconds=600"), bridge.configWrites);

    WebAgentRuntime.Response undone = runtime.undo(bridge, undoId);
    assertTrue(undone.reply().contains("已撤回"), undone.reply());
    assertEquals(
        List.of("web-api.agent.undo-ttl-seconds=600", "web-api.agent.undo-ttl-seconds=300"),
        bridge.configWrites);
    assertTrue(bridge.audits.contains("WEB_AGENT_UNDO 撤回配置修改 web-api.agent.undo-ttl-seconds"));
    assertFalse(lastAssistantPayload(undone).containsKey("undo"));
  }

  @Test
  void undoTokenIsSingleUseAndBoundToOwner() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime =
        new WebAgentRuntime(enabled(), toolThenText(configArgs("web-api.agent.undo-ttl-seconds", "600")), bridge.clock::get);
    String undoId = undoId(confirmedChat(runtime, bridge, "修改配置"));

    FakeBridge other = new FakeBridge("other");
    IllegalArgumentException mismatch =
        assertThrows(IllegalArgumentException.class, () -> runtime.undo(other, undoId));
    assertEquals("undo_expired", mismatch.getMessage());
    assertEquals(1, bridge.configWrites.size());

    runtime.undo(bridge, undoId);
    IllegalArgumentException replay =
        assertThrows(IllegalArgumentException.class, () -> runtime.undo(bridge, undoId));
    assertEquals("undo_expired", replay.getMessage());
    assertEquals(2, bridge.configWrites.size());
  }

  @Test
  void undoTokenExpiresAfterConfiguredTtl() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime =
        new WebAgentRuntime(enabled(), toolThenText(configArgs("web-api.agent.undo-ttl-seconds", "600")), bridge.clock::get);
    String undoId = undoId(confirmedChat(runtime, bridge, "修改配置"));

    bridge.clock.addAndGet(301_000L);
    IllegalArgumentException expired =
        assertThrows(IllegalArgumentException.class, () -> runtime.undo(bridge, undoId));
    assertEquals("undo_expired", expired.getMessage());
    assertEquals(1, bridge.configWrites.size());
  }

  @Test
  void undoOfSecretConfigNeverLeaksPlaintextInPayloadOrAudit() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime =
        new WebAgentRuntime(enabled(), toolThenText(configArgs("web-api.agent.api-key", "sk-new-secret")), bridge.clock::get);
    String undoId = undoId(confirmedChat(runtime, bridge, "更换密钥"));

    assertTrue(bridge.configWrites.contains("web-api.agent.api-key=sk-new-secret"));
    runtime.undo(bridge, undoId);
    assertEquals("web-api.agent.api-key=", bridge.configWrites.get(1));
    assertTrue(bridge.audits.stream().noneMatch(a -> a.contains("sk-new-secret")), bridge.audits.toString());
    assertTrue(bridge.audits.contains("WEB_AGENT_CONFIG_SET web-api.agent.api-key = <redacted>"));
  }

  @Test
  void undoReChecksInverseToolPermission() {
    FakeBridge bridge = new FakeBridge();
    WebAgentRuntime runtime =
        new WebAgentRuntime(enabled(), toolThenText(configArgs("web-api.agent.undo-ttl-seconds", "600")), bridge.clock::get);
    String undoId = undoId(confirmedChat(runtime, bridge, "修改配置"));
    bridge.permissions = Set.of("admin");

    assertThrows(WebAgentBridge.ForbiddenException.class, () -> runtime.undo(bridge, undoId));
    assertEquals(1, bridge.configWrites.size());
  }

  @Test
  void disabledRuntimeRejectsUndo() {
    WebAgentRuntime disabled =
        new WebAgentRuntime(WebAgentConfig.DISABLED, toolThenText(configArgs("server-name", "X")), () -> 0L);
    assertThrows(IllegalStateException.class, () -> disabled.undo(new FakeBridge(), "anything"));
  }

  @Test
  void reversibleToolsProduceFaithfulInverseDescriptors() {
    FakeBridge bridge = new FakeBridge();
    WebAgentTools.Undo claim =
        WebAgentTools.inverse("claim_report", idArgs(12), null, bridge);
    assertEquals("release_report", claim.actions().get(0).tool());
    assertEquals(12L, claim.actions().get(0).arguments().get("id").getAsLong());

    WebAgentTools.Undo release =
        WebAgentTools.inverse("release_report", idArgs(12), null, bridge);
    assertEquals("claim_report", release.actions().get(0).tool());

    WebAgentTools.Undo close =
        WebAgentTools.inverse("close_report", idArgs(12), null, bridge);
    assertEquals("reopen_report", close.actions().get(0).tool());

    WebAgentTools.Undo watchAdd =
        WebAgentTools.inverse("watch_player", targetArgs("ShadowFox"), new WebAgentTools.Before(null, false, null), bridge);
    assertEquals("unwatch_player", watchAdd.actions().get(0).tool());
    assertEquals("ShadowFox", watchAdd.actions().get(0).arguments().get("target").getAsString());

    WebAgentTools.Undo unwatch =
        WebAgentTools.inverse("unwatch_player", targetArgs("ShadowFox"), new WebAgentTools.Before(null, true, null), bridge);
    assertEquals("watch_player", unwatch.actions().get(0).tool());
    assertNull(WebAgentTools.inverse("unwatch_player", targetArgs("ShadowFox"), new WebAgentTools.Before(null, false, null), bridge));

    WebAgentTools.Undo assignRelease =
        WebAgentTools.inverse("assign_report", idArgs(12), new WebAgentTools.Before("", null, null), bridge);
    assertEquals("release_report", assignRelease.actions().get(0).tool());

    WebAgentTools.Undo assignRestore =
        WebAgentTools.inverse("transfer_report", idArgs(12), new WebAgentTools.Before("Admin1", null, null), bridge);
    assertEquals("assign_report", assignRestore.actions().get(0).tool());
    assertEquals("Admin1", assignRestore.actions().get(0).arguments().get("staff").getAsString());
    assertNull(WebAgentTools.inverse("transfer_report", idArgs(12), new WebAgentTools.Before("OfflineAdmin", null, null), bridge));

    JsonObject ids = new JsonObject();
    ids.add("ids", com.google.gson.JsonParser.parseString("[12,13]").getAsJsonArray());
    WebAgentTools.Undo bulk = WebAgentTools.inverse("bulk_close", ids, null, bridge);
    assertEquals(2, bulk.actions().size());
    assertEquals("reopen_report", bulk.actions().get(1).tool());
    assertEquals(13L, bulk.actions().get(1).arguments().get("id").getAsLong());

    WebAgentTools.Undo config =
        WebAgentTools.inverse("set_config", configArgs("server-name", "New"), new WebAgentTools.Before(null, null, "Old"), bridge);
    assertEquals("set_config", config.actions().get(0).tool());
    assertEquals("Old", config.actions().get(0).arguments().get("value").getAsString());

    assertNull(WebAgentTools.inverse("add_note", idArgs(12), null, bridge));
    assertNull(WebAgentTools.inverse("purge_old_reports", idArgs(12), null, bridge));
  }

  @Test
  void executeUndoReplaysEveryActionThroughPermissionCheckedExecute() {
    FakeBridge bridge = new FakeBridge();
    WebAgentTools.Undo undo =
        new WebAgentTools.Undo(
            "批量恢复配置",
            List.of(
                new WebAgentTools.UndoAction("set_config", configArgs("server-name", "A"), "恢复 A"),
                new WebAgentTools.UndoAction("set_config", configArgs("server-name", "B"), "恢复 B")));
    List<WebAgentTools.ToolOutcome> outcomes = WebAgentTools.executeUndo(undo, bridge);
    assertEquals(2, outcomes.size());
    assertTrue(outcomes.stream().allMatch(WebAgentTools.ToolOutcome::ok));
    assertEquals(
        List.of("server-name=A", "server-name=B"), bridge.configWrites);
  }

  /** Drives the destructive-action confirmation flow so the executed step can be undone. */
  @SuppressWarnings("unchecked")
  private static WebAgentRuntime.Response confirmedChat(
      WebAgentRuntime runtime, FakeBridge bridge, String prompt) {
    WebAgentRuntime.Response pending = runtime.chat(bridge, prompt);
    List<Map<String, Object>> items = pending.pending();
    assertFalse(items.isEmpty(), "expected a pending confirmation");
    return runtime.confirm(bridge, (String) items.get(0).get("id"), true);
  }

  private static WebAgentRuntime.LlmClient toolThenText(JsonObject args) {
    AtomicLong calls = new AtomicLong();
    return (config, messages, tools) ->
        calls.getAndIncrement() == 0
            ? new WebAgentRuntime.LlmReply(
                "执行配置修改。",
                List.of(new WebAgentRuntime.ToolCall("call-1", "set_config", args)))
            : new WebAgentRuntime.LlmReply("done", List.of());
  }

  private static JsonObject idArgs(long id) {
    JsonObject args = new JsonObject();
    args.addProperty("id", id);
    return args;
  }

  private static JsonObject targetArgs(String target) {
    JsonObject args = new JsonObject();
    args.addProperty("target", target);
    return args;
  }

  private static JsonObject configArgs(String path, String value) {
    JsonObject args = new JsonObject();
    args.addProperty("path", path);
    args.addProperty("value", value);
    return args;
  }

  @SuppressWarnings("unchecked")
  private static String undoId(WebAgentRuntime.Response response) {
    Map<String, Object> payload = lastAssistantPayload(response);
    Object undo = payload.get("undo");
    return undo instanceof Map<?, ?> map ? (String) map.get("id") : null;
  }

  @SuppressWarnings("unchecked")
  private static String undoLabel(WebAgentRuntime.Response response) {
    Map<String, Object> payload = lastAssistantPayload(response);
    Object undo = payload.get("undo");
    return undo instanceof Map<?, ?> map ? (String) map.get("label") : null;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> lastAssistantPayload(WebAgentRuntime.Response response) {
    List<Map<String, Object>> history = response.history();
    for (int i = history.size() - 1; i >= 0; i--) {
      if ("assistant".equals(history.get(i).get("role"))) {
        List<Map<String, Object>> steps = (List<Map<String, Object>>) history.get(i).get("steps");
        if (steps != null && !steps.isEmpty()) {
          return steps.get(steps.size() - 1);
        }
      }
    }
    return Map.of();
  }

  /** In-memory bridge double: no Bukkit server, no sockets, no disk IO. */
  private static final class FakeBridge implements WebAgentBridge {
    final ReportRepository repository = new ReportRepository();
    final List<String> audits = new ArrayList<>();
    final List<String> configWrites = new ArrayList<>();
    final AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    final String actor;
    Set<String> permissions = Set.of("admin", "close", "assign", "delete", "config", "watch", "evidence", "maintenance");

    FakeBridge() {
      this("admin");
    }

    FakeBridge(String actor) {
      this.actor = actor;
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
    @Override public UUID staffId() { return UUID.nameUUIDFromBytes(("web:" + actor).getBytes()); }
    @Override public String actor() { return actor; }
    @Override public void audit(String action, String detail) { audits.add(action + " " + detail); }
    @Override public void broadcast(String event) {}
    @Override public Set<String> onlineNames() { return Set.of("steve"); }
    @Override public List<String> onlineStaff() { return List.of("Admin1"); }
    @Override public boolean validPlayerName(String name) { return name != null && name.matches("[A-Za-z0-9_]{3,16}"); }
    @Override public String categoryDisplay(String id) { return id; }
  }
}
