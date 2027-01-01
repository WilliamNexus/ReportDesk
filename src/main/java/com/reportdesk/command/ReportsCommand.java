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
import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;

import com.reportdesk.core.ReportReply;
import com.reportdesk.core.SlaStats;
import com.reportdesk.core.SlaStats.SlaReport;
import com.reportdesk.core.SmartReviewStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.core.WatchEntry;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/**
 * Admin /reports command. Every branch checks a permission, parses/validates input, and delegates
 * persistence to asynchronous services.
 */
public final class ReportsCommand implements CommandExecutor, TabCompleter {

  private static final List<String> SUBCOMMANDS =
      List.of(
          "help",
          "menu",
          "list",
          "search",
          "view",
          "claim",
          "release",
          "assign",
          "transfer",
          "close",
          "reopen",
          "tp",
          "evidence",
          "note",
          "reply",
          "replies",
          "delete",
          "purge",
          "overdue",
          "sla",
          "metrics",
          "smart",
          "bulk",
          "stats",
          "export",
          "audit",
          "log",
          "activity",
          "reload",
          "update",
          "network",
          "native",
          "config",
          "watch",
          "unwatch",
          "watching");

  private final ReportDeskPlugin plugin;

  private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

  public ReportsCommand(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  /** Drops the per-sender cooldown state when the player leaves; called from the quit listener. */
  public void forget(UUID playerId) {

    if (playerId == null) {

      return;
    }

    lastUse.remove(playerId);
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

    if (!sender.hasPermission("reportdesk.admin")) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_NO_PERMISSION, Map.of()));

