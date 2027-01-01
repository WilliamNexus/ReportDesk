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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.HealthMetricsService;
import com.reportdesk.service.ReportService;
import com.reportdesk.service.WatchlistService;
import com.reportdesk.storage.AuditQuery;
import com.reportdesk.storage.AuditStorage;
import com.reportdesk.web.WebAccessTier;
import com.reportdesk.web.WebDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * The agent's tool catalogue and executor.
 *
 * <p>Every tool maps to an existing web-console capability or plugin service. Permissions are
 * checked on every call against the authenticated browser session, arguments are validated against
 * the plugin's own validators, and every mutation goes through the same service/audit/SSE path as a
 * human click. Read tools never perform blocking storage IO on the server thread; async futures are
 * awaited only on HTTP worker threads.
 */
public final class WebAgentTools {

  private static final int MAX_TOOL_RESULT_CHARS = 8_192;
  private static final int MAX_LIST_ITEMS = 25;
  private static final int MAX_DETAIL_CHARS = 400;
  private static final String ZERO_UUID_ID = "00000000-0000-0000-0000-000000000000";
  private static final java.util.UUID ZERO_UUID = new java.util.UUID(0L, 0L);

  /** One callable capability advertised to the LLM. */
  public record ToolSpec(
      String name,
      String description,
      JsonObject parameters,
      String permission,
      boolean destructive,
      String group) {}

  /** One inverse service operation executed when an administrator clicks "撤回". */
  public record UndoAction(String tool, JsonObject arguments, String summary) {}

  /** Reversible description kept server-side; only an opaque token is sent to the browser. */
  public record Undo(String label, List<UndoAction> actions) {}

  /** Result of one tool invocation, both for the browser trace and the LLM tool message. */
  public record ToolOutcome(
      String name,
      JsonObject arguments,
      boolean ok,
      String summary,
      JsonObject data,
      boolean confirmationRequired,
      String confirmId,
      long durationMillis,
      Undo undo) {

    public ToolOutcome(
        String name,
        JsonObject arguments,
        boolean ok,
        String summary,
        JsonObject data,
        boolean confirmationRequired,
        String confirmId,
        long durationMillis) {
      this(name, arguments, ok, summary, data, confirmationRequired, confirmId, durationMillis, null);
    }

    public Map<String, Object> toPayload() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("name", name);
      map.put("arguments", arguments);
      map.put("ok", ok);
      map.put("summary", summary);
      if (data != null) {
        map.put("data", data);
      }
      map.put("confirmationRequired", confirmationRequired);
      if (confirmId != null) {
        map.put("confirmId", confirmId);
      }
      map.put("durationMillis", durationMillis);
      return map;
    }

