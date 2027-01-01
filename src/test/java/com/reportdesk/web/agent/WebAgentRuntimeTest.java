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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class WebAgentRuntimeTest {

  private static final PluginConfig DEFAULTS =
      new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

  private static WebAgentConfig enabled(int maxRounds, int rateLimit) {
    return new WebAgentConfig(
        true,
        "https://api.openai.com/v1",
        "sk-test",
        "gpt-4o-mini",
        "",
        30,
        maxRounds,
        20,
        40,
        rateLimit,
        2000,
        262144,
        120,
        300,
        true,
        0.2);
  }

  @Test
  void multiRoundToolLoopQueriesRealRepositoryAndSummarisesResults() {
    StubBridge bridge = new StubBridge();
    bridge.seed(report(12L, "Griefer", "Steve", ReportStatus.OPEN));
    AtomicInteger calls = new AtomicInteger();
    WebAgentRuntime.LlmClient client =
        (config, messages, tools) -> {
          int round = calls.incrementAndGet();
          assertEquals("system", messages.get(0).get("role"));
          assertTrue(tools.stream().anyMatch(
              t -> t.getAsJsonObject("function").has("name")
                  && !t.getAsJsonObject("function").getAsJsonObject("parameters").has("__name")));
          if (round == 1) {
            return reply("先查看总览。", call("c1", "get_overview", "{}"));
          }
          if (round == 2) {
            return reply("再检索具体举报。", call("c2", "search_reports", "{\"status\":\"open\"}"));
          }
          assertEquals(3, messages.size() - 1 - countRoles(messages, "tool"));
          return reply("目前有 1 条待受理举报 #12（目标 Griefer），建议优先受理。");
        };

    WebAgentRuntime runtime = new WebAgentRuntime(enabled(4, 10), client, new AtomicLong(1_000L)::get);
    WebAgentRuntime.Response response = runtime.chat(bridge, "帮我看看当前最紧急的举报");

    assertEquals(3, calls.get());
    assertEquals(2, response.steps().size());
    assertTrue(response.steps().get(0).ok());
    assertTrue(response.steps().get(1).ok());
    assertTrue(response.reply().contains("#12"));
    assertEquals(2, response.history().size());
    assertTrue(response.pending().isEmpty());
    assertEquals(0, bridge.audits.size());
  }

  @Test
  void destructiveActionRequiresExplicitConfirmationBeforeExecution() {
    StubBridge bridge = new StubBridge();
    WebAgentRuntime.LlmClient client =
        (config, messages, tools) ->
            reply("需要修改配置，请在页面确认。", call("c1", "set_config", "{\"path\":\"server-name\",\"value\":\"Survival\"}"));

    WebAgentRuntime runtime = new WebAgentRuntime(enabled(4, 10), client, new AtomicLong(1_000L)::get);
    WebAgentRuntime.Response first = runtime.chat(bridge, "把服务器名称改成 Survival");

    assertEquals(1, first.steps().size());
    assertTrue(first.steps().get(0).confirmationRequired());
    assertFalse(first.steps().get(0).ok());
    assertEquals(1, first.pending().size());
    assertEquals(0, bridge.configWrites.size());
    assertTrue(bridge.audits.isEmpty());

    String confirmId = first.pending().get(0).get("id").toString();
    WebAgentRuntime.Response cancelled = runtime.confirm(bridge, confirmId, false);
    assertTrue(cancelled.reply().contains("已取消"));
    assertTrue(cancelled.pending().isEmpty());
    assertEquals(0, bridge.configWrites.size());

    WebAgentRuntime.Response second = runtime.chat(bridge, "还是改吧");
    String secondId = second.pending().get(0).get("id").toString();
    WebAgentRuntime.Response approved = runtime.confirm(bridge, secondId, true);
    assertTrue(approved.reply().contains("已确认执行"));
    assertTrue(approved.steps().get(0).ok());
    assertEquals(1, bridge.configWrites.size());
    assertEquals("server-name=Survival", bridge.configWrites.get(0));
    assertTrue(bridge.audits.get(0).startsWith("WEB_AGENT_CONFIG_SET"));
  }

  @Test
  void rateLimitPromptValidationAndDisabledShortCircuitAreEnforced() {
    StubBridge bridge = new StubBridge();
    WebAgentRuntime.LlmClient client = (config, messages, tools) -> reply("ok");
    WebAgentRuntime runtime = new WebAgentRuntime(enabled(4, 2), client, new AtomicLong(1_000L)::get);

    runtime.chat(bridge, "第一句");
    runtime.chat(bridge, "第二句");
    assertThrows(WebAgentRuntime.RateLimitedException.class, () -> runtime.chat(bridge, "第三句"));
    assertThrows(IllegalArgumentException.class, () -> runtime.chat(bridge, "   "));
    assertThrows(IllegalArgumentException.class, () -> runtime.chat(bridge, "x".repeat(2001)));
    assertThrows(IllegalArgumentException.class, () -> runtime.chat(bridge, "bad\u0000char"));

    WebAgentRuntime disabled =
        new WebAgentRuntime(WebAgentConfig.DISABLED, (config, messages, tools) -> {
          throw new AssertionError("disabled agent must never call the LLM");
        }, new AtomicLong(1_000L)::get);
    assertThrows(IllegalStateException.class, () -> disabled.chat(bridge, "hello"));
    assertEquals(false, disabled.status(bridge).get("enabled"));
  }

  @Test
  void unknownToolsAndPermissionFailuresAreReportedWithoutThrowing() {
    StubBridge bridge = new StubBridge();
    bridge.permissions = Set.of("admin");
    AtomicInteger rounds = new AtomicInteger();
    WebAgentRuntime.LlmClient client =
        (config, messages, tools) -> {
          if (rounds.incrementAndGet() > 1) {
            return reply("结果如下");
          }
          return reply(
              "结果如下",
              call("c1", "not_a_tool", "{}"),
              call("c2", "set_config", "{\"path\":\"server-name\",\"value\":\"X\"}"));
        };

    WebAgentRuntime runtime = new WebAgentRuntime(enabled(4, 10), client, new AtomicLong(1_000L)::get);
    WebAgentRuntime.Response response = runtime.chat(bridge, "试试权限外工具");

    assertEquals(2, response.steps().size());
    assertFalse(response.steps().get(0).ok());
    assertTrue(response.steps().get(0).summary().contains("未知工具"));
    assertFalse(response.steps().get(1).ok());
    assertTrue(response.steps().get(1).summary().contains("config"));
    assertEquals(0, bridge.configWrites.size());
  }

  @Test
  void maximumToolRoundsBoundsConsecutiveCalls() {
    StubBridge bridge = new StubBridge();
    AtomicInteger calls = new AtomicInteger();
    WebAgentRuntime.LlmClient client =
        (config, messages, tools) -> {
          calls.incrementAndGet();
          return reply("继续调用", call("c", "get_overview", "{}"));
        };
    WebAgentRuntime runtime = new WebAgentRuntime(enabled(2, 10), client, new AtomicLong(1_000L)::get);
    WebAgentRuntime.Response response = runtime.chat(bridge, "一直查");
    assertEquals(2, calls.get());
    assertTrue(response.truncated());
    assertEquals(2, response.steps().size());
  }

  @Test
  void resetClearsHistoryAndPendingConfirmations() {
    StubBridge bridge = new StubBridge();
    WebAgentRuntime.LlmClient client =
        (config, messages, tools) -> reply("请确认", call("c1", "reload_config", "{}"));
    WebAgentRuntime runtime = new WebAgentRuntime(enabled(4, 10), client, new AtomicLong(1_000L)::get);
    runtime.chat(bridge, "重载配置");
    assertEquals(2, runtime.status(bridge).get("history") instanceof List<?> h ? h.size() : 0);
    assertEquals(1, runtime.status(bridge).get("pending") instanceof List<?> p ? p.size() : 0);
    runtime.reset(bridge);
    assertTrue(runtime.status(bridge).get("history") instanceof List<?> h2 && h2.isEmpty());
    assertTrue(runtime.status(bridge).get("pending") instanceof List<?> p2 && p2.isEmpty());
  }

  private static int countRoles(List<Map<String, Object>> messages, String role) {
    int count = 0;
    for (Map<String, Object> m : messages) {
      Object raw = m.get("role");
      String value = raw instanceof com.google.gson.JsonElement element
          ? element.getAsString() : String.valueOf(raw);
      if (role.equals(value)) count++;
    }
    return count;
  }

  private static WebAgentRuntime.ToolCall call(String id, String name, String arguments) {
    return new WebAgentRuntime.ToolCall(
        id, name, com.google.gson.JsonParser.parseString(arguments).getAsJsonObject());
  }

  private static WebAgentRuntime.LlmReply reply(
      String content, WebAgentRuntime.ToolCall... calls) {
    return new WebAgentRuntime.LlmReply(content, List.of(calls));
  }

  private static Report report(long id, String target, String reporter, ReportStatus status) {
    long now = 1_700_000_000_000L;
    return new Report(
        id,
        UUID.randomUUID(),
        reporter,
        UUID.randomUUID(),
        target,
        "grief",
        "破坏建筑",
        status,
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
  private static final class StubBridge implements WebAgentBridge {
    final ReportRepository repository = new ReportRepository();
    final List<String> audits = new ArrayList<>();
    final List<String> configWrites = new ArrayList<>();
    Set<String> permissions = Set.of("admin", "close", "assign", "delete", "config", "watch", "evidence", "maintenance");

    void seed(Report... items) {
      repository.seed(List.of(items));
    }

    @Override
    public boolean has(String permission) {
      return permissions.contains(permission);
    }

    @Override
    public void require(String permission) {
      if (!has(permission)) {
        throw new ForbiddenException(permission);
      }
    }

    @Override
    public <T> T onMain(Callable<T> task) {
      try {
        return task.call();
      } catch (RuntimeException exception) {
        throw exception;
      } catch (Exception exception) {
        throw new IllegalStateException(exception);
      }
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
          new ConfigEditService.Result(
              ConfigEditService.Status.OK, key.path(), "", value, "", false, false));
    }
    @Override
    public CompletableFuture<MaintenanceService.MaintenanceResult> purgeOlderThan(int days) {
      return CompletableFuture.completedFuture(
          new MaintenanceService.MaintenanceResult(0, 0, 0, 0));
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
