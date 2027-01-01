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

/** State-changing report subcommands: claim, release, assign, transfer, close, reopen, tp, evidence, note, reply, replies, delete and purge. */
final class ReportActionHandlers extends ReportsCommandSupport {

  ReportActionHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void claim(CommandSender sender, String[] args) {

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

  void release(CommandSender sender, String[] args) {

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
  void assign(CommandSender sender, String[] args) {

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
  void transfer(CommandSender sender, String[] args) {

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

  void close(CommandSender sender, String[] args) {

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

  void reopen(CommandSender sender, String[] args) {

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

  void teleport(CommandSender sender, String[] args) {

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

  void finishTeleport(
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

  void evidence(CommandSender sender, String[] args) {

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
  void movementExport(CommandSender sender, String[] args) {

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

  void note(CommandSender sender, String[] args) {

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

  void reply(CommandSender sender, String[] args) {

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

  void replies(CommandSender sender, String[] args) {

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

  void delete(CommandSender sender, String[] args) {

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

  void purge(CommandSender sender, String[] args) {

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
}
