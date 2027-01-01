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
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic slash-command front end for the web admin agent.
 *
 * <p>Commands map one-to-one onto the {@link WebAgentTools} catalogue so administrators can run
 * every agent capability without configuring an LLM. Parsing only inspects the text and the
 * session's permissions; execution still goes through {@link WebAgentTools#execute}, preserving
 * validators, service-layer rules, permission checks, audit logging, SSE broadcasts and undo
 * tokens. Destructive commands use the same page confirmation flow as model-initiated calls.
 */
public final class WebAgentCommands {

  public record Definition(String command, String usage, String description, String tool) {}

  public record Parsed(String tool, JsonObject arguments, boolean help, String message) {}

  private static final List<Definition> DEFINITIONS =
      List.of(
          new Definition("help", "/help", "列出当前账号可用的全部命令与语法", null),
          new Definition("overview", "/overview", "查看举报总览、分类分布与高频目标", "get_overview"),
          new Definition(
              "reports",
              "/reports [status=open|claimed|closed|overdue] [category=] [priority=] [q=关键词] [sort=newest|oldest|priority|smart] [limit=20] [mine=true]",
              "按条件检索举报列表",
              "search_reports"),
          new Definition("report", "/report <编号>", "查看单条举报的完整详情", "get_report"),
          new Definition(
              "players", "/players [q=关键词] [sort=reports|open|recent] [limit=20]", "查看玩家档案目录", "get_players"),
          new Definition("watchlist", "/watchlist", "查看当前关注列表", "get_watchlist"),
          new Definition(
              "audit", "/audit [q=关键词] [actor=] [action=] [limit=10]", "查询最近审计记录", "get_audit"),
          new Definition(
              "config", "/config [prefix=web-api.agent] [q=关键词] [limit=30]", "读取配置项（密钥自动掩码）", "get_config"),
          new Definition("staff", "/staff", "查看当前在线管理员", "get_staff"),
          new Definition("claim", "/claim <编号>", "受理举报", "claim_report"),
          new Definition("release", "/release <编号>", "释放已受理举报", "release_report"),
          new Definition(
              "close", "/close <编号> <resolved|rejected|duplicate|insufficient> [备注]", "结案举报", "close_report"),
          new Definition("reopen", "/reopen <编号>", "重新打开已结案举报", "reopen_report"),
          new Definition("note", "/note <编号> <内部备注>", "添加内部备注", "add_note"),
          new Definition("reply", "/reply <编号> <玩家回复>", "向举报人发送回复", "add_reply"),
          new Definition("assign", "/assign <编号> <在线管理员>", "指派未受理举报", "assign_report"),
          new Definition("transfer", "/transfer <编号> <在线管理员>", "转派已受理举报", "transfer_report"),
          new Definition(
              "bulkclose",
              "/bulkclose <判定> <编号,编号,...> [备注]",
              "批量结案多条举报（破坏性，需确认）",
              "bulk_close"),
          new Definition("watch", "/watch <玩家名>", "关注玩家", "watch_player"),
          new Definition("unwatch", "/unwatch <玩家名>", "取消关注玩家", "unwatch_player"),
          new Definition("setconfig", "/setconfig <配置路径> <新值>", "修改配置（破坏性，需确认）", "set_config"),
          new Definition("reload", "/reload", "重载插件配置（破坏性，需确认）", "reload_config"),
          new Definition("purge", "/purge [天数]", "清理过期举报（破坏性，需确认）", "purge_old_reports"),
          new Definition("backup", "/backup", "触发落盘与备份刷新（破坏性，需确认）", "backup_flush"));

  private static final Map<String, Definition> BY_NAME;

  static {
    Map<String, Definition> map = new LinkedHashMap<>();
    for (Definition definition : DEFINITIONS) {
      map.put(definition.command(), definition);
    }
    BY_NAME = Map.copyOf(map);
  }

  private WebAgentCommands() {}