    /** Compact JSON fed back into the LLM conversation as the tool response. */
    public String toLlmContent() {
      JsonObject payload = new JsonObject();
      payload.addProperty("ok", ok);
      payload.addProperty("summary", summary);
      if (confirmationRequired) {
        payload.addProperty("confirmationRequired", true);
        payload.addProperty("confirmId", confirmId);
      }
      if (data != null) {
        payload.add("data", data);
      }
      String json = payload.toString();
      return json.length() <= MAX_TOOL_RESULT_CHARS
          ? json
          : json.substring(0, MAX_TOOL_RESULT_CHARS) + "...\"}";
    }
  }

  private static final List<ToolSpec> SPECS = List.of(
      spec(
          "get_overview",
          "获取服务器举报总览：总数、待受理、已受理、已结案、SLA 超时数、分类分布、高频被举报玩家与存储健康度。用于回答现状、趋势、风险评估类问题。",
          params(),
          "admin",
          false,
          "insight"),
      spec(
          "search_reports",
          "按条件检索举报列表。支持 status(open/claimed/closed/overdue/resolved/rejected/duplicate/auto_closed)、category、priority(low/normal/high/urgent)、q(关键词)、sort(newest/oldest/priority/smart)、limit、mine(仅自己受理)。返回含编号的简要列表。",
          params(
              p("status", "string", "状态筛选，默认 all"),
              p("category", "string", "分类 ID，默认 all"),
              p("priority", "string", "优先级，默认 all"),
              p("q", "string", "目标玩家、举报人或内容关键词"),
              p("sort", "string", "排序方式，默认 newest"),
              p("limit", "integer", "最多返回条数，默认 20"),
              p("mine", "boolean", "仅返回当前管理员受理的举报")),
          "admin",
          false,
          "insight"),
      spec(
          "get_report",
          "按举报编号查看完整详情，包括分类、描述、状态、优先级、处理人、备注、玩家回复与证据摘要。",
          params(p("id", "integer", "举报编号，必填")),
          "admin",
          false,
          "insight"),
      spec(
          "get_players",
          "查看玩家档案目录：被举报次数、举报他人次数、未结案数、在线状态，可按 q 过滤、按 reports/open/recent 排序。",
          params(
              p("q", "string", "玩家名关键词"),
              p("sort", "string", "reports/open/recent，默认 reports"),
              p("limit", "integer", "最多返回条数，默认 20")),
          "admin",
          false,
          "insight"),
      spec(
          "get_watchlist",
          "查看当前管理员的关注玩家列表及其累计举报与未结案数量。",
          params(),
          "watch",
          false,
          "insight"),
      spec(
          "get_audit",
          "查看最近操作审计日志，可按 actor、action、q 过滤。用于核查谁在何时处理了什么。",
          params(
              p("q", "string", "关键词"),
              p("actor", "string", "操作者名称"),
              p("action", "string", "动作名称"),
              p("limit", "integer", "最多返回条数，默认 10")),
          "admin",
          false,
          "insight"),
      spec(
          "get_config",
          "查询配置中心的键值（密钥自动掩码）。可按 prefix 或 q 过滤，用于回答当前阈值/开关问题。",
          params(
              p("prefix", "string", "配置键前缀，例如 web-api.agent"),
              p("q", "string", "配置键关键词"),
              p("limit", "integer", "最多返回条数，默认 30")),
          "config",
          false,
          "insight"),
      spec(
          "get_staff",
          "查看当前在线且拥有 reportdesk.admin 权限的管理员名单，用于指派任务前确认在线人选。",
          params(),
          "admin",
          false,
          "insight"),
      spec(
          "claim_report",
          "受理/认领一条举报，将其状态从待受理改为已受理并归属当前管理员。",
          params(p("id", "integer", "举报编号，必填")),
          "admin",
          false,
          "triage"),
      spec(
          "release_report",
          "释放当前管理员受理的举报，使其回到待受理队列。",
          params(p("id", "integer", "举报编号，必填")),
          "admin",
          false,
          "triage"),
      spec(
          "close_report",
          "对举报结案。verdict 必填且只能是 resolved(成立)、rejected(不成立)、duplicate(重复)、insufficient(证据不足)；note 为结案说明。",
          params(
              p("id", "integer", "举报编号，必填"),
              p("verdict", "string", "结案判定，必填"),
              p("note", "string", "结案说明")),
          "close",
          false,
          "triage"),
      spec(
          "reopen_report",
          "重新打开一条已结案举报，使其恢复待受理。",
          params(p("id", "integer", "举报编号，必填")),
          "close",
          false,
          "triage"),
      spec(
          "add_note",
          "给举报添加内部管理员备注（玩家不可见）。",
          params(
              p("id", "integer", "举报编号，必填"),
              p("text", "string", "备注内容，必填")),
          "admin",
          false,
          "triage"),
      spec(
          "add_reply",
          "给举报添加对举报人可见的管理员回复。",
          params(
              p("id", "integer", "举报编号，必填"),
              p("text", "string", "回复内容，必填")),
          "admin",
          false,
          "triage"),
      spec(
          "assign_report",
          "把未受理举报指派给在线管理员 staff（须有 reportdesk.admin 权限）。",
          params(
              p("id", "integer", "举报编号，必填"),
              p("staff", "string", "在线管理员游戏名，必填")),
          "assign",
          false,
          "triage"),
      spec(
          "transfer_report",
          "把已受理举报转派给另一位在线管理员 staff。",
          params(
              p("id", "integer", "举报编号，必填"),
              p("staff", "string", "在线管理员游戏名，必填")),
          "assign",
          false,
          "triage"),
      spec(
          "bulk_close",
          "批量结案多条举报。ids 为举报编号数组，verdict 为结案判定，note 为统一说明。",
          params(
              p("ids", "array", "举报编号数组，必填"),
              p("verdict", "string", "结案判定，必填"),
              p("note", "string", "结案说明")),
          "close",
          true,
          "triage"),
      spec(
          "watch_player",
          "将玩家加入当前管理员的关注列表（已存在则不做变更）。",
          params(p("target", "string", "玩家名，必填")),
          "watch",
          false,
          "triage"),
      spec(
          "unwatch_player",
          "将玩家从当前管理员的关注列表移除。",
          params(p("target", "string", "玩家名，必填")),
          "watch",
          false,
          "triage"),
      spec(
          "set_config",
          "修改 config.yml 中一个标量配置键。path 必须是已知配置路径，value 为新值；密钥类配置在界面中始终掩码，如需设置请提供明文新值。",
          params(
              p("path", "string", "配置键路径，必填"),
              p("value", "string", "新值，必填")),
          "config",
          true,
          "system"),
      spec(
          "reload_config",
          "在线重载插件配置并重建网页监听。",
          params(),
          "config",
          true,
          "system"),
      spec(
          "purge_old_reports",
          "清理早于 days 天的全部举报记录（不可恢复）。默认使用配置的保留天数。",
          params(p("days", "integer", "清理多少天以前的举报")),
          "maintenance",
          true,
          "system"),
      spec(
          "backup_flush",
          "触发一次举报数据落盘与备份刷新。",
          params(),
          "maintenance",
          true,
          "system"));

  private static final Map<String, ToolSpec> BY_NAME;

  static {
    Map<String, ToolSpec> map = new LinkedHashMap<>();
    for (ToolSpec spec : SPECS) {
      map.put(spec.name(), spec);
    }
    BY_NAME = Map.copyOf(map);
  }

  private WebAgentTools() {}

  /** Full catalogue (used to render the capability matrix in the browser). */
  public static List<ToolSpec> catalog() {
    return SPECS;
  }

  /** Catalogue filtered to the permissions and access tier held by the current browser session. */
  public static List<ToolSpec> permitted(WebAgentBridge bridge) {
    List<ToolSpec> result = new ArrayList<>();
    for (ToolSpec spec : SPECS) {
      if (allowed(spec, bridge)) {
        result.add(spec);
      }
    }
    return result;
  }

  /** True when both the fine-grained permission node and the console tier allow this tool. */
  public static boolean allowed(ToolSpec spec, WebAgentBridge bridge) {
    return bridge.has(spec.permission())
        && bridge.tier().allowsTool(spec.group(), spec.permission(), spec.destructive());
  }

  public static ToolSpec find(String name) {
    return name == null ? null : BY_NAME.get(name);
  }

  /** Executes one tool call after validating its arguments and the session's permission. */
  public static ToolOutcome execute(String name, JsonObject arguments, WebAgentBridge bridge) {
    long started = System.nanoTime();
    JsonObject args = arguments == null ? new JsonObject() : arguments;
    ToolSpec spec = BY_NAME.get(name);
    if (spec == null) {
      return failure(name, args, "未知工具：" + name);
    }
    try {
      bridge.require(spec.permission());
      if (!bridge.tier().allowsTool(spec.group(), spec.permission(), spec.destructive())) {
        throw new WebAgentBridge.ForbiddenException(spec.permission());
      }
      Before before = beforeState(spec.name(), args, bridge);
      ToolOutcome outcome = dispatch(spec, args, bridge);
      Undo undo =
          outcome.ok() && !outcome.confirmationRequired()
              ? inverse(spec.name(), args, before, bridge)
              : null;
      return new ToolOutcome(
          outcome.name(),
          outcome.arguments(),
          outcome.ok(),
          outcome.summary(),
          outcome.data(),
          outcome.confirmationRequired(),
          outcome.confirmId(),
          elapsed(started),
          undo);
    } catch (WebAgentBridge.ForbiddenException forbidden) {
      return failure(name, args, "当前账号缺少权限：" + spec.permission());
    } catch (IllegalArgumentException invalid) {
      return failure(name, args, invalid.getMessage());
    } catch (RuntimeException exception) {
      return failure(name, args, "执行失败：" + exception.getMessage());
    }
  }

  /**
   * Replays the inverse actions of an administrator-approved undo. Each action goes through the
   * normal {@link #execute} path, so permissions, validators, audit and SSE broadcasts still apply.
   */
  public static List<ToolOutcome> executeUndo(Undo undo, WebAgentBridge bridge) {
    List<ToolOutcome> outcomes = new ArrayList<>();
    for (UndoAction action : undo.actions()) {
      outcomes.add(execute(action.tool(), action.arguments(), bridge));
    }
    return outcomes;
  }

  record Before(String staff, Boolean watched, String configValue) {}

  /** Captures the pre-mutation state needed to construct a faithful inverse operation. */
  static Before beforeState(String name, JsonObject args, WebAgentBridge bridge) {
    return switch (name) {
      case "assign_report", "transfer_report" -> new Before(
          bridge.repository().get(requiredId(args, "id")).map(Report::claimedByName).orElse(""),
          null,
          null);
      case "watch_player", "unwatch_player" -> new Before(
          null,
          bridge.watchlist().isWatching(bridge.staffId(), str(args, "target", "").trim()),
          null);
      case "set_config" -> {
        ConfigKey key = ConfigKeys.find(str(args, "path", "").trim()).orElse(null);
        yield key == null ? null : new Before(null, null, String.valueOf(key.current(bridge.config())));
      }
      default -> null;
    };
  }

  static Undo inverse(String name, JsonObject args, Before before, WebAgentBridge bridge) {
    return switch (name) {
      case "claim_report" -> single(
          "撤回受理 #" + requiredId(args, "id"), "release_report", idArgs(requiredId(args, "id")));
      case "release_report" -> single(
          "撤回释放 #" + requiredId(args, "id"), "claim_report", idArgs(requiredId(args, "id")));
      case "close_report" -> single(
          "撤回结案 #" + requiredId(args, "id"), "reopen_report", idArgs(requiredId(args, "id")));
      case "assign_report", "transfer_report" -> inverseAssign(args, before, bridge);
      case "watch_player" -> before == null
          ? null
          : single(
              "撤回关注变更 " + str(args, "target", ""),
              Boolean.TRUE.equals(before.watched()) ? "watch_player" : "unwatch_player",
              targetArgs(str(args, "target", "")));
      case "unwatch_player" -> before != null && Boolean.TRUE.equals(before.watched())
          ? single("撤回移除关注 " + str(args, "target", ""), "watch_player", targetArgs(str(args, "target", "")))
          : null;
      case "bulk_close" -> inverseBulkClose(args);
      case "set_config" -> inverseConfig(args, before);
      default -> null;
    };
  }

  private static Undo inverseAssign(JsonObject args, Before before, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    String previous = before == null || before.staff() == null ? "" : before.staff().trim();
    if (previous.isEmpty()) {
      return single("撤回指派 #" + id, "release_report", idArgs(id));
    }
    if (!bridge.onlineStaff().contains(previous)) {
      return null;
    }
    JsonObject restore = new JsonObject();
    restore.addProperty("id", id);
    restore.addProperty("staff", previous);
    return single("撤回指派 #" + id + " → " + previous, "assign_report", restore);
  }

  private static Undo inverseBulkClose(JsonObject args) {
    JsonArray raw = args.has("ids") && args.get("ids").isJsonArray() ? args.getAsJsonArray("ids") : new JsonArray();
    List<UndoAction> actions = new ArrayList<>();
    for (JsonElement element : raw) {
      long id = parseId(element.getAsString());
      if (id > 0) {
        actions.add(new UndoAction("reopen_report", idArgs(id), "重开 #" + id));
      }
    }
    return actions.isEmpty() ? null : new Undo("撤回批量结案 " + actions.size() + " 条", actions);
  }

  private static Undo inverseConfig(JsonObject args, Before before) {
    if (before == null || before.configValue() == null) {
      return null;
    }
    String path = str(args, "path", "").trim();
    JsonObject restore = new JsonObject();
    restore.addProperty("path", path);
    restore.addProperty("value", before.configValue());
    return new Undo("撤回配置修改 " + path, List.of(new UndoAction("set_config", restore, "恢复 " + path)));
  }

  private static Undo single(String label, String tool, JsonObject arguments) {
    return new Undo(label, List.of(new UndoAction(tool, arguments, label)));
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

  private static long elapsed(long started) {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
  }

  private static ToolOutcome failure(String name, JsonObject args, String reason) {
    return new ToolOutcome(name, args, false, reason, null, false, null, 0L);
  }

  private static ToolOutcome ok(String name, JsonObject args, String summary, JsonObject data) {
    return new ToolOutcome(name, args, true, summary, data, false, null, 0L);
  }

  private static ToolOutcome dispatch(ToolSpec spec, JsonObject args, WebAgentBridge bridge) {
    return switch (spec.name()) {
      case "get_overview" -> overview(bridge);
      case "search_reports" -> searchReports(args, bridge);
      case "get_report" -> getReport(args, bridge);
      case "get_players" -> getPlayers(args, bridge);
      case "get_watchlist" -> getWatchlist(bridge);
      case "get_audit" -> getAudit(args, bridge);
      case "get_config" -> getConfig(args, bridge);
      case "get_staff" -> getStaff(bridge);
      case "claim_report" -> claim(args, bridge);
      case "release_report" -> release(args, bridge);
      case "close_report" -> close(args, bridge);
      case "reopen_report" -> reopen(args, bridge);
      case "add_note" -> addNote(args, bridge);
      case "add_reply" -> addReply(args, bridge);
      case "assign_report" -> assign(args, bridge, false);
      case "transfer_report" -> assign(args, bridge, true);
      case "bulk_close" -> bulkClose(args, bridge);
      case "watch_player" -> watch(args, bridge, true);
      case "unwatch_player" -> watch(args, bridge, false);
      case "set_config" -> setConfig(args, bridge);
      case "reload_config" -> reload(bridge);
      case "purge_old_reports" -> purge(args, bridge);
      case "backup_flush" -> backupFlush(bridge);
      default -> failure(spec.name(), args, "未实现的工具：" + spec.name());
    };
  }

  // -------------------------------------------------------------------
  // Read tools
  // -------------------------------------------------------------------

  private static ToolOutcome overview(WebAgentBridge bridge) {
    var reports = bridge.repository().snapshot();
    ReportStats.Computed computed = ReportStats.computeWithOverdue(reports, System.currentTimeMillis());
    ReportStats stats = computed.stats();
    JsonObject data = new JsonObject();
    data.addProperty("total", stats.total());
    data.addProperty("open", stats.open());
    data.addProperty("claimed", stats.claimed());
    data.addProperty("closed", stats.closed());
    data.addProperty("resolved", stats.resolved());
    data.addProperty("rejected", stats.rejected());
    data.addProperty("duplicate", stats.duplicate());
    data.addProperty("autoClosed", stats.autoClosed());
    data.addProperty("overdue", computed.overdue());
    data.addProperty("onlinePlayers", bridge.onlineNames().size());
    data.addProperty("onlineStaff", bridge.onlineStaff().size());
    JsonObject byCategory = new JsonObject();
    stats.byCategory().forEach(byCategory::addProperty);
    data.add("byCategory", byCategory);
    JsonArray targets = new JsonArray();
    for (var entry : stats.topTargets(10)) {
      JsonObject row = new JsonObject();
      row.addProperty("target", entry.getKey());
      row.addProperty("count", entry.getValue());
      targets.add(row);
    }
    data.add("topTargets", targets);
    try {
      HealthMetricsService.Snapshot health =
          bridge.healthMetrics().snapshot().get(5, TimeUnit.SECONDS);
      if (health != null) {
        JsonObject h = new JsonObject();
        h.addProperty("createdLast24h", health.createdLast24h());
        h.addProperty("closedLast24h", health.closedLast24h());
        h.addProperty("storageBytes", health.storageBytes());
        h.addProperty("auditLines", health.auditLines());
        data.add("health", h);
      }
    } catch (Exception ignored) {
      // Health metrics are optional; the core overview always succeeds.
    }
    String summary =
        "总计 "
            + stats.total()
            + " 条举报，待受理 "
            + stats.open()
            + "，已受理 "
            + stats.claimed()
            + "，SLA 超时 "
            + computed.overdue()
            + " 条。";
    return ok("get_overview", new JsonObject(), summary, data);
  }

  private static ToolOutcome searchReports(JsonObject args, WebAgentBridge bridge) {
    String status = str(args, "status", "all").toLowerCase(Locale.ROOT);
    String category = str(args, "category", "all");
    String priority = str(args, "priority", "all").toUpperCase(Locale.ROOT);
    String q = str(args, "q", "");
    String sort = str(args, "sort", "newest").toLowerCase(Locale.ROOT);
    int limit = bounded(str(args, "limit", String.valueOf(MAX_LIST_ITEMS)), int.class, 1, MAX_LIST_ITEMS, MAX_LIST_ITEMS);
    boolean mine = bool(args, "mine", false);

    Set<ReportStatus> statuses;
    if ("closed".equals(status)) {
      statuses = Set.of(ReportStatus.RESOLVED, ReportStatus.REJECTED, ReportStatus.DUPLICATE, ReportStatus.AUTO_CLOSED);
    } else if ("overdue".equals(status)) {
      statuses = Set.of(ReportStatus.OPEN, ReportStatus.CLAIMED);
    } else {
      ReportStatus parsed = ReportStatus.parse(status.toUpperCase(Locale.ROOT), null);
      statuses = parsed == null ? Set.of() : Set.of(parsed);
    }
    Set<ReportPriority> priorities;
    try {
      priorities = Set.of(ReportPriority.valueOf(priority));
    } catch (IllegalArgumentException ignored) {
      priorities = Set.of();
    }
    ReportFilter.SortOrder order =
        switch (sort) {
          case "oldest" -> ReportFilter.SortOrder.OLDEST;
          case "priority" -> ReportFilter.SortOrder.PRIORITY;
          case "smart" -> ReportFilter.SortOrder.SMART;
          default -> ReportFilter.SortOrder.NEWEST;
        };
    ReportFilter filter =
        new ReportFilter(
            statuses,
            "all".equals(category) ? "" : category,
            q,
            null,
            order,
            priorities,
            "overdue".equals(status));
    List<Report> matches = bridge.repository().filter(filter);
    if (mine) {
      matches =
          matches.stream()
              .filter(report -> bridge.actor().equalsIgnoreCase(report.claimedByName()))
              .toList();
    }
    JsonArray items = new JsonArray();
    for (Report report : matches) {
      if (items.size() >= limit) {
        break;
      }
      JsonObject row = new JsonObject();
      row.addProperty("id", report.id());
      row.addProperty("target", report.targetName());
      row.addProperty("reporter", report.reporterName());
      row.addProperty("category", report.category());
      row.addProperty("status", WebDto.status(report));
      row.addProperty("priority", WebDto.priority(report.priority()));
      row.addProperty("claimedBy", report.claimedByName() == null ? "" : report.claimedByName());
      row.addProperty("createdAt", report.createdAt());
      row.addProperty("slaDueAt", report.slaDueAt());
      row.addProperty("overdue", isOverdue(report));
      row.addProperty("detail", truncate(report.detail(), MAX_DETAIL_CHARS));
      items.add(row);
    }
    JsonObject data = new JsonObject();
    data.addProperty("matched", matches.size());
    data.add("items", items);
    String summary = "匹配 " + matches.size() + " 条举报，返回前 " + items.size() + " 条。";
    return ok("search_reports", args, summary, data);
  }

  private static ToolOutcome getReport(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    Report report = bridge.repository().get(id).orElse(null);
    if (report == null) {
      return failure("get_report", args, "举报 #" + id + " 不存在");
    }
    String json = new com.google.gson.Gson().toJson(WebDto.report(report));
    JsonObject data = JsonParserObject(json);
    return ok("get_report", args, "已读取举报 #" + id + " 的完整详情。", data);
  }

  private static ToolOutcome getPlayers(JsonObject args, WebAgentBridge bridge) {
    String q = str(args, "q", "").trim().toLowerCase(Locale.ROOT);
    String sort = str(args, "sort", "reports").toLowerCase(Locale.ROOT);
    int limit = bounded(str(args, "limit", String.valueOf(MAX_LIST_ITEMS)), int.class, 1, MAX_LIST_ITEMS, MAX_LIST_ITEMS);
    Set<String> online = bridge.onlineNames();
    Map<String, JsonObject> map = new LinkedHashMap<>();
    for (Report report : bridge.repository().snapshot()) {
      JsonObject target = map.computeIfAbsent(report.targetName(), name -> playerRow(name, online));
      target.addProperty("asTarget", target.get("asTarget").getAsInt() + 1);
      target.addProperty("last", Math.max(target.get("last").getAsLong(), report.createdAt()));
      if (isOpen(report)) {
        target.addProperty("open", target.get("open").getAsInt() + 1);
      }
      JsonObject reporter = map.computeIfAbsent(report.reporterName(), name -> playerRow(name, online));
      reporter.addProperty("asReporter", reporter.get("asReporter").getAsInt() + 1);
    }
    List<JsonObject> rows = new ArrayList<>();
    for (JsonObject row : map.values()) {
      if (!q.isEmpty() && !row.get("name").getAsString().toLowerCase(Locale.ROOT).contains(q)) {
        continue;
      }
      rows.add(row);
    }
    Comparator<JsonObject> comparator =
        switch (sort) {
          case "open" -> Comparator.comparingInt((JsonObject r) -> r.get("open").getAsInt()).reversed();
          case "recent" -> Comparator.comparingLong((JsonObject r) -> r.get("last").getAsLong()).reversed();
          default -> Comparator.comparingInt((JsonObject r) -> r.get("asTarget").getAsInt()).reversed();
        };
    rows.sort(comparator.thenComparing(r -> r.get("name").getAsString()));
    JsonArray items = new JsonArray();
    for (JsonObject row : rows) {
      if (items.size() >= limit) {
        break;
      }
      items.add(row);
    }
    JsonObject data = new JsonObject();
    data.addProperty("matched", rows.size());
    data.add("items", items);
    return ok("get_players", args, "匹配 " + rows.size() + " 名玩家，返回前 " + items.size() + " 名。", data);
  }

  private static JsonObject playerRow(String name, Set<String> online) {
    JsonObject row = new JsonObject();
    row.addProperty("name", name);
    row.addProperty("asTarget", 0);
    row.addProperty("asReporter", 0);
    row.addProperty("open", 0);
    row.addProperty("last", 0L);
    row.addProperty("online", online.contains(name.toLowerCase(Locale.ROOT)));
    return row;
  }

  private static ToolOutcome getWatchlist(WebAgentBridge bridge) {
    JsonArray items = new JsonArray();
    for (var entry : bridge.watchlist().watchedBy(bridge.staffId())) {
      JsonObject row = new JsonObject();
      row.addProperty("target", entry.targetName());
      row.addProperty("at", entry.createdAt());
      items.add(row);
    }
    JsonObject data = new JsonObject();
    data.add("items", items);
    return ok("get_watchlist", new JsonObject(), "当前关注 " + items.size() + " 名玩家。", data);
  }

  private static ToolOutcome getAudit(JsonObject args, WebAgentBridge bridge) {
    int limit = bounded(str(args, "limit", "10"), int.class, 1, MAX_LIST_ITEMS, 10);
    AuditQuery query =
        new AuditQuery(
            null,
            str(args, "actor", ""),
            str(args, "action", ""),
            str(args, "q", ""),
            0L,
            0L);
    try {
      AuditStorage.AuditResult result = bridge.auditStorage().query(query, 1, limit).get(5, TimeUnit.SECONDS);
      JsonArray items = new JsonArray();
      for (String line : result.lines()) {
        AuditEntry entry = AuditEntry.fromLine(line);
        if (entry == null) {
          continue;
        }
        JsonObject row = new JsonObject();
        row.addProperty("at", entry.timestamp());
        row.addProperty("actor", entry.actorName());
        row.addProperty("action", entry.action());
        row.addProperty("reportId", entry.reportId());
        row.addProperty("detail", truncate(entry.detail(), MAX_DETAIL_CHARS));
        items.add(row);
      }
      JsonObject data = new JsonObject();
      data.addProperty("totalItems", result.totalItems());
      data.add("items", items);
      return ok("get_audit", args, "返回最近 " + items.size() + " 条审计记录。", data);
    } catch (Exception exception) {
      return failure("get_audit", args, "审计读取失败：" + exception.getMessage());
    }
  }

  private static ToolOutcome getConfig(JsonObject args, WebAgentBridge bridge) {
    String prefix = str(args, "prefix", "").trim().toLowerCase(Locale.ROOT);
    String q = str(args, "q", "").trim().toLowerCase(Locale.ROOT);
    int limit = bounded(str(args, "limit", "30"), int.class, 1, 100, 30);
    PluginConfig config = bridge.config();
    JsonArray items = new JsonArray();
    for (ConfigKey key : ConfigKeys.all()) {
      if (!prefix.isEmpty() && !key.path().startsWith(prefix)) {
        continue;
      }
      if (!q.isEmpty() && !key.path().contains(q)) {
        continue;
      }
      if (items.size() >= limit) {
        break;
      }
      JsonObject row = new JsonObject();
      row.addProperty("path", key.path());
      row.addProperty("value", key.display(key.current(config)));
      row.addProperty("secret", key.secret());
      row.addProperty("restartRequired", key.restartRequired());
      items.add(row);
    }
    JsonObject data = new JsonObject();
    data.add("items", items);
    return ok("get_config", args, "返回 " + items.size() + " 项配置（密钥已掩码）。", data);
  }

  private static ToolOutcome getStaff(WebAgentBridge bridge) {
    JsonArray items = new JsonArray();
    for (String name : bridge.onlineStaff()) {
      items.add(name);
    }
    JsonObject data = new JsonObject();
    data.add("names", items);
    return ok("get_staff", new JsonObject(), "在线管理员 " + items.size() + " 名。", data);
  }

  // -------------------------------------------------------------------
  // Triage tools
  // -------------------------------------------------------------------

  private static ToolOutcome claim(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    var outcome = bridge.onMain(() -> bridge.reportService().claim(current(id, bridge), ZERO_UUID, bridge.actor()));
    if (!outcome.success()) {
      return failure("claim_report", args, "受理失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_CLAIM", "#" + id);
    bridge.broadcast("reports");
    return ok("claim_report", args, "已受理举报 #" + id + "。", reportData(outcome.report()));
  }

  private static ToolOutcome release(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    var outcome = bridge.onMain(() -> bridge.reportService().release(current(id, bridge), ZERO_UUID, bridge.actor()));
    if (!outcome.success()) {
      return failure("release_report", args, "释放失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_RELEASE", "#" + id);
    bridge.broadcast("reports");
    return ok("release_report", args, "已释放举报 #" + id + "。", reportData(outcome.report()));
  }

  private static ToolOutcome close(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    Verdict verdict = Verdict.parse(str(args, "verdict", ""));
    if (verdict == null) {
      return failure("close_report", args, "无效结案判定，可选 resolved/rejected/duplicate/insufficient");
    }
    String note = limitedText(args, "note", bridge.config().security().noteMaxLength());
    var outcome =
        bridge.onMain(
            () ->
                bridge
                    .reportService()
                    .close(current(id, bridge), verdict, ZERO_UUID, bridge.actor(), note));
    if (!outcome.success()) {
      return failure("close_report", args, "结案失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_CLOSE", "#" + id + " " + verdict.name());
    bridge.broadcast("reports");
    return ok("close_report", args, "举报 #" + id + " 已结案（" + verdict.name() + "）。", reportData(outcome.report()));
  }

  private static ToolOutcome reopen(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    var outcome = bridge.onMain(() -> bridge.reportService().reopen(current(id, bridge), bridge.actor()));
    if (!outcome.success()) {
      return failure("reopen_report", args, "重新打开失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_REOPEN", "#" + id);
    bridge.broadcast("reports");
    return ok("reopen_report", args, "举报 #" + id + " 已重新打开。", reportData(outcome.report()));
  }

  private static ToolOutcome addNote(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    String text = requiredText(args, "text", bridge.config().security().noteMaxLength());
    var outcome = bridge.onMain(() -> bridge.reportService().addNote(current(id, bridge), bridge.actor(), text));
    if (!outcome.success()) {
      return failure("add_note", args, "添加备注失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_NOTE", "#" + id);
    bridge.broadcast("reports");
    return ok("add_note", args, "已给举报 #" + id + " 添加内部备注。", reportData(outcome.report()));
  }

  private static ToolOutcome addReply(JsonObject args, WebAgentBridge bridge) {
    long id = requiredId(args, "id");
    String text = requiredText(args, "text", bridge.config().replies().maxLength());
    var outcome =
        bridge.onMain(
            () -> bridge.reportService().addReply(current(id, bridge), ZERO_UUID, bridge.actor(), text, true));
    if (!outcome.success()) {
      return failure("add_reply", args, "添加回复失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_REPLY", "#" + id);
    bridge.broadcast("reports");
    return ok("add_reply", args, "已给举报 #" + id + " 添加管理员回复。", reportData(outcome.report()));
  }

  private static ToolOutcome assign(JsonObject args, WebAgentBridge bridge, boolean transfer) {
    long id = requiredId(args, "id");
    String staff = str(args, "staff", "").trim();
    if (staff.isEmpty() || !bridge.onlineStaff().contains(staff)) {
      return failure(transfer ? "transfer_report" : "assign_report", args, "管理员 " + staff + " 不在线或无管理权限");
    }
    var outcome =
        bridge.onMain(
            () -> {
              org.bukkit.entity.Player player = org.bukkit.Bukkit.getPlayerExact(staff);
              if (player == null || !player.hasPermission("reportdesk.admin")) {
                return null;
              }
              return transfer
                  ? bridge.reportService().transfer(
                      current(id, bridge), ZERO_UUID, bridge.actor(), player, bridge.has("close"))
                  : bridge.reportService().assign(current(id, bridge), ZERO_UUID, bridge.actor(), player);
            });
    String name = transfer ? "transfer_report" : "assign_report";
    if (outcome == null) {
      return failure(name, args, "目标管理员不在当前服务器或权限不足");
    }
    if (!outcome.success()) {
      return failure(name, args, (transfer ? "转派" : "指派") + "失败：" + outcome.messageKey());
    }
    bridge.audit(transfer ? "WEB_AGENT_TRANSFER" : "WEB_AGENT_ASSIGN", "#" + id + " -> " + staff);
    bridge.broadcast("reports");
    return ok(name, args, "举报 #" + id + " 已" + (transfer ? "转派" : "指派") + "给 " + staff + "。", reportData(outcome.report()));
  }

  private static ToolOutcome bulkClose(JsonObject args, WebAgentBridge bridge) {
    Verdict verdict = Verdict.parse(str(args, "verdict", ""));
    if (verdict == null) {
      return failure("bulk_close", args, "无效结案判定");
    }
    JsonArray raw = args.has("ids") && args.get("ids").isJsonArray() ? args.getAsJsonArray("ids") : new JsonArray();
    int max = bridge.config().reports().bulkMax();
    if (raw.isEmpty() || raw.size() > max) {
      return failure("bulk_close", args, "ids 数量必须在 1-" + max + " 之间");
    }
    List<Long> ids = new ArrayList<>();
    for (JsonElement element : raw) {
      long id = parseId(element.getAsString());
      if (id <= 0) {
        return failure("bulk_close", args, "包含无效举报编号");
      }
      ids.add(id);
    }
    String note = limitedText(args, "note", bridge.config().security().noteMaxLength());
    var outcome =
        bridge.onMain(
            () -> bridge.reportService().bulkClose(ids, verdict, ZERO_UUID, bridge.actor(), note));
    if (!outcome.success()) {
      return failure("bulk_close", args, "批量结案失败：" + outcome.messageKey());
    }
    bridge.audit("WEB_AGENT_BULK_CLOSE", "ids=" + ids + " verdict=" + verdict.name());
    bridge.broadcast("reports");
    return ok("bulk_close", args, "已批量结案 " + ids.size() + " 条举报。", null);
  }

  private static ToolOutcome watch(JsonObject args, WebAgentBridge bridge, boolean add) {
    String target = str(args, "target", "").trim();
    if (!bridge.validPlayerName(target)) {
      return failure(add ? "watch_player" : "unwatch_player", args, "无效玩家名");
    }
    var outcome =
        add
            ? bridge.watchlist().toggle(bridge.staffId(), target)
            : bridge.watchlist().remove(bridge.staffId(), target);
    bridge.audit(add ? "WEB_AGENT_WATCH" : "WEB_AGENT_UNWATCH", target);
    bridge.broadcast("watchlist");
    return ok(
        add ? "watch_player" : "unwatch_player",
        args,
        "关注操作结果：" + outcome.name() + "（" + target + "）",
        null);
  }

  // -------------------------------------------------------------------
  // System tools
  // -------------------------------------------------------------------

  private static ToolOutcome setConfig(JsonObject args, WebAgentBridge bridge) {
    String path = str(args, "path", "").trim();
    String value = str(args, "value", "");
    ConfigKey key = ConfigKeys.find(path).orElse(null);
    if (key == null) {
      return failure("set_config", args, "未知配置键：" + path);
    }
    if (key.secret() && ConfigKey.isMask(value)) {
      return failure("set_config", args, "拒绝写入掩码占位符");
    }
    try {
      key.parse(value);
    } catch (IllegalArgumentException invalid) {
      return failure("set_config", args, "配置值非法：" + invalid.getMessage());
    }
    ConfigEditService.Result result;
    try {
      result = bridge.setConfig(key, value).get(10, TimeUnit.SECONDS);
    } catch (Exception exception) {
      return failure("set_config", args, "配置写入失败：" + exception.getMessage());
    }
    if (!result.ok()) {
      return failure("set_config", args, "配置写入被拒绝：" + result.status());
    }
    bridge.audit(
        "WEB_AGENT_CONFIG_SET",
        key.secret() ? key.path() + " = <redacted>" : key.path() + " = " + value);
    bridge.broadcast("config");
    return ok("set_config", args, "配置 " + key.path() + " 已更新。", null);
  }

  private static ToolOutcome reload(WebAgentBridge bridge) {
    bridge.reloadConfig();
    bridge.audit("WEB_AGENT_RELOAD", "");
    bridge.broadcast("config");
    return ok("reload_config", new JsonObject(), "插件配置已重载。", null);
  }

  private static ToolOutcome purge(JsonObject args, WebAgentBridge bridge) {
    int days = bounded(str(args, "days", String.valueOf(bridge.config().reports().retentionDays())),
        int.class, 0, 3650, bridge.config().reports().retentionDays());
    try {
      var outcome = bridge.purgeOlderThan(days).get(30, TimeUnit.SECONDS);
      bridge.audit("WEB_AGENT_PURGE", "days=" + days + " removed=" + outcome.purgedReports());
      bridge.broadcast("reports");
      JsonObject data = new JsonObject();
      data.addProperty("purged", outcome.purgedReports());
      return ok("purge_old_reports", args, "已清理 " + outcome.purgedReports() + " 条过期举报。", data);
    } catch (Exception exception) {
      return failure("purge_old_reports", args, "清理失败：" + exception.getMessage());
    }
  }

  private static ToolOutcome backupFlush(WebAgentBridge bridge) {
    bridge.flush();
    bridge.audit("WEB_AGENT_BACKUP", "");
    return ok("backup_flush", new JsonObject(), "已触发数据落盘与备份刷新。", null);
  }

  // -------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------

  private static Report current(long id, WebAgentBridge bridge) {
    return bridge.repository().get(id).orElse(null);
  }

  private static JsonObject reportData(Report report) {
    if (report == null) {
      return null;
    }
    return JsonParserObject(new com.google.gson.Gson().toJson(WebDto.report(report)));
  }

  private static JsonObject JsonParserObject(String json) {
    return com.google.gson.JsonParser.parseString(json).getAsJsonObject();
  }

  private static boolean isOpen(Report report) {
    return report.status() == ReportStatus.OPEN || report.status() == ReportStatus.CLAIMED;
  }

  private static boolean isOverdue(Report report) {
    if (!isOpen(report)) {
      return false;
    }
    long due = report.slaDueAt() > 0 ? report.slaDueAt() : report.createdAt();
    return System.currentTimeMillis() > due;
  }

  private static String str(JsonObject args, String key, String fallback) {
    if (!args.has(key) || args.get(key).isJsonNull()) {
      return fallback;
    }
    JsonElement element = args.get(key);
    return element.isJsonPrimitive() ? element.getAsString() : fallback;
  }

  private static boolean bool(JsonObject args, String key, boolean fallback) {
    if (!args.has(key) || !args.get(key).isJsonPrimitive()) {
      return fallback;
    }
    return args.get(key).getAsBoolean();
  }

  private static <T extends Number> int bounded(String raw, Class<T> type, int min, int max, int fallback) {
    try {
      int value = Integer.parseInt(raw.trim());
      return Math.max(min, Math.min(max, value));
    } catch (RuntimeException ignored) {
      return fallback;
    }
  }

  private static long parseId(String raw) {
    try {
      return Long.parseLong(raw.trim());
    } catch (RuntimeException ignored) {
      return -1L;
    }
  }

  private static long requiredId(JsonObject args, String key) {
    long value = parseId(str(args, key, ""));
    if (value <= 0) {
      throw new IllegalArgumentException("缺少有效举报编号 " + key);
    }
    return value;
  }

  private static String requiredText(JsonObject args, String key, int maxLength) {
    String value = str(args, key, "").trim();
    if (value.isEmpty()) {
      throw new IllegalArgumentException("缺少必填内容 " + key);
    }
    if (maxLength > 0 && value.length() > maxLength) {
      throw new IllegalArgumentException(key + " 超过最大长度 " + maxLength);
    }
    return value;
  }

  private static String limitedText(JsonObject args, String key, int maxLength) {
    String value = str(args, key, "").trim();
    return maxLength > 0 && value.length() > maxLength ? value.substring(0, maxLength) : value;
  }

  private static String truncate(String value, int max) {
    String text = value == null ? "" : value;
    return text.length() <= max ? text : text.substring(0, max) + "…";
  }

  private static ToolSpec spec(
      String name,
      String description,
      JsonObject parameters,
      String permission,
      boolean destructive,
      String group) {
    return new ToolSpec(name, description, parameters, permission, destructive, group);
  }

  private static JsonObject params(JsonObject... properties) {
    JsonObject schema = new JsonObject();
    schema.addProperty("type", "object");
    JsonObject props = new JsonObject();
    for (JsonObject property : properties) {
      String name = property.get("__name").getAsString();
      JsonObject copy = property.deepCopy();
      copy.remove("__name");
      props.add(name, copy);
    }
    schema.add("properties", props);
    return schema;
  }

  private static JsonObject p(String name, String type, String description) {
    JsonObject property = new JsonObject();
    property.addProperty("__name", name);
    property.addProperty("type", type);
    property.addProperty("description", description);
    return property;
  }

  /** Payload describing the tool catalogue for the browser capability matrix. */
  public static List<Map<String, Object>> payload(WebAgentBridge bridge) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (ToolSpec spec : SPECS) {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("name", spec.name());
      map.put("description", spec.description());
      map.put("permission", spec.permission());
      map.put("destructive", spec.destructive());
      map.put("group", spec.group());
      map.put("allowed", allowed(spec, bridge));
      items.add(map);
    }
    return items;
  }
}