      return true;
    }

    if (args.length == 0) {

      if (sender instanceof Player player
          && plugin.config().gui().enabled()
          && plugin.config().gui().admin().enabled()) {

        plugin.gui().adminGui().openHub(player);

      } else {

        sendHelp(sender);
      }

      return true;
    }

    if (args[0].equalsIgnoreCase("help")) {

      sendHelp(sender);

      return true;
    }

    String sub = args[0].toLowerCase(Locale.ROOT);

    switch (sub) {
      case "menu", "gui", "admin" -> menu(sender);

      case "list" -> list(sender, args);

      case "search" -> search(sender, args);

      case "view", "info" -> view(sender, args);

      case "claim" -> claim(sender, args);

      case "release" -> release(sender, args);

      case "assign" -> assign(sender, args);

      case "transfer" -> transfer(sender, args);

      case "close" -> close(sender, args);

      case "reopen" -> reopen(sender, args);

      case "tp" -> teleport(sender, args);

      case "evidence" -> evidence(sender, args);

      case "note" -> note(sender, args);

      case "reply" -> reply(sender, args);

      case "replies", "thread" -> replies(sender, args);

      case "delete" -> delete(sender, args);

      case "purge" -> purge(sender, args);

      case "overdue" -> overdue(sender, args);

      case "sla" -> sla(sender, args);

      case "metrics" -> metrics(sender);

      case "smart" -> smart(sender, args);

      case "bulk" -> bulk(sender, args);

      case "watch" -> watch(sender, args);

      case "unwatch" -> unwatch(sender, args);

      case "watching" -> watching(sender, args);

      case "stats" -> sendStats(sender, args);

      case "export" -> export(sender);

      case "audit", "log", "activity" -> audit(sender, args);

      case "reload" -> reload(sender);

      case "update" -> checkUpdate(sender);

      case "network", "net" -> network(sender, args);

      case "native", "dialog" -> nativeForms(sender, args);

      case "config" -> config(sender, args);

      default ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.GENERAL_UNKNOWN_COMMAND, Map.of("command", label)));
    }

    return true;
  }

  private void menu(CommandSender sender) {

    if (!(sender instanceof Player player)) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    if (!plugin.config().gui().enabled()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.REPORT_GUI_DISABLED, Map.of()));

      return;
    }

    if (!plugin.config().gui().admin().enabled()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_GUI_DISABLED, Map.of()));

      return;
    }

    // Bedrock admin clients get the native queue form; Java admins keep the Inventory hub.
    if (plugin.bedrockForm().openAdminQueueForm(player, ReportFilter.unclosed())) {

      return;
    }

    // Java 1.21.6+ native dialog queue when enabled and supported (default off).
    if (plugin.nativeForm() != null
        && plugin.nativeForm().openAdminQueueForm(player, ReportFilter.unclosed(), 1)) {

      return;
    }

    plugin.gui().adminGui().openHub(player);
  }

  private void list(CommandSender sender, String[] args) {

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    ReportFilter filter = ReportFilter.all();

    int page = 1;

    for (int index = 1; index < args.length; index++) {

      String value = args[index];

      String lower = value.toLowerCase(Locale.ROOT);

      Integer number = parseInteger(value);

      if (number != null) {

        page = Math.max(1, number);

        continue;
      }

      if ("all".equals(lower)) {

        filter = filter.withStatus(null);

        continue;
      }

      if ("mine".equals(lower)) {

        Player player = actor(sender);

        if (player == null) {

          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

          return;
        }

        filter = filter.withClaimedBy(player.getUniqueId());

        continue;
      }

      if ("oldest".equals(lower) || "newest".equals(lower)) {

        filter =
            filter.withSort(
                "oldest".equals(lower)
                    ? ReportFilter.SortOrder.OLDEST
                    : ReportFilter.SortOrder.NEWEST);

        continue;
      }

      if ("priority".equals(lower)) {

        filter = filter.withSort(ReportFilter.SortOrder.PRIORITY);

        continue;
      }

      if ("smart".equals(lower)) {

        filter = filter.withSort(ReportFilter.SortOrder.SMART);

        continue;
      }

      if ("overdue".equals(lower)) {

        filter = filter.withOverdueOnly(true);

        continue;
      }

      if (lower.startsWith("priority:") || lower.startsWith("prio:")) {

        String rawPriority = value.substring(value.indexOf(':') + 1);

        com.reportdesk.core.ReportPriority parsed =
            com.reportdesk.core.ReportPriority.parse(rawPriority, null);

        if (parsed == null) {

          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.ADMIN_LIST_UNKNOWN_FILTER, Map.of("value", value)));

          return;
        }

        filter = filter.withPriority(parsed);

        continue;
      }

      if (lower.startsWith("cat:") || lower.startsWith("category:")) {

        String rawCategory = value.substring(value.indexOf(':') + 1);

        var category = plugin.config().category(rawCategory);

        if (category.isEmpty()) {

          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.ADMIN_LIST_UNKNOWN_FILTER, Map.of("value", value)));

          return;
        }

        filter = filter.withCategory(category.get().id());

        continue;
      }

      ReportStatus status = ReportStatus.parse(value, null);

      if (status != null) {

        filter = filter.withStatus(status);

        continue;
      }

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(MessageKeys.ADMIN_LIST_UNKNOWN_FILTER, Map.of("value", value)));

      return;
    }

    Page<Report> result =
        plugin.repository().page(filter, page, plugin.config().reports().textPageSize());

    plugin.view().sendList(sender, result, filter);
  }

  private void search(CommandSender sender, String[] args) {

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    if (args.length < 2) {

      usage(sender, "/reports search <keyword...>");

      return;
    }

    String query = join(args, 1);

    var validation = plugin.validator().validateQuery(query);

    if (!validation.valid()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.GENERAL_INVALID_INPUT,
                  Map.of("reason", validation.reason().name().toLowerCase(Locale.ROOT))));

      return;
    }

    ReportFilter filter = ReportFilter.all().withQuery(query);

    Page<Report> result =
        plugin.repository().page(filter, 1, plugin.config().reports().textPageSize());

    plugin.view().sendList(sender, result, filter);
  }

  private void view(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null) {

      return;
    }

    if (sender instanceof Player player) {

      // Bedrock admin clients get the native detail + action form; Java players
      // keep the Inventory detail GUI (or a text dump when the GUI is off).
      if (plugin.bedrockForm().openAdminDetailForm(player, report.id())) {

        return;
      }

      if (plugin.nativeForm() != null
          && plugin.nativeForm().openAdminDetailForm(player, report.id())) {

        return;
      }

      if (plugin.config().gui().enabled()) {

        plugin.gui().openDetail(player, report);

      } else {

        plugin.view().sendInfo(sender, report);
      }

    } else {

      plugin.view().sendInfo(sender, report);
    }
  }

  private void claim(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().claim(report, staff));
  }

  private void release(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().release(report, staff));
  }

  /**
   * /reports assign <id> <admin>
   */
  private void assign(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports assign <id> <admin>");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin.assign")) {

      return;
    }

    Player target = Bukkit.getPlayerExact(args[2]);

    if (target == null) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.ADMIN_ASSIGN_TARGET_OFFLINE,
                  Map.of("id", String.valueOf(report.id()), "admin", args[2])));

      return;
    }

    if (!target.hasPermission("reportdesk.admin")) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.ADMIN_ASSIGN_TARGET_NOT_ADMIN,
                  Map.of("id", String.valueOf(report.id()), "admin", args[2])));

      return;
    }

    sendResult(sender, plugin.reportService().assign(report, actor(sender), target));
  }

  /**
   * /reports transfer <id> <admin>
   */
  private void transfer(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports transfer <id> <admin>");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin.assign")) {

      return;
    }

    Player target = Bukkit.getPlayerExact(args[2]);

    if (target == null) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.ADMIN_ASSIGN_TARGET_OFFLINE,
                  Map.of("id", String.valueOf(report.id()), "admin", args[2])));

      return;
    }

    if (!target.hasPermission("reportdesk.admin")) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.ADMIN_ASSIGN_TARGET_NOT_ADMIN,
                  Map.of("id", String.valueOf(report.id()), "admin", args[2])));

      return;
    }

    // A player who does not hold the claim needs the close node to override;
    // the console always overrides.

    boolean override = sender.hasPermission("reportdesk.admin.close");

    sendResult(sender, plugin.reportService().transfer(report, actor(sender), target, override));
  }

  private void close(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports close <id> <verdict> [note...]");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin.close")) {

      return;
    }

    Verdict verdict = Verdict.parse(args[2]);

    if (verdict == null || verdict == Verdict.AUTO_CLOSED) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_INVALID_VERDICT, Map.of()));

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().close(report, verdict, staff, join(args, 3)));
  }

  private void reopen(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin.close")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().reopen(report, staff));
  }

  private void teleport(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin")) {

      return;
    }

    Player player = actor(sender);

    if (player == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    Player target = Bukkit.getPlayerExact(report.targetName());

    if (target == null) {

      if (plugin.network() != null && plugin.network().canCrossServerTeleport()) {

        var remote = plugin.network().findRemoteOnline(report.targetName());

        if (remote != null) {

          plugin.network().initiateCrossServerTeleport(player, report, remote);

          return;
        }
      }

      player.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_TARGET_NOT_ONLINE, Map.of()));

      return;
    }

    if (plugin.taskScheduler().isFolia()) {

      // Reading the target's location/online state and teleporting the admin are both
      // region-bound on Folia: capture what we need on the target's region, then run the
      // teleport on the admin's region. Folia's teleport machinery handles the cross-region
      // placement itself.
      plugin
          .taskScheduler()
          .forEntity(
              target,
              () -> {
                final org.bukkit.Location location = target.getLocation();
                final String targetName = target.getName();
                final boolean targetOnline = target.isOnline();

                plugin
                    .taskScheduler()
                    .forEntity(
                        player,
                        () -> finishTeleport(player, location, report, targetName, targetOnline));
              });

      return;
    }

    finishTeleport(
        player,
        target.getLocation(),
        report,
        target.getName(),
        target.isOnline());
  }

  private void finishTeleport(
      Player player,
      org.bukkit.Location location,
      Report report,
      String targetName,
      boolean targetOnline) {

    if (!player.isOnline() || !targetOnline) {

      return;
    }

    player.teleport(location);

    player.sendMessage(
        plugin
            .messages()
            .prefixed(MessageKeys.ADMIN_TELEPORTED, Map.of("target", targetName)));

    plugin.audit("TELEPORT", player, report, targetName);
  }

  private void evidence(CommandSender sender, String[] args) {

    if (args.length >= 2 && "export-movement".equalsIgnoreCase(args[1])) {

      movementExport(sender, args);

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.evidence")) {

      return;
    }

    if (!plugin.config().evidence().enabled()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of()));

      return;
    }

    if (!report.evidence().present()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", String.valueOf(report.id()))));

      return;
    }

    plugin.audit("VIEW_EVIDENCE", actor(sender), report, "");

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GUI_EVIDENCE_LOADING, Map.of()));

    plugin
        .evidence()
        .load(report.id())
        .whenComplete(
            (loaded, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning(
                                "Failed to load evidence #"
                                    + report.id()
                                    + ": "
                                    + throwable.getMessage());

                        sender.sendMessage(
                            plugin
                                .messages()
                                .prefixed(
                                    MessageKeys.ADMIN_EVIDENCE_EMPTY,
                                    Map.of("id", String.valueOf(report.id()))));

                        return;
                      }

                      if (loaded.isEmpty()) {

                        sender.sendMessage(
                            plugin
                                .messages()
                                .prefixed(
                                    MessageKeys.ADMIN_EVIDENCE_EMPTY,
                                    Map.of("id", String.valueOf(report.id()))));

                        return;
                      }

                      plugin.view().sendEvidence(sender, report, loaded.get());
                    }));
  }

  /**
   * {@code /reports evidence export-movement <player>} — exports the live bounded trajectory to
   * JSON on the storage executor (roadmap R4). Reuses the evidence permission, bounded samples and
   * retention policy; no IO on the main thread.
   */
  private void movementExport(CommandSender sender, String[] args) {

    if (!allowAction(sender) || !require(sender, "reportdesk.evidence")) {

      return;
    }

    if (!plugin.config().evidence().enabled()
        || !plugin.config().evidence().movement().enabled()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of()));

      return;
    }

    if (args.length < 3) {

      usage(sender, "/reports evidence export-movement <player>");

      return;
    }

    String target = args[2];

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_MOVEMENT_EXPORT_STARTED, Map.of()));

    plugin
        .evidence()
        .exportMovementJson(target)
        .whenComplete(
            (path, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning("Movement export failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin
                                .messagesFor(sender)
                                .prefixed(MessageKeys.ADMIN_MOVEMENT_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      if (path == null) {

                        sender.sendMessage(
                            plugin
                                .messagesFor(sender)
                                .prefixed(MessageKeys.ADMIN_MOVEMENT_EXPORT_EMPTY, Map.of()));

                        return;
                      }

                      String display;

                      try {

                        display = plugin.getDataFolder().toPath().relativize(path).toString();

                      } catch (IllegalArgumentException exception) {

                        display = path.getFileName().toString();
                      }

                      sender.sendMessage(
                          plugin
                              .messagesFor(sender)
                              .prefixed(
                                  MessageKeys.ADMIN_MOVEMENT_EXPORT_DONE, Map.of("file", display)));

                      if (sender instanceof Player staff) {

                        plugin.audit("MOVEMENT_EXPORT", staff, 0L, target + " -> " + display);

                      } else {

                        plugin.auditActor(
                            "MOVEMENT_EXPORT", sender.getName(), 0L, target + " -> " + display);
                      }
                    }));
  }

  private void note(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports note <id> <text...>");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().addNote(report, staff, join(args, 2)));
  }

  private void reply(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports reply <id> <message...>");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().addReply(report, staff, join(args, 2), true));
  }

  private void replies(CommandSender sender, String[] args) {

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    if (args.length < 2) {

      usage(sender, "/reports replies <id> [page]");

      return;
    }

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender)) {

      return;
    }

    int page = 1;

    if (args.length >= 3) {

      Integer parsed = parseInteger(args[2]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

        return;
      }

      page = parsed;
    }

    Page<ReportReply> result =
        Page.of(report.replies(), page, plugin.config().reports().textPageSize());

    plugin.view().sendReplies(sender, report, result, true);
  }

  private void overdue(CommandSender sender, String[] args) {

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    int page = 1;

    if (args.length >= 2) {

      Integer parsed = parseInteger(args[1]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

        return;
      }

      page = parsed;
    }

    ReportFilter filter =
        ReportFilter.all().withOverdueOnly(true).withSort(ReportFilter.SortOrder.PRIORITY);

    Page<Report> result =
        plugin.repository().page(filter, page, plugin.config().reports().textPageSize());

    plugin.view().sendList(sender, result, filter);
  }

  /**
   * {@code /reports metrics} — read-only operational health snapshot (roadmap R1): 24-hour
   * submit/close counts, open/overdue counts, storage and backup footprint, audit log volume and
   * watched-target count. The aggregation and file sizing run asynchronously and are TTL-cached
   * via {@code metrics.health-cache-ttl-seconds}; the permission gate is the command-level
   * {@code reportdesk.admin} check.
   */
  private void metrics(CommandSender sender) {

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    plugin.healthMetrics().send(sender);
  }

  /**
   * {@code /reports sla [days]} — aggregates overdue (past SLA) reports by priority, category and
   * the admin they are claimed by. The optional {@code days} argument bounds the window to reports
   * created within the last N days (omitted = all open reports). Pure in-memory aggregation over a
   * single snapshot; no storage IO on the main thread.
   */
  private void sla(CommandSender sender, String[] args) {

    if (!allowAction(sender)) {

      return;
    }

    if (!plugin.repository().isReady()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));

      return;
    }

    int days = 0;

    if (args.length >= 2) {

      Integer parsed = parseInteger(args[1]);

      if (parsed == null || parsed < 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_days")));

        return;
      }

      days = parsed;
    }

    long now = System.currentTimeMillis();

    List<Report> snapshot = plugin.repository().snapshot();

    List<Report> window = new ArrayList<>();

    if (days > 0) {

      long windowStart = now - days * 86_400_000L;

      for (Report report : snapshot) {

        if (report.createdAt() >= windowStart) {

          window.add(report);
        }
      }
    } else {

      window = snapshot;
    }

    SlaReport report = SlaStats.compute(window, now);

    Messages messages = plugin.messagesFor(sender);

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_SLA_REPORT_HEADER,
            Map.of("days", String.valueOf(days), "total", String.valueOf(report.totalOverdue()))));

    if (report.isEmpty()) {

      sender.sendMessage(messages.prefixed(MessageKeys.ADMIN_SLA_REPORT_EMPTY, Map.of()));

      return;
    }

    Map<String, String> avg =
        Map.of("avg", TimeText.duration(report.averageOverdueMillis(), messages));

    sendSlaBlock(sender, messages, "priority", report.byPriority(), avg);

    sendSlaBlock(sender, messages, "category", report.byCategory(), avg);

    sendSlaBlock(sender, messages, "staff", report.byAdmin(), avg);
  }

  /** Renders one SLA dimension (label resolved per language); skips dimensions with no overdue. */
  private void sendSlaBlock(
      CommandSender sender, Messages messages, String dimension,
      List<SlaStats.DimensionStats> stats, Map<String, String> basePlaceholders) {

    for (SlaStats.DimensionStats stat : stats) {

      if (!stat.hasOverdue()) {

        continue;
      }

      Map<String, String> placeholders = new LinkedHashMap<>(basePlaceholders);

      placeholders.put("dimension", dimensionLabel(messages, dimension));

      placeholders.put("value", dimensionValueLabel(messages, dimension, stat.label()));

      placeholders.put("count", String.valueOf(stat.overdueCount()));

      placeholders.put("avg", TimeText.duration(stat.averageOverdueMillis(), messages));

      sender.sendMessage(
          messages.prefixed(MessageKeys.ADMIN_SLA_REPORT_LINE, placeholders));
    }
  }

  private String dimensionLabel(Messages messages, String dimension) {

    return switch (dimension) {
      case "priority" -> messages.plain(MessageKeys.GENERAL_PRIORITY);

      case "category" -> messages.plain(MessageKeys.GENERAL_CATEGORY);

      case "staff" -> messages.plain(MessageKeys.GENERAL_STAFF);

      default -> dimension;
    };
  }

  /**
   * Localised display of a single dimension's value (the priority level, category, or admin name).
   * Priorities and categories map to their localised names; admin names are shown verbatim.
   */
  private String dimensionValueLabel(Messages messages, String dimension, String value) {

    return switch (dimension) {
      case "priority" -> {
        com.reportdesk.core.ReportPriority p =
            com.reportdesk.core.ReportPriority.parse(value, com.reportdesk.core.ReportPriority.NORMAL);

        yield messages.plain(NotificationServicePriorityKey(p));
      }

      case "category" -> plugin.categoryDisplay(value);

      default -> value;
    };
  }

  private static String NotificationServicePriorityKey(com.reportdesk.core.ReportPriority priority) {

    return switch (priority) {
      case LOW -> MessageKeys.PRIORITY_LOW;

      case HIGH -> MessageKeys.PRIORITY_HIGH;

      case URGENT -> MessageKeys.PRIORITY_URGENT;

      default -> MessageKeys.PRIORITY_NORMAL;
    };
  }

  /**
   * /reports smart review [days] - smart-priority retrospective (ROADMAP P1#6).
   *
   * <p>Purely read-only, in-memory aggregation over the repository snapshot; the smart layer
   * being off short-circuits with a hint and no computation.
   */
  private void smart(CommandSender sender, String[] args) {

    if (args.length < 2) {

      usage(sender, "/reports smart review [days]");

      return;
    }

    String action = args[1].toLowerCase(Locale.ROOT);

    switch (action) {
      case "review":

        smartReview(sender, args);

        break;

      default:

        usage(sender, "/reports smart review [days]");
    }
  }

  private void smartReview(CommandSender sender, String[] args) {

    Messages messages = plugin.messagesFor(sender);

    if (!plugin.config().smartPriority().enabled()) {

      // Single switch check: the smart layer is off, so there is nothing to review and no
      // computation is done.

      sender.sendMessage(messages.prefixed(MessageKeys.ADMIN_SMART_DISABLED, Map.of()));

      return;
    }

    long days = 0L;

    if (args.length >= 3) {

      Long parsed = parseLong(args[2]);

      if (parsed == null || parsed < 0 || parsed > 36_500L) {

        sender.sendMessage(
            messages.prefixed(
                MessageKeys.ADMIN_SMART_REVIEW_INVALID_DAYS,
                Map.of("days", args[2])));

        return;
      }

      days = parsed;
    }

    long now = System.currentTimeMillis();

    long windowStart = days == 0L ? 0L : now - days * 86_400_000L;

    SmartReviewStats.Review review =
        SmartReviewStats.compute(
            plugin.repository().snapshot(),
            plugin.config().smartPriority().garbageScore(),
            windowStart);

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_SMART_REVIEW_HEADER,
            Map.of(
                "days", String.valueOf(days),
                "count", String.valueOf(review.scored()))));

    if (review.isEmpty()) {

      sender.sendMessage(messages.prefixed(MessageKeys.ADMIN_SMART_REVIEW_EMPTY, Map.of()));

      return;
    }

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_SMART_REVIEW_SCORES,
            Map.of(
                "scored", String.valueOf(review.scored()),
                "flagged", String.valueOf(review.flagged()),
                "garbage", String.valueOf(review.garbage()),
                "flagged-garbage", String.valueOf(review.flaggedGarbage()))));

    sender.sendMessage(
        messages.prefixed(MessageKeys.ADMIN_SMART_REVIEW_PRECISION, Map.of("value", percent(review.precision()))));

    sender.sendMessage(
        messages.prefixed(MessageKeys.ADMIN_SMART_REVIEW_RECALL, Map.of("value", percent(review.recall()))));

    sender.sendMessage(
        messages.prefixed(MessageKeys.ADMIN_SMART_REVIEW_FLAG_RATE, Map.of("value", percent(review.flagRate()))));

    int[] buckets = review.scoreBuckets();

    for (int index = 0; index < buckets.length; index++) {

      int count = buckets[index];

      String range = index * 10 + "-" + (index * 10 + 9);

      if (index == buckets.length - 1) {

        range = "90-100";
      }

      String bar = "█".repeat(Math.min(count, 20));

      sender.sendMessage(
          messages.prefixed(
              MessageKeys.ADMIN_SMART_REVIEW_BUCKET,
              Map.of(
                  "range", range,
                  "count", String.valueOf(count),
                  "bar", bar)));
    }
  }

  private static String percent(double ratio) {

    return String.format(Locale.ROOT, "%.0f%%", ratio * 100.0);
  }

  /**
   * /reports bulk close <verdict> <id...> | /reports bulk export [status|overdue]
   */
  private void bulk(CommandSender sender, String[] args) {

    if (args.length < 2) {

      usage(sender, "/reports bulk <close|export> ...");

      return;
    }

    String action = args[1].toLowerCase(Locale.ROOT);

    switch (action) {
      case "close":

        bulkCloseCmd(sender, args);

        break;

      case "export":

        bulkExport(sender, args);

        break;

      default:

        usage(sender, "/reports bulk <close|export> ...");
    }
  }

  /** /reports bulk close <verdict> <id...> */
  private void bulkCloseCmd(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.admin.delete")) {

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    if (args.length < 3) {

      usage(sender, "/reports bulk close <verdict> <id...>");

      return;
    }

    Verdict verdict = Verdict.parse(args[2]);

    if (verdict == null || verdict == Verdict.AUTO_CLOSED) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_INVALID_VERDICT, Map.of()));

      return;
    }

    List<Long> ids = new java.util.ArrayList<>();

    for (int i = 3; i < args.length; i++) {

      Long id = parseLong(args[i]);

      if (id == null || id <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of("id", args[i])));

        return;
      }

      ids.add(id);
    }

    if (ids.isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_BULK_EMPTY, Map.of()));

      return;
    }

    ReportService.OpResult result =
        plugin.reportService().bulkClose(ids, verdict, actor(sender), "");

    sendResult(sender, result);

    if (result.success() && result.placeholders().containsKey("capped")) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_BULK_CAPPED, result.placeholders()));
    }
  }

  /** /reports bulk export [status|overdue] */
  private void bulkExport(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.admin")) {

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    ReportFilter filter = ReportFilter.all();

    if (args.length >= 3) {

      String token = args[2].toLowerCase(Locale.ROOT);

      if ("overdue".equals(token)) {

        filter = filter.withOverdueOnly(true);

      } else {

        ReportStatus status = ReportStatus.parse(token, null);

        if (status == null) {

          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(
                      MessageKeys.ADMIN_LIST_UNKNOWN_FILTER,
                      Map.of("value", args[2])));

          return;
        }

        filter = ReportFilter.ofStatus(status);
      }
    }

    List<Report> reports = plugin.repository().filter(filter);

    int cap = plugin.config().reports().bulkMax();

    if (reports.size() > cap) {

      reports = List.copyOf(reports.subList(0, cap));
    }

    final int exportedCount = reports.size();

    final List<Report> toExport = reports;

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_STARTED, Map.of()));

    plugin
        .storage()
        .exportCsv(toExport)
        .whenComplete(
            (path, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin.getLogger().warning("Bulk export failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      String display;

                      try {

                        display =
                            plugin.getDataFolder().toPath().relativize(path).toString();

                      } catch (IllegalArgumentException exception) {

                        display = path.getFileName().toString();
                      }

                      sender.sendMessage(
                          plugin
                              .messages()
                              .prefixed(
                                  MessageKeys.ADMIN_BULK_EXPORT_DONE,
                                  Map.of("file", display, "count", String.valueOf(exportedCount))));

                      plugin.audit("BULK_EXPORT", actor(sender), 0L, display);
                    }));
  }

  /** /reports stats [days] - statistics panel with an optional trend window (1-90 days). */
  private void sendStats(CommandSender sender, String[] args) {

    Integer days = null;

    if (args.length >= 2) {

      Integer parsed = parseInteger(args[1]);

      if (parsed == null || parsed < 1 || parsed > 90) {

        usage(sender, "/reports stats [days 1-90]");

        return;
      }

      days = parsed;
    }

    plugin.view().sendStats(sender, days);
  }

  private void watch(CommandSender sender, String[] args) {

    if (args.length < 2) {

      usage(sender, "/reports watch <player>");

      return;
    }

    if (!require(sender, "reportdesk.watch") || !allowAction(sender)) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    String target = args[1];

    var validation = plugin.validator().validatePlayerName(target);

    if (!validation.valid()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.GENERAL_INVALID_INPUT,
                  Map.of("reason", validation.reason().name().toLowerCase(Locale.ROOT))));

      return;
    }

    var result = plugin.watchlist().toggle(staff, target);

    String key =
        switch (result) {
          case ADDED -> MessageKeys.ADMIN_WATCH_ADDED;

          case REMOVED -> MessageKeys.ADMIN_WATCH_REMOVED;

          case LIMIT_REACHED -> MessageKeys.ADMIN_WATCH_LIMIT;

          case DISABLED -> MessageKeys.ADMIN_WATCH_DISABLED;

          case INVALID, NOT_WATCHED -> MessageKeys.GENERAL_INVALID_INPUT;
        };

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("target", target);

    placeholders.put(
        "limit", String.valueOf(plugin.config().notifications().watchlistMaxTargets()));

    if (result == com.reportdesk.service.WatchlistService.ToggleResult.INVALID) {

      placeholders.put("reason", "invalid_player_name");
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(key, placeholders));

    if (result == com.reportdesk.service.WatchlistService.ToggleResult.ADDED
        || result == com.reportdesk.service.WatchlistService.ToggleResult.REMOVED) {

      plugin.audit(
          result == com.reportdesk.service.WatchlistService.ToggleResult.ADDED
              ? "WATCH"
              : "UNWATCH",
          staff,
          0L,
          target);
    }
  }

  private void unwatch(CommandSender sender, String[] args) {

    if (args.length < 2) {

      usage(sender, "/reports unwatch <player>");

      return;
    }

    if (!require(sender, "reportdesk.watch") || !allowAction(sender)) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    String target = args[1];

    var validation = plugin.validator().validatePlayerName(target);

    if (!validation.valid()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.GENERAL_INVALID_INPUT,
                  Map.of("reason", validation.reason().name().toLowerCase(Locale.ROOT))));

      return;
    }

    var result = plugin.watchlist().remove(staff, target);

    String key =
        switch (result) {
          case REMOVED -> MessageKeys.ADMIN_WATCH_REMOVED;

          case NOT_WATCHED -> MessageKeys.ADMIN_WATCH_NOT_FOUND;

          case DISABLED -> MessageKeys.ADMIN_WATCH_DISABLED;

          case ADDED, LIMIT_REACHED, INVALID -> MessageKeys.GENERAL_INVALID_INPUT;
        };

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("target", target);

    if (result == com.reportdesk.service.WatchlistService.ToggleResult.INVALID) {

      placeholders.put("reason", "invalid_player_name");
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(key, placeholders));

    if (result == com.reportdesk.service.WatchlistService.ToggleResult.REMOVED) {

      plugin.audit("UNWATCH", staff, 0L, target);
    }
  }

  private void watching(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.watch")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    int pageNumber = 1;

    if (args.length >= 2) {

      Integer parsed = parseInteger(args[1]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

        return;
      }

      pageNumber = parsed;
    }

    List<WatchEntry> entries = plugin.watchlist().watchedBy(staff.getUniqueId());

    Page<WatchEntry> page = Page.of(entries, pageNumber, plugin.config().reports().textPageSize());

    sender.sendMessage(
        plugin
            .messages()
            .component(
                MessageKeys.ADMIN_WATCHING_HEADER,
                Map.of("count", String.valueOf(entries.size()))));

    if (page.items().isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).component(MessageKeys.ADMIN_WATCHING_EMPTY, Map.of()));

      return;
    }

    for (WatchEntry entry : page.items()) {

      sender.sendMessage(
          plugin
              .messages()
              .component(
                  MessageKeys.ADMIN_WATCHING_LINE,
                  Map.of(
                      "target", entry.targetName(),
                      "created", TimeText.absolute(entry.createdAt(), plugin.messagesFor(sender)))));
    }

    if (page.totalPages() > 1) {

      sender.sendMessage(
          plugin
              .messages()
              .component(
                  MessageKeys.GENERAL_PAGE,
                  Map.of(
                      "page", String.valueOf(page.page()),
                      "pages", String.valueOf(page.totalPages()))));
    }
  }

  private void delete(CommandSender sender, String[] args) {

    Report report = report(sender, args, 1);

    if (report == null || !allowAction(sender) || !require(sender, "reportdesk.admin.delete")) {

      return;
    }

    Player staff = actor(sender);

    if (staff == null) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    sendResult(sender, plugin.reportService().delete(report, staff));
  }

  private void purge(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.admin.delete")) {

      return;
    }

    int days = plugin.config().reports().retentionDays();

    if (args.length >= 2) {

      Integer parsed = parseInteger(args[1]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_days")));

        return;
      }

      days = parsed;
    }

    if (days <= 0) {

      usage(sender, "/reports purge <days>");

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    int finalDays = days;

    plugin
        .maintenance()
        .purgeOlderThan(finalDays)
        .whenComplete(
            (result, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin.getLogger().warning("Purge failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      if (result == null || !result.changed()) {

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_PURGE_NONE, Map.of()));

                        return;
                      }

                      sender.sendMessage(
                          plugin
                              .messages()
                              .prefixed(
                                  MessageKeys.ADMIN_PURGED,
                                  Map.of(
                                      "reports", String.valueOf(result.purgedReports()),
                                      "evidence", String.valueOf(result.purgedEvidence()),
                                      "audit", String.valueOf(result.purgedAudit()))));
                    }));
  }

  private void export(CommandSender sender) {

    if (!allowAction(sender)) {

      return;
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_STARTED, Map.of()));

    plugin
        .storage()
        .exportCsv(plugin.repository().snapshot())
        .whenComplete(
            (path, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin.getLogger().warning("Export failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      String display;

                      try {

                        display = plugin.getDataFolder().toPath().relativize(path).toString();

                      } catch (IllegalArgumentException exception) {

                        display = path.getFileName().toString();
                      }

                      sender.sendMessage(
                          plugin
                              .messages()
                              .prefixed(MessageKeys.ADMIN_EXPORT_DONE, Map.of("file", display)));

                      plugin.audit("EXPORT", actor(sender), 0L, display);
                    }));
  }

  private void audit(CommandSender sender, String[] args) {

    if (!allowAction(sender)) {

      return;
    }

    // Sub-commands first: "audit search <keyword...>" and "audit export".
    if (args.length >= 2) {

      String sub = args[1].toLowerCase(Locale.ROOT);

      if ("search".equals(sub)) {

        auditSearch(sender, args);

        return;
      }

      if ("export".equals(sub)) {

        auditExport(sender);

        return;
      }
    }

    AuditEntry.ActorType filter = null;
    int page = 1;

    if (args.length >= 2) {

      String token = args[1].toLowerCase(Locale.ROOT);

      if ("all".equals(token)) {

        filter = null;

      } else if (isActorTypeToken(token)) {

        filter = AuditEntry.parseType(token);

      } else {

        Integer parsed = parseInteger(token);

        if (parsed == null || parsed <= 0) {

          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

          return;
        }

        page = parsed;
      }

      if (filter != null && args.length >= 3) {

        Integer parsed = parseInteger(args[2]);

        if (parsed == null || parsed <= 0) {

          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

          return;
        }

        page = parsed;
      }
    }

    int requested = page;

    plugin
        .auditStorage()
        .readPage(requested, plugin.config().audit().pageSize(), filter)
        .whenComplete(
            (lines, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin.getLogger().warning("Audit read failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin
                                .messages()
                                .prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      plugin.view().sendAudit(sender, requested, lines);
                    }));
  }

  private static boolean isActorTypeToken(String token) {

    return switch (token) {
      case "staff", "player", "system", "console", "web" -> true;

      default -> false;
    };
  }

  /** {@code /reports audit search <keyword...>} — newest activity lines matching the keyword. */
  private void auditSearch(CommandSender sender, String[] args) {

    String keyword =
        args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";

    int pageSize = plugin.config().audit().pageSize();

    plugin
        .auditStorage()
        .search(keyword, pageSize)
        .whenComplete(
            (lines, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning("Audit search failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin
                                .messages()
                                .prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      plugin.view().sendAudit(sender, 1, lines);
                    }));
  }

  /** {@code /reports audit export} — write the full audit log to a CSV in the export directory. */
  private void auditExport(CommandSender sender) {

    // Permission + admin-cooldown were already enforced by the outer audit() dispatcher;
    // a second allowAction here would always trip the cooldown and reject the export.
    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_STARTED, Map.of()));

    plugin
        .auditStorage()
        .exportCsv(plugin.storage().exportDirectory())
        .whenComplete(
            (path, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning("Audit export failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      String display;

                      try {

                        display = plugin.getDataFolder().toPath().relativize(path).toString();

                      } catch (IllegalArgumentException exception) {

                        display = path.getFileName().toString();
                      }

                      sender.sendMessage(
                          plugin
                              .messages()
                              .prefixed(MessageKeys.ADMIN_EXPORT_DONE, Map.of("file", display)));

                      plugin.audit("AUDIT_EXPORT", actor(sender), 0L, display);
                    }));
  }

  private void reload(CommandSender sender) {

    if (!require(sender, "reportdesk.reload") || !allowAction(sender)) {

      return;
    }

    try {

      plugin.reloadAll();

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_RELOADED, Map.of()));

      plugin.audit("RELOAD", actor(sender), 0L, "");

    } catch (RuntimeException exception) {

      plugin.getLogger().warning("Reload failed: " + exception.getMessage());

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_RELOAD_FAILED, Map.of()));
    }
  }

  /**
   * Re-runs the startup update check on demand. The HTTP request runs on the update service's own
   * background thread; the reply is delivered back on the main thread because the sender may be a
   * player and the message is rendered in that player's language.
   */
  private void checkUpdate(CommandSender sender) {

    if (!require(sender, "reportdesk.admin")) {

      return;
    }

    if (!plugin.config().updateCheck().active()) {

      sender.sendMessage(
          plugin
              .messagesFor(sender)
              .prefixed(
                  MessageKeys.UPDATE_CHECK_FAILED, Map.of("reason", "update-check.enabled=false")));

      return;
    }

    boolean started =
        plugin
            .updates()
            .checkAsync(
                outcome ->
                    plugin
                        .taskScheduler()
                        .mainTask(
                            () -> {
                              Messages messages = plugin.messagesFor(sender);

                              switch (outcome.status()) {
                                case OUTDATED ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_AVAILABLE,
                                            Map.of(
                                                "current", outcome.currentVersion(),
                                                "latest", String.valueOf(outcome.latestVersion()),
                                                "url", outcome.url())));

                                case UP_TO_DATE ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_UP_TO_DATE,
                                            Map.of("current", outcome.currentVersion())));

                                case FAILED ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_CHECK_FAILED,
                                            Map.of("reason", outcome.detail())));

                                default ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_CHECKING,
                                            Map.of("current", outcome.currentVersion())));
                              }
                            }));

    if (!started) {

      sender.sendMessage(
          plugin
              .messagesFor(sender)
              .prefixed(
                  MessageKeys.UPDATE_CHECKING,
                  Map.of("current", plugin.updates().currentVersion())));
    }
  }

  private void network(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.admin")) {

      return;
    }

    String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";

    switch (sub) {
      case "status", "info" -> networkStatus(sender);

      case "nodes" -> networkNodes(sender);

      case "find", "where" -> networkFind(sender, args);

      case "sync" -> networkSync(sender);

      default -> usage(sender, "/reports network [status|nodes|find <player>|sync]");
    }
  }

  /** /reports native [queue|view <id>|help] - Java 1.21.6+ native dialog workbench. */
  private void nativeForms(CommandSender sender, String[] args) {

    if (!(sender instanceof Player player)) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    if (!require(player, "reportdesk.admin")) {

      return;
    }

    if (plugin.nativeForm() == null || !plugin.nativeForm().enabled()) {

      player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.disabled", Map.of()));

      return;
    }

    if (!plugin.nativeForm().supportsClient(player)) {

      player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));

      return;
    }

    String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "queue";

    switch (sub) {
      case "queue", "menu", "open" -> {
        int page = 1;
        if (args.length >= 3) {
          try {
            page = Math.max(1, Integer.parseInt(args[2]));
          } catch (NumberFormatException ignored) {
            page = 1;
          }
        }
        if (!plugin.nativeForm().openAdminQueueForm(player, ReportFilter.unclosed(), page)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "list" -> {
        if (!plugin.nativeForm().openAdminQueueForm(player, ReportFilter.all(), 1)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "view", "info", "detail" -> {
        if (args.length < 3) {
          usage(sender, "/reports native view <id>");
          return;
        }
        long id;
        try {
          id = Long.parseLong(args[2].trim());
        } catch (NumberFormatException ex) {
          player.sendMessage(
              plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));
          return;
        }
        if (id <= 0) {
          player.sendMessage(
              plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));
          return;
        }
        if (!plugin.nativeForm().openAdminDetailForm(player, id)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "help" ->
          player.sendMessage(
              plugin.messagesFor(player).component(MessageKeys.NATIVE_FORM_HELP_ADMIN, Map.of()));

      default -> usage(sender, "/reports native [queue|list|view <id>|help]");
    }
  }

  private void networkStatus(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    PluginConfig.Network settings = plugin.network().settings();

    long now = System.currentTimeMillis();

    long last = plugin.network().lastSyncAt();

    String lastText =
        last <= 0L ? "-" : Math.max(0L, (now - last) / 1000L) + "s";

    String messagingText =
        plugin
            .messagesFor(sender)
            .plain(
                plugin.network().messagingConnected()
                    ? MessageKeys.GENERAL_ENABLED
                    : MessageKeys.GENERAL_DISABLED);

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_HEADER,
            Map.of(
                "node", plugin.network().localNodeId(),
                "proxy", settings.proxyServerName())));

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_LINE,
            Map.of(
                "dir", plugin.network().sharedDirectory().toString(),
                "interval", String.valueOf(settings.syncIntervalSeconds()),
                "messaging", messagingText)));

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_COUNTS,
            Map.of(
                "nodes", String.valueOf(plugin.network().activeRemoteNodeCount()),
                "players", String.valueOf(plugin.network().remoteOnlineCount()),
                "notices", String.valueOf(plugin.network().pendingNoticeCount()),
                "last", lastText)));

    if (plugin.network().activeRemoteNodeCount() == 0) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_NO_NODES, Map.of()));
    }
  }

  private void networkNodes(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    var nodes = plugin.network().activeRemoteNodes();

    if (nodes.isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_NO_NODES, Map.of()));

      return;
    }

    long now = System.currentTimeMillis();

    int max = plugin.config().reports().textPageSize();

    int shown = 0;

    for (var node : nodes) {

      if (shown >= max) {

        break;
      }

      long ago = Math.max(0L, (now - node.lastHeartbeatAt()) / 1000L);

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.NETWORK_NODE_LINE,
              Map.of(
                  "node", node.nodeId(),
                  "proxy", node.proxyServerName(),
                  "count", String.valueOf(node.onlineCount()),
                  "ago", String.valueOf(ago))));

      shown++;
    }
  }

  private void networkFind(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports network find <player>");

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    String target = plugin.validator().normalizeName(args[2]);

    if (!plugin.validator().validatePlayerName(target).valid()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_player")));

      return;
    }

    plugin.auditActor(
        "NETWORK_FIND", sender instanceof Player ? sender.getName() : "console", 0L, target);

    if (plugin.network() != null && plugin.network().active()) {

      var remote = plugin.network().findRemoteOnline(target);

      if (remote != null) {

        sender.sendMessage(
            plugin.messagesFor(sender).prefixed(
                MessageKeys.NETWORK_FIND_FOUND,
                Map.of(
                    "player", remote.name(),
                    "server", remote.displayName(),
                    "proxy", remote.proxyServerName(),
                    "node", remote.nodeId())));

        return;
      }
    }

    Player local = Bukkit.getPlayerExact(target);

    if (local != null) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.NETWORK_FIND_FOUND,
              Map.of(
                  "player", local.getName(),
                  "server", plugin.config().serverName(),
                  "proxy", plugin.config().network().proxyServerName(),
                  "node", plugin.network() != null ? plugin.network().localNodeId() : "-")));

      return;
    }

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_FIND_NOT_FOUND, Map.of("player", target)));
  }

  private void networkSync(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    plugin.network().requestPoll();

    plugin.auditActor(
        "NETWORK_SYNC", sender instanceof Player ? sender.getName() : "console", 0L, "manual");

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_SYNC_QUEUED, Map.of()));
  }

  private void config(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.config")) {

      return;
    }

    if (args.length < 2) {

      usage(sender, "/reports config <list|get|set|reset|restore> [key|backup] [value...]");

      return;
    }

    switch (args[1].toLowerCase(Locale.ROOT)) {
      case "list" -> configList(sender, args);

      case "get", "info" -> configGet(sender, args);

      case "set" -> configSet(sender, args, false);

      case "reset" -> configSet(sender, args, true);

      case "restore" -> configRestore(sender, args);

      default ->
          usage(sender, "/reports config <list|get|set|reset|restore> [key|backup] [value...]");
    }
  }

  /**
   * {@code /reports config restore [latest|编号] [confirm]} — restores config.yml from a backup
   * (roadmap R2). Without a token the newest-first backup list is shown; without {@code confirm}
   * the destructive step stops with a confirmation prompt. A successful restore backs up the
   * current config, writes the backup atomically on the storage executor and then reloads the
   * plugin; the action is audited asynchronously.
   */
  private void configRestore(CommandSender sender, String[] args) {

    if (args.length < 3) {

      configRestoreList(sender);

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    String token = args[2];

    boolean confirmed = args.length >= 4 && args[3].equalsIgnoreCase("confirm");

    plugin
        .configEditor()
        .restore(token, confirmed)
        .whenComplete(
            (result, error) ->
                runOnMain(
                    () -> {
                      if (error != null || result == null) {

                        sender.sendMessage(
                            plugin
                                .messagesFor(sender)
                                .prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      sendRestoreResult(sender, result, token);

                      if (result.ok()) {

                        plugin.audit(
                            "CONFIG_RESTORE", actor(sender), 0L, result.newValue());
                      }
                    }));
  }

  /** Lists available config backups, newest first, with their restore index. */
  private void configRestoreList(CommandSender sender) {

    plugin
        .storage()
        .listConfigBackups()
        .whenComplete(
            (backups, error) ->
                runOnMain(
                    () -> {
                      Messages messages = plugin.messagesFor(sender);

                      if (error != null || backups == null) {

                        sender.sendMessage(
                            messages.prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      if (backups.isEmpty()) {

                        sender.sendMessage(
                            messages.prefixed(MessageKeys.CONFIG_BACKUPS_EMPTY, Map.of()));

                        return;
                      }

                      sender.sendMessage(
                          messages
                              .prefixed(
                                  MessageKeys.CONFIG_BACKUPS_HEADER,
                                  Map.of("count", String.valueOf(backups.size()))));

                      for (int index = 0; index < backups.size(); index++) {

                        sender.sendMessage(
                            messages
                                .prefixed(
                                    MessageKeys.CONFIG_BACKUPS_LINE,
                                    Map.of(
                                        "index", String.valueOf(index + 1),
                                        "file", backups.get(index))));
                      }
                    }));
  }

  private void sendRestoreResult(
      CommandSender sender, ConfigEditService.Result result, String token) {

    Messages messages = plugin.messagesFor(sender);

    switch (result.status()) {
      case OK ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_RESTORED, Map.of("file", result.newValue())));

      case CONFIRM_REQUIRED ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_RESTORE_CONFIRM, Map.of("file", result.reason())));

      case BACKUP_NOT_FOUND ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_BACKUP_NOT_FOUND, Map.of("file", token)));

      case LOADING ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LOADING, Map.of()));

      case WRITE_FAILED ->
          sender.sendMessage(
              plugin
                  .messagesFor(sender)
                  .prefixed(MessageKeys.CONFIG_WRITE_FAILED, Map.of("reason", result.reason())));

      default ->
          sender.sendMessage(
              plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));
    }
  }

  private void configList(CommandSender sender, String[] args) {

    String query = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "";

    int pageNumber = 1;

    if (args.length >= 4) {

      Integer parsed = parseInteger(args[3]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

        return;
      }

      pageNumber = parsed;
    }

    List<ConfigKey> keys = new ArrayList<>();

    for (ConfigKey key : ConfigKeys.all()) {

      if (query.isEmpty() || key.path().contains(query)) {

        keys.add(key);
      }
    }

    Page<ConfigKey> page = Page.of(keys, pageNumber, plugin.config().reports().textPageSize());

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_LIST_HEADER,
                Map.of(
                    "count", String.valueOf(keys.size()),
                    "page", String.valueOf(page.page()),
                    "pages", String.valueOf(page.totalPages()))));

    if (page.items().isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LIST_EMPTY, Map.of()));

      return;
    }

    for (ConfigKey key : page.items()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.CONFIG_LIST_LINE,
                  Map.of(
                      "key", key.path(),
                      "value", key.display(key.current(plugin.config())))));
    }

    if (page.totalPages() > 1) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.GENERAL_PAGE,
                  Map.of(
                      "page", String.valueOf(page.page()),
                      "pages", String.valueOf(page.totalPages()))));
    }
  }

  private void configGet(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports config get <key>");

      return;
    }

    Optional<ConfigKey> found = ConfigKeys.find(args[2]);

    if (found.isEmpty()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", args[2])));

      return;
    }

    ConfigKey key = found.get();

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_GET,
                Map.of(
                    "key", key.path(),
                    "value", key.display(key.current(plugin.config())),
                    "type", configType(key))));

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_DEFAULT,
                Map.of("default", key.display(key.current(plugin.configEditor().defaults())))));

    if (key.restartRequired()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_RESTART, Map.of()));
    }
  }

  private void configSet(CommandSender sender, String[] args, boolean reset) {

    if (args.length < 3) {

      usage(sender, reset ? "/reports config reset <key>" : "/reports config set <key> <value...>");

      return;
    }

    Optional<ConfigKey> found = ConfigKeys.find(args[2]);

    if (found.isEmpty()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", args[2])));

      return;
    }

    ConfigKey key = found.get();

    if (!reset && args.length < 4) {

      usage(sender, "/reports config set " + key.path() + " <value>");

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    CompletableFuture<ConfigEditService.Result> pending =
        reset ? plugin.configEditor().reset(key) : plugin.configEditor().set(key, join(args, 3));

    pending.whenComplete(
        (result, error) ->
            runOnMain(
                () -> {
                  if (error != null || result == null) {

                    plugin
                        .getLogger()
                        .warning(
                            "Config edit failed: "
                                + (error == null ? "no result" : error.getMessage()));

                    sender.sendMessage(
                        plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                    return;
                  }

                  sendConfigResult(sender, result, reset);

                  if (result.ok()) {

                    plugin.audit(
                        reset ? "CONFIG_RESET" : "CONFIG_SET",
                        actor(sender),
                        0L,
                        result.key() + "=" + result.newValue());
                  }
                }));
  }

  private void sendConfigResult(
      CommandSender sender, ConfigEditService.Result result, boolean reset) {

    switch (result.status()) {
      case OK -> {
        sender.sendMessage(
            plugin
                .messages()
                .prefixed(
                    reset ? MessageKeys.CONFIG_RESET : MessageKeys.CONFIG_APPLIED,
                    Map.of(
                        "key", result.key(),
                        "old", result.oldValue(),
                        "new", result.newValue(),
                        "value", result.newValue())));

        if (result.restartRequired()) {

          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_RESTART, Map.of()));
        }
      }

      case DISABLED ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_DISABLED, Map.of()));

      case LOADING ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LOADING, Map.of()));

      case BUSY ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_BUSY, Map.of()));

      case UNKNOWN ->
          sender.sendMessage(
              plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", result.key())));

      case INVALID, REJECTED ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.CONFIG_REJECTED, Map.of("reason", result.reason())));

      case WRITE_FAILED ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.CONFIG_WRITE_FAILED, Map.of("reason", result.reason())));
    }
  }

  private static String configType(ConfigKey key) {

    return switch (key.kind()) {
      case BOOLEAN -> "boolean";

      case INTEGER -> "integer";

      case LONG -> "long";

      case STRING -> "string";

      case CHOICE -> "choice: " + String.join("/", key.suggestions());
    };
  }

  private void sendHelp(CommandSender sender) {

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_HELP_HEADER, Map.of()));

    for (String key :
        List.of(
            MessageKeys.ADMIN_HELP_LIST,
            MessageKeys.ADMIN_HELP_SEARCH,
            MessageKeys.ADMIN_HELP_VIEW,
            MessageKeys.ADMIN_HELP_CLAIM,
            MessageKeys.ADMIN_HELP_RELEASE,
            MessageKeys.ADMIN_HELP_ASSIGN,
            MessageKeys.ADMIN_HELP_TRANSFER,
            MessageKeys.ADMIN_HELP_CLOSE,
            MessageKeys.ADMIN_HELP_REOPEN,
            MessageKeys.ADMIN_HELP_TP,
            MessageKeys.ADMIN_HELP_EVIDENCE,
            MessageKeys.ADMIN_HELP_NOTE,
            MessageKeys.ADMIN_HELP_REPLY,
            MessageKeys.ADMIN_HELP_REPLIES,
            MessageKeys.ADMIN_HELP_DELETE,
            MessageKeys.ADMIN_HELP_PURGE,
            MessageKeys.ADMIN_HELP_OVERDUE,
            MessageKeys.ADMIN_HELP_SLA,
            MessageKeys.ADMIN_HELP_SMART,
            MessageKeys.ADMIN_HELP_BULK,
            MessageKeys.ADMIN_HELP_WATCH,
            MessageKeys.ADMIN_HELP_UNWATCH,
            MessageKeys.ADMIN_HELP_WATCHING,
            MessageKeys.ADMIN_HELP_STATS,
            MessageKeys.ADMIN_HELP_METRICS,
            MessageKeys.ADMIN_HELP_EXPORT,
            MessageKeys.ADMIN_HELP_AUDIT,
            MessageKeys.ADMIN_HELP_RELOAD,
            MessageKeys.ADMIN_HELP_UPDATE,
            MessageKeys.ADMIN_HELP_NETWORK,
            MessageKeys.ADMIN_HELP_CONFIG,
            MessageKeys.ADMIN_HELP_MENU)) {

      sender.sendMessage(plugin.messagesFor(sender).component(key, Map.of()));
    }
  }

  private Report report(CommandSender sender, String[] args, int index) {

    if (args.length <= index) {

      usage(sender, "/reports " + args[0] + " <id>");

      return null;
    }

    Long id = parseLong(args[index]);

    if (id == null || id <= 0) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));

      return null;
    }

    Optional<Report> report = plugin.repository().get(id);

    if (report.isEmpty()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(id))));

      return null;
    }

    return report.get();
  }

  private void sendResult(CommandSender sender, ReportService.OpResult result) {

    sender.sendMessage(plugin.messagesFor(sender).prefixed(result.messageKey(), result.placeholders()));
  }

  private boolean require(CommandSender sender, String permission) {

    if (sender.hasPermission(permission)) {

      return true;
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_NO_PERMISSION, Map.of()));

    return false;
  }

  private boolean allowAction(CommandSender sender) {

    long cooldown = plugin.config().security().adminCooldownMillis();

    if (cooldown <= 0) {

      return true;
    }

    if (sender instanceof Player player
        && player.hasPermission(plugin.config().limits().bypassPermission())) {

      return true;
    }

    // Non-player senders (the console, remote console, automation) are trusted, not flood-prone:
    // they share no per-player cooldown bucket, so the fixed zero-UUID fallback is skipped.
    if (!(sender instanceof Player player)) {

      return true;
    }

    UUID key = player.getUniqueId();

    long now = System.currentTimeMillis();

    Long last = lastUse.get(key);

    if (last != null && now - last < cooldown) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of()));

      return false;
    }

    lastUse.put(key, now);

    return true;
  }

  private Player actor(CommandSender sender) {

    return sender instanceof Player player ? player : null;
  }

  private void runOnMain(Runnable task) {

    if (!plugin.isEnabled()) {

      return;
    }

    try {

      Bukkit.getScheduler().runTask(plugin, task);

    } catch (RuntimeException exception) {

      plugin.getLogger().warning("Could not run command callback: " + exception.getMessage());
    }
  }

  private void usage(CommandSender sender, String usage) {

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_USAGE, Map.of("usage", usage)));
  }

  private static String join(String[] args, int start) {

    if (start >= args.length) {

      return "";
    }

    return String.join(" ", Arrays.copyOfRange(args, start, args.length)).trim();
  }

  private static Integer parseInteger(String value) {

    try {

      return Integer.parseInt(value.trim());

    } catch (RuntimeException exception) {

      return null;
    }
  }

  private static Long parseLong(String value) {

    try {

      return Long.parseLong(value.trim());

    } catch (RuntimeException exception) {

      return null;
    }
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {

    if (!sender.hasPermission("reportdesk.admin")) {

      return List.of();
    }

    if (args.length == 1) {

      return filter(SUBCOMMANDS, args[0]);
    }

    if (args.length == 2) {

      String sub = args[0].toLowerCase(Locale.ROOT);

      if (sub.equals("audit") || sub.equals("log") || sub.equals("activity")) {

        return filter(
            List.of("all", "staff", "player", "system", "console", "web", "search", "export"),
            args[1]);
      }

      if (sub.equals("config")) {

        return filter(List.of("list", "get", "set", "reset"), args[1]);
      }

      if (sub.equals("network") || sub.equals("net")) {

        return filter(List.of("status", "nodes", "find", "sync"), args[1]);
      }

      if (sub.equals("native") || sub.equals("dialog")) {

        return filter(List.of("queue", "list", "view", "help"), args[1]);
      }

      if (sub.equals("list")) {

        return filter(listSuggestions(), args[1]);
      }

      if (sub.equals("search")
          || sub.equals("close")
          || sub.equals("purge")
          || sub.equals("overdue")
          || sub.equals("watching")) {

        return List.of();
      }

      if (sub.equals("watch") || sub.equals("unwatch")) {

        return filter(onlinePlayerNames(), args[1]);
      }

      if (sub.equals("smart")) {

        return filter(List.of("review"), args[1]);
      }

      if (sub.equals("bulk")) {

        return filter(List.of("close", "export"), args[1]);
      }

      if (List.of(
              "view",
              "info",
              "claim",
              "release",
              "assign",
              "transfer",
              "reopen",
              "tp",
              "evidence",
              "note",
              "reply",
              "replies",
              "thread",
              "delete")
          .contains(sub)) {

        return filter(reportIds(), args[1]);
      }
    }

    if (args.length == 3
        && (args[0].equalsIgnoreCase("assign") || args[0].equalsIgnoreCase("transfer"))) {

      return filter(onlineAdminNames(), args[2]);
    }

    if (args.length == 3
        && (args[0].equalsIgnoreCase("network") || args[0].equalsIgnoreCase("net"))
        && args[1].equalsIgnoreCase("find")) {

      return filter(onlinePlayerNames(), args[2]);
    }

    if (args.length == 3
        && (args[0].equalsIgnoreCase("native") || args[0].equalsIgnoreCase("dialog"))
        && (args[1].equalsIgnoreCase("view")
            || args[1].equalsIgnoreCase("info")
            || args[1].equalsIgnoreCase("detail"))) {

      return filter(reportIds(), args[2]);
    }

    if (args.length == 3 && args[0].equalsIgnoreCase("close")) {

      return filter(List.of("resolved", "rejected", "duplicate", "insufficient"), args[2]);
    }

    if (args.length == 3 && args[0].equalsIgnoreCase("bulk")
        && args[1].equalsIgnoreCase("close")) {

      return filter(List.of("resolved", "rejected", "duplicate", "insufficient"), args[2]);
    }

    if (args.length == 3 && args[0].equalsIgnoreCase("bulk")
        && args[1].equalsIgnoreCase("export")) {

      return filter(
          List.of(
              "all", "open", "claimed", "resolved", "rejected", "duplicate", "auto-closed",
              "overdue"),
          args[2]);
    }

    if (args.length >= 3 && args[0].equalsIgnoreCase("list")) {

      return filter(listSuggestions(), args[args.length - 1]);
    }

    if (args[0].equalsIgnoreCase("config")) {

      String action = args[1].toLowerCase(Locale.ROOT);

      if (args.length == 3 && List.of("get", "set", "reset").contains(action)) {

        return filter(ConfigKeys.paths(), args[2]);
      }

      if (args.length == 4 && action.equals("set")) {

        Optional<ConfigKey> key = ConfigKeys.find(args[2]);

        if (key.isPresent()) {

          if (key.get().kind() == ConfigKey.Kind.BOOLEAN) {

            return filter(List.of("true", "false"), args[3]);
          }

          if (key.get().kind() == ConfigKey.Kind.CHOICE) {

            return filter(key.get().suggestions(), args[3]);
          }
        }
      }

      return List.of();
    }

    return List.of();
  }

  private List<String> listSuggestions() {

    List<String> values =
        new ArrayList<>(
            List.of(
                "all",
                "open",
                "claimed",
                "resolved",
                "rejected",
                "duplicate",
                "auto-closed",
                "mine",
                "oldest",
                "newest",
                "priority",
                "smart",
                "overdue",
                "priority:low",
                "priority:normal",
                "priority:high",
                "priority:urgent"));

    for (var category : plugin.config().categories()) {

      values.add("cat:" + category.id());
    }

    return values;
  }

  private List<String> reportIds() {

    // Tab completion only needs a handful of ids; walk the unsorted snapshot instead of
    // all() so every keypress is a linear pass rather than a full copy-and-sort.
    List<String> ids = new ArrayList<>();

    for (Report report : plugin.repository().snapshot()) {

      ids.add(String.valueOf(report.id()));

      if (ids.size() >= 50) {

        break;
      }
    }

    return ids;
  }

  private List<String> onlinePlayerNames() {

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      names.add(online.getName());
    }

    return names;
  }

  /** Online players holding the admin node, for assign/transfer tab completion. */
  private List<String> onlineAdminNames() {

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (online.hasPermission("reportdesk.admin")) {

        names.add(online.getName());
      }
    }

    return names;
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
