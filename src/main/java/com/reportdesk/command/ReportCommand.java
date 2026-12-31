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

package com.reportdesk.command;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.ReportSubmissionService;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.ReportService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/**
 * Player-facing /report command. It opens the GUI flow or submits directly and delegates every
 * anti-abuse decision to the pure submission service.
 */
public final class ReportCommand implements CommandExecutor, TabCompleter {

  private final ReportDeskPlugin plugin;

  private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

  private final Map<UUID, Long> lastReply = new ConcurrentHashMap<>();

  public ReportCommand(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  /** Drops per-player cooldown state when the player leaves; called from the quit listener. */
  public void forget(UUID playerId) {

    if (playerId == null) {

      return;
    }

    lastUse.remove(playerId);

    lastReply.remove(playerId);
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

    if (!(sender instanceof Player player)) {

      // Not a player (console/other), so there is no player language to serve; use the default.
      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return true;
    }

    if (!player.hasPermission("reportdesk.report")) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_NO_PERMISSION, Map.of()));

      return true;
    }

    if (args.length == 0) {

      if (!allowUse(player)) {

        return true;
      }

      // Bedrock clients (Geyser + Floodgate) get the native form when the
      // enhancement is enabled; Java players fall through to the Inventory GUI.
      if (plugin.bedrockForm().openReportForm(player, null)) {

        plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, "bedrock");

        return true;
      }

      // Java 1.21.6+ native custom dialog enhancement (default off). Falls back to the chest GUI
      // automatically on older clients or servers without Paper's Dialog API (1.21.7+).
      if (plugin.nativeForm() != null && plugin.nativeForm().openReportForm(player, null)) {

        plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, "native-form");

        return true;
      }

      if (plugin.config().gui().enabled()) {

        plugin.gui().beginReport(player);

      } else {

        // GUI disabled: mirror the named-target branch's direct-submit downgrade. A bare
        // /report must not dead-end on a "GUI disabled" notice; ask for the target in chat
        // and submit with the default category, exactly like "/report <player>" does.
        plugin
            .chatInput()
            .request(
                player,
                MessageKeys.REPORT_SEARCH_PROMPT,
                Map.of(),
                text -> {
                  if (!player.isOnline()) {

                    return;
                  }

                  var check = plugin.validator().validatePlayerName(text);

                  if (!check.valid()) {

                    player.sendMessage(
                        plugin
                            .messagesFor(player)
                            .prefixed(
                                MessageKeys.GENERAL_INVALID_INPUT,
                                Map.of("reason", reasonName(check.reason()))));

                    return;
                  }

                  submit(player, text.trim(), plugin.config().defaultCategory(), "");
                });
      }

      return true;
    }

    String first = args[0].toLowerCase(Locale.ROOT);

    switch (first) {
      case "help", "?" -> {
        plugin.logPlayerView("REPORT_HELP", player, 0L, "");
        sendHelp(player);

        return true;
      }

      case "status", "list" -> {
        plugin.logPlayerView("REPORT_LIST_VIEW", player, 0L, String.join(" ", args));

        // Bedrock clients get the native history form; Java players (or a
        // disabled bridge) fall through to the text list.
        if (plugin.bedrockForm().openHistoryForm(player)) {

          return true;
        }

        if (plugin.nativeForm() != null
            && plugin.nativeForm().openHistoryForm(player, firstIntArg(args, 2))) {

          return true;
        }

        showOwnReports(player, args);

        return true;
      }

      case "history", "历史" -> {
        plugin.logPlayerView("REPORT_HISTORY_VIEW", player, 0L, String.join(" ", args));
        showHistory(player, args);

        return true;
      }

      case "view", "info" -> {
        showOwnReport(player, args);

        return true;
      }

      case "reply" -> {
        reply(player, args);

        return true;
      }

      case "replies", "thread" -> {
        showReplies(player, args);

        return true;
      }

      case "cancel" -> {
        plugin.logPlayer("REPORT_CANCEL", player, 0L, "");
        plugin.chatInput().cancel(player, true);

        plugin.gui().forget(player.getUniqueId());

        return true;
      }

      case "native", "form", "dialog" -> {
        handleNative(player, args);

        return true;
      }

      default -> {

        // Fall through to a target name.

      }
    }

    if (!allowUse(player)) {

      return true;
    }

    String target = args[0].trim();

    var targetCheck = plugin.validator().validatePlayerName(target);

    if (!targetCheck.valid()) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(
                  MessageKeys.GENERAL_INVALID_INPUT,
                  Map.of("reason", reasonName(targetCheck.reason()))));

      return true;
    }

    if (args.length == 1) {

      if (plugin.nativeForm() != null && plugin.nativeForm().openReportForm(player, target)) {

        plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, "native-form");

        return true;
      }

      if (plugin.config().gui().enabled()) {

        plugin.gui().beginReport(player, target);

      } else {

        submit(player, target, plugin.config().defaultCategory(), "");
      }

      return true;
    }

    Optional<ReportCategory> category = plugin.config().category(args[1]);

    if (category.isPresent()) {

      submit(player, target, category.get().id(), join(args, 2));

    } else {

      submit(player, target, plugin.config().defaultCategory(), join(args, 1));
    }

    return true;
  }

  /** Explicit /report native [target|list] entry point. */
  private void handleNative(Player player, String[] args) {

    if (plugin.nativeForm() == null || !plugin.nativeForm().enabled()) {

      player.sendMessage(
          plugin.messagesFor(player).prefixed("nativeform.disabled", Map.of()));

      return;
    }

    if (!plugin.nativeForm().supportsClient(player)) {

      player.sendMessage(
          plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));

      return;
    }

    if (args.length >= 2) {

      String sub = args[1].toLowerCase(Locale.ROOT);

      if (sub.equals("list") || sub.equals("status") || sub.equals("history") || sub.equals("mine")) {

        if (!plugin.nativeForm().openHistoryForm(player, firstIntArg(args, 3))) {

          player.sendMessage(
              plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }

        return;
      }
    }

    String preset = args.length >= 2 ? args[1].trim() : null;

    if (!plugin.nativeForm().openReportForm(player, preset)) {

      player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
    }
  }

  private static int firstIntArg(String[] args, int oneBasedIndex) {

    if (args.length >= oneBasedIndex) {

      try {

        return Math.max(1, Integer.parseInt(args[oneBasedIndex - 1]));

      } catch (NumberFormatException ignored) {

        return 1;
      }
    }

    return 1;
  }

  private void submit(Player player, String target, String category, String detail) {

    boolean bypass = player.hasPermission(plugin.config().limits().bypassPermission());

    var result = plugin.reportService().submit(player, target, category, detail, bypass);

    String key = ReportService.messageKey(result.reason());

    Map<String, String> placeholders = new LinkedHashMap<>(result.placeholders());

    placeholders.put("player", target);

    placeholders.put("target", target);

    placeholders.put("category", plugin.categoryDisplay(category));

    if (!result.success()) {

      placeholders.putIfAbsent("reason", reasonNameFor(result.reason()));
    }

    player.sendMessage(plugin.messagesFor(player).prefixed(key, placeholders));
  }

  private void showOwnReport(Player player, String[] args) {

    if (!plugin.repository().isReady()) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    if (args.length < 2) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(MessageKeys.GENERAL_USAGE, Map.of("usage", "/report view <id>")));

      return;
    }

    Long id = parseLong(args[1]);

    if (id == null || id <= 0) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));

      return;
    }

    Optional<Report> report = plugin.repository().get(id);

    if (report.isEmpty() || !player.getUniqueId().equals(report.get().reporterId())) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(id))));

      return;
    }

    plugin.logPlayerView("REPORT_VIEW", player, report.get().id(), "command");

    if (plugin.config().gui().enabled()) {

      plugin.gui().openHistoryDetail(player, report.get().id());

    } else {

      plugin.view().sendOwnInfo(player, report.get());

      plugin.reportService().markReporterRead(report.get());
    }
  }

  private void reply(Player player, String[] args) {

    if (!plugin.repository().isReady()) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    if (args.length < 3) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(
                  MessageKeys.GENERAL_USAGE, Map.of("usage", "/report reply <id> <message...>")));

      return;
    }

    if (!allowReply(player)) {

      return;
    }

    Report report = ownReport(player, args[1]);

    if (report == null) {

      return;
    }

    var result = plugin.reportService().addReply(report, player, join(args, 2), false);

    player.sendMessage(plugin.messagesFor(player).prefixed(result.messageKey(), result.placeholders()));
  }

  private void showReplies(Player player, String[] args) {

    if (!plugin.repository().isReady()) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    if (args.length < 2) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(MessageKeys.GENERAL_USAGE, Map.of("usage", "/report replies <id> [page]")));

      return;
    }

    Report report = ownReport(player, args[1]);

    if (report == null) {

      return;
    }

    int page = 1;

    if (args.length >= 3) {

      try {

        page = Math.max(1, Integer.parseInt(args[2]));

      } catch (NumberFormatException ignored) {

        page = 1;
      }
    }

    plugin.logPlayerView("REPORT_REPLIES_VIEW", player, report.id(), "");

    Page<ReportReply> result =
        Page.of(report.replies(), page, plugin.config().reports().textPageSize());

    plugin.view().sendReplies(player, report, result, false);

    plugin.reportService().markReporterRead(report);
  }

  private Report ownReport(Player player, String rawId) {

    Long id = parseLong(rawId);

    if (id == null || id <= 0) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));

      return null;
    }

    Optional<Report> report = plugin.repository().get(id);

    if (report.isEmpty() || !player.getUniqueId().equals(report.get().reporterId())) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(id))));

      return null;
    }

    return report.get();
  }

  private void showOwnReports(Player player, String[] args) {

    if (!plugin.repository().isReady()) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    int page = 1;

    if (args.length >= 2) {

      try {

        page = Math.max(1, Integer.parseInt(args[1]));

      } catch (NumberFormatException ignored) {

        page = 1;
      }
    }

    List<Report> reports = plugin.repository().byReporter(player.getUniqueId());

    Page<Report> result = Page.of(reports, page, plugin.config().reports().textPageSize());

    plugin.view().sendOwnReports(player, result);
  }

  /**
   * Player report history. {@code /report history [status] [page]} shows the filtered, paged
   * history (GUI when enabled, text otherwise); {@code /report history view <id>} opens one
   * report's detail. All of it is scoped to the caller's own reports.
   */
  private void showHistory(Player player, String[] args) {

    if (!plugin.repository().isReady()) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    // /report history view|info <id>
    if (args.length >= 3 && ("view".equalsIgnoreCase(args[1]) || "info".equalsIgnoreCase(args[1]))) {

      Report report = ownReport(player, args[2]);

      if (report == null) {

        return;
      }

      plugin.logPlayerView("REPORT_VIEW", player, report.id(), "history");

      if (plugin.config().gui().enabled()) {

        plugin.gui().openHistoryDetail(player, report.id());

      } else {

        plugin.view().sendOwnInfo(player, report);

        plugin.reportService().markReporterRead(report);
      }

      return;
    }

    // /report history [status] [page]
    ReportFilter filter = ReportFilter.all().withReporter(player.getUniqueId());

    int page = 1;

    if (args.length >= 2) {

      String token = args[1].toLowerCase(Locale.ROOT);

      if ("all".equals(token)) {

        // No status restriction.

      } else if (isHistoryStatus(token)) {

        filter = filter.withStatus(ReportStatus.parse(token, null));

        if (args.length >= 3) {

          page = parsePositivePage(args[2]);
        }

      } else if (token.matches("\\d+")) {

        page = parsePositivePage(args[1]);

      } else if ("view".equals(token) || "info".equals(token)) {

        player.sendMessage(
            plugin
                .messagesFor(player)
                .prefixed(
                    MessageKeys.GENERAL_USAGE,
                    Map.of("usage", "/report history view <id>")));

        return;

      } else {

        player.sendMessage(
            plugin
                .messagesFor(player)
                .prefixed(
                    MessageKeys.REPORT_HISTORY_UNKNOWN_FILTER, Map.of("filter", args[1])));

        player.sendMessage(
            plugin
                .messagesFor(player)
                .prefixed(
                    MessageKeys.GENERAL_USAGE,
                    Map.of("usage", "/report history [all|open|claimed|resolved|rejected|duplicate|auto-closed] [page]")));

        return;
      }
    }

    // Bedrock clients get the native simple form; Java players keep the
    // GUI or text history list.
    if (plugin.bedrockForm().openHistoryForm(player, filter)) {

      return;
    }

    if (plugin.config().gui().enabled()) {

      plugin.gui().openHistory(player, filter, page);

    } else {

      plugin.view().sendHistory(player, player.getUniqueId(), filter, page);
    }
  }

  private static boolean isHistoryStatus(String token) {

    return switch (token) {
      case "open", "claimed", "resolved", "rejected", "duplicate", "auto-closed" -> true;

      default -> false;
    };
  }

  private static int parsePositivePage(String value) {

    try {

      return Math.max(1, Integer.parseInt(value));

    } catch (RuntimeException exception) {

      return 1;
    }
  }

  private void sendHelp(Player player) {

    player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.REPORT_HELP_HEADER, Map.of()));

    for (String key :
        List.of(
            MessageKeys.REPORT_HELP_LINE_REPORT,
            MessageKeys.REPORT_HELP_LINE_TARGET,
            MessageKeys.REPORT_HELP_LINE_DIRECT,
            MessageKeys.REPORT_HELP_LINE_STATUS,
            MessageKeys.REPORT_HELP_LINE_VIEW,
            MessageKeys.REPORT_HELP_LINE_REPLY,
            MessageKeys.REPORT_HELP_LINE_REPLIES,
            MessageKeys.REPORT_HELP_LINE_HISTORY,
            MessageKeys.REPORT_HELP_LINE_CANCEL,
            MessageKeys.NATIVE_FORM_HELP_PLAYER)) {

      player.sendMessage(plugin.messagesFor(player).component(key, Map.of()));
    }
  }

  private boolean allowUse(Player player) {

    long cooldown = plugin.config().limits().commandCooldownMillis();

    if (cooldown <= 0 || player.hasPermission(plugin.config().limits().bypassPermission())) {

      lastUse.put(player.getUniqueId(), System.currentTimeMillis());

      return true;
    }

    long now = System.currentTimeMillis();

    Long last = lastUse.get(player.getUniqueId());

    if (last != null && now - last < cooldown) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of()));

      return false;
    }

    lastUse.put(player.getUniqueId(), now);

    return true;
  }

  /**
   * Reuses the configured command cooldown so players cannot flood a report
   *
   * <p>thread with replies. The counter is separate from /report submission so a
   *
   * <p>reply does not block the next report and vice versa.
   */
  private boolean allowReply(Player player) {

    long cooldown = plugin.config().limits().commandCooldownMillis();

    if (cooldown <= 0 || player.hasPermission(plugin.config().limits().bypassPermission())) {

      lastReply.put(player.getUniqueId(), System.currentTimeMillis());

      return true;
    }

    long now = System.currentTimeMillis();

    Long last = lastReply.get(player.getUniqueId());

    if (last != null && now - last < cooldown) {

      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of()));

      return false;
    }

    lastReply.put(player.getUniqueId(), now);

    return true;
  }

  private static String join(String[] args, int start) {

    if (start >= args.length) {

      return "";
    }

    return String.join(" ", Arrays.copyOfRange(args, start, args.length)).trim();
  }

  private static Long parseLong(String value) {

    try {

      return Long.parseLong(value.trim());

    } catch (RuntimeException exception) {

      return null;
    }
  }

  private static String reasonNameFor(ReportSubmissionService.SubmitReason reason) {

    if (reason == null) {

      return "invalid";
    }

    return switch (reason) {
      case DETAIL_ILLEGAL -> "illegal_characters";

      case DETAIL_EMPTY -> "empty";

      case DETAIL_TOO_SHORT -> "too_short";

      case DETAIL_TOO_LONG -> "too_long";

      default -> reason.name().toLowerCase(Locale.ROOT);
    };
  }

  private static String reasonName(com.reportdesk.core.InputValidator.Reason reason) {

    return reason == null ? "invalid" : reason.name().toLowerCase(Locale.ROOT);
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {

    if (!(sender instanceof Player player) || !player.hasPermission("reportdesk.report")) {

      return List.of();
    }

    if (args.length == 1) {

      List<String> suggestions =
          new ArrayList<>(
              List.of("help", "status", "history", "cancel", "view", "reply", "replies", "native"));

      for (Player online : Bukkit.getOnlinePlayers()) {

        if (!online.getUniqueId().equals(player.getUniqueId())) {

          suggestions.add(online.getName());
        }
      }

      return filter(suggestions, args[0]);
    }

    if (args.length == 2) {

      String first = args[0].toLowerCase(Locale.ROOT);

      if (first.equals("help") || first.equals("status") || first.equals("cancel")) {

        return List.of();
      }

      if (first.equals("native") || first.equals("form") || first.equals("dialog")) {

        List<String> suggestions = new ArrayList<>(List.of("list"));

        for (Player online : Bukkit.getOnlinePlayers()) {

          if (!online.getUniqueId().equals(player.getUniqueId())) {

            suggestions.add(online.getName());
          }
        }

        return filter(suggestions, args[1]);
      }

      if (first.equals("view")
          || first.equals("info")
          || first.equals("reply")
          || first.equals("replies")
          || first.equals("thread")) {

        return filter(ownReportIds(player), args[1]);
      }

      if (first.equals("history")) {

        return filter(
            List.of(
                "all",
                "open",
                "claimed",
                "resolved",
                "rejected",
                "duplicate",
                "auto-closed",
                "view"),
            args[1]);
      }

      return filter(plugin.config().categoryRegistry().commandSuggestions(), args[1]);
    }

    if (args.length == 3
        && "history".equals(args[0].toLowerCase(Locale.ROOT))
        && "view".equals(args[1].toLowerCase(Locale.ROOT))) {

      return filter(ownReportIds(player), args[2]);
    }

    return List.of();
  }

  private List<String> ownReportIds(Player player) {

    List<String> ids = new ArrayList<>();

    for (Report report : plugin.repository().byReporter(player.getUniqueId())) {

      ids.add(String.valueOf(report.id()));

      if (ids.size() >= 50) {

        break;
      }
    }

    return ids;
  }

  private static List<String> filter(List<String> values, String prefix) {

    String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);

    List<String> result = new ArrayList<>();

    for (String value : values) {

      if (value != null && value.toLowerCase(Locale.ROOT).startsWith(lower)) {

        result.add(value);
      }
    }

    return result;
  }
}