  /** Full command catalogue for the console's quick-reference panel. */
  public static List<Map<String, Object>> payload(WebAgentBridge bridge) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (Definition definition : DEFINITIONS) {
      WebAgentTools.ToolSpec spec =
          definition.tool() == null ? null : WebAgentTools.find(definition.tool());
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("command", definition.command());
      map.put("usage", definition.usage());
      map.put("description", definition.description());
      map.put("tool", definition.tool());
      map.put("permission", spec == null ? "admin" : spec.permission());
      map.put("destructive", spec != null && spec.destructive());
      map.put("allowed", spec == null || WebAgentTools.allowed(spec, bridge));
      items.add(map);
    }
    return items;
  }

  /** Parses one slash command into a tool name and validated argument object. */
  public static Parsed parse(String input, WebAgentBridge bridge) {
    String text = input == null ? "" : input.trim();
    if (!text.startsWith("/")) {
      return new Parsed(null, null, false, "仅支持以 / 开头的命令；输入 /help 查看语法");
    }
    List<String> tokens;
    try {
      tokens = tokenize(text);
    } catch (IllegalArgumentException invalid) {
      return new Parsed(null, null, false, "命令解析失败：" + invalid.getMessage());
    }
    if (tokens.isEmpty()) {
      return new Parsed(null, null, false, "空命令；输入 /help 查看语法");
    }
    String name = tokens.get(0).substring(1).toLowerCase(Locale.ROOT);
    if ("help".equals(name) || "commands".equals(name) || "?".equals(name)) {
      return new Parsed(null, null, true, helpText(bridge));
    }
    Definition definition = BY_NAME.get(name);
    if (definition == null) {
      return new Parsed(null, null, false, "未知命令 /" + name + "；输入 /help 查看可用命令");
    }
    WebAgentTools.ToolSpec spec = WebAgentTools.find(definition.tool());
    if (spec == null) {
      return new Parsed(null, null, false, "命令未实现 /" + name);
    }
    if (!bridge.has(spec.permission())) {
      return new Parsed(null, null, false, "当前账号缺少权限：" + spec.permission());
    }
    if (!bridge.tier().allowsTool(spec.group(), spec.permission(), spec.destructive())) {
      return new Parsed(null, null, false, "当前账号权限档位不允许执行：" + spec.permission());
    }
    try {
      JsonObject args = arguments(name, tokens.subList(1, tokens.size()), bridge);
      return new Parsed(definition.tool(), args, false, null);
    } catch (IllegalArgumentException invalid) {
      return new Parsed(
          null, null, false, "参数错误：" + invalid.getMessage() + "；用法：" + definition.usage());
    }
  }

  /** Human-readable help text containing only commands permitted for this session. */
  public static String helpText(WebAgentBridge bridge) {
    StringBuilder text = new StringBuilder("可用命令（无需配置模型，输入 /help 查看本列表）：\n");
    for (Definition definition : DEFINITIONS) {
      if (definition.tool() == null) {
        text.append("/help").append(" — ").append(definition.description()).append('\n');
        continue;
      }
      WebAgentTools.ToolSpec spec = WebAgentTools.find(definition.tool());
      if (spec == null || !WebAgentTools.allowed(spec, bridge)) {
        continue;
      }
      text.append(definition.usage())
          .append(" — ")
          .append(definition.description())
          .append(spec.destructive() ? "（需二次确认）" : "")
          .append('\n');
    }
    return text.toString().trim();
  }

  private static JsonObject arguments(
      String name, List<String> tokens, WebAgentBridge bridge) {
    Map<String, String> options = new LinkedHashMap<>();
    List<String> positional = new ArrayList<>();
    for (String token : tokens) {
      int eq = token.indexOf('=');
      if (eq > 0) {
        options.put(token.substring(0, eq).toLowerCase(Locale.ROOT), token.substring(eq + 1));
      } else {
        positional.add(token);
      }
    }
    JsonObject args = new JsonObject();
    switch (name) {
      case "overview", "watchlist", "staff", "reload", "backup" -> {
        requireEmpty(positional, name);
        requireEmpty(options, name);
      }
      case "reports" -> {
        requireEmpty(positional, name);
        copyOptions(args, options, "status", "category", "priority", "q", "sort", "limit", "mine");
      }
      case "report" -> {
        requireCount(positional, 1, name);
        requireEmpty(options, name);
        args.addProperty("id", positiveId(positional.get(0)));
      }
      case "players" -> {
        requireEmpty(positional, name);
        copyOptions(args, options, "q", "sort", "limit");
      }
      case "audit" -> {
        requireEmpty(positional, name);
        copyOptions(args, options, "actor", "action", "q", "limit");
      }
      case "config" -> {
        requireEmpty(positional, name);
        copyOptions(args, options, "prefix", "q", "limit");
      }
      case "claim", "release", "reopen" -> {
        requireCount(positional, 1, name);
        requireEmpty(options, name);
        args.addProperty("id", positiveId(positional.get(0)));
      }
      case "close" -> {
        requireMin(positional, 2, name);
        args.addProperty("id", positiveId(positional.get(0)));
        args.addProperty("verdict", positional.get(1));
        String note = noteFrom(positional, 2, options);
        if (note != null) args.addProperty("note", note);
      }
      case "note", "reply" -> {
        requireMin(positional, 2, name);
        args.addProperty("id", positiveId(positional.get(0)));
        args.addProperty("text", join(positional, 1));
      }
      case "assign", "transfer" -> {
        requireCount(positional, 2, name);
        requireEmpty(options, name);
        args.addProperty("id", positiveId(positional.get(0)));
        args.addProperty("staff", positional.get(1));
      }
      case "bulkclose" -> {
        requireMin(positional, 2, name);
        args.addProperty("verdict", positional.get(0));
        JsonArray ids = new JsonArray();
        for (String raw : positional.get(1).split(",")) {
          ids.add(positiveId(raw.trim()));
        }
        args.add("ids", ids);
        String note = noteFrom(positional, 2, options);
        if (note != null) args.addProperty("note", note);
      }
      case "watch", "unwatch" -> {
        requireCount(positional, 1, name);
        requireEmpty(options, name);
        args.addProperty("target", positional.get(0));
      }
      case "setconfig" -> {
        requireMin(positional, 2, name);
        args.addProperty("path", positional.get(0));
        args.addProperty("value", join(positional, 1));
      }
      case "purge" -> {
        if (positional.size() > 1) throw new IllegalArgumentException("参数过多");
        requireEmpty(options, name);
        String days = positional.isEmpty()
            ? String.valueOf(bridge.config().reports().retentionDays())
            : positional.get(0);
        positiveId(days);
        args.addProperty("days", days);
      }
      default -> throw new IllegalArgumentException("未知命令");
    }
    return args;
  }

  private static String noteFrom(List<String> positional, int from, Map<String, String> options) {
    String note = positional.size() > from ? join(positional, from) : options.get("note");
    return note == null || note.isBlank() ? null : note;
  }

  private static void copyOptions(
      JsonObject args, Map<String, String> options, String... names) {
    for (String name : names) {
      String value = options.remove(name);
      if (value != null) {
        args.addProperty(name, value);
      }
    }
    requireEmpty(options, "未知选项 " + options.keySet());
  }

  private static long positiveId(String raw) {
    try {
      long value = Long.parseLong(raw);
      if (value <= 0) throw new NumberFormatException();
      return value;
    } catch (NumberFormatException invalid) {
      throw new IllegalArgumentException("需要正整数编号，收到：" + raw);
    }
  }

  private static void requireEmpty(List<String> items, String command) {
    if (!items.isEmpty()) {
      throw new IllegalArgumentException("/" + command + " 不接受位置参数：" + items);
    }
  }

  private static void requireEmpty(Map<String, String> items, String command) {
    if (!items.isEmpty()) {
      throw new IllegalArgumentException(command);
    }
  }

  private static void requireCount(List<String> items, int count, String command) {
    if (items.size() != count) {
      throw new IllegalArgumentException("/" + command + " 需要 " + count + " 个参数");
    }
  }

  private static void requireMin(List<String> items, int count, String command) {
    if (items.size() < count) {
      throw new IllegalArgumentException("/" + command + " 至少需要 " + count + " 个参数");
    }
  }

  private static String join(List<String> items, int from) {
    return String.join(" ", items.subList(from, items.size()));
  }

  /** Splits on whitespace while keeping quoted values (single or double quotes) intact. */
  private static List<String> tokenize(String input) {
    List<String> tokens = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    char quote = 0;
    boolean started = false;
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (quote != 0) {
        if (c == quote) {
          quote = 0;
        } else {
          current.append(c);
        }
        continue;
      }
      if (c == '"' || c == '\'') {
        quote = c;
        started = true;
        continue;
      }
      if (Character.isWhitespace(c)) {
        if (started) {
          tokens.add(current.toString());
          current.setLength(0);
          started = false;
        }
        continue;
      }
      current.append(c);
      started = true;
    }
    if (quote != 0) {
      throw new IllegalArgumentException("引号未闭合");
    }
    if (started) {
      tokens.add(current.toString());
    }
    return tokens;
  }
}
