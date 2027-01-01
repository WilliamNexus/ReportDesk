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

/** Bulk close / export and stats subcommands; thresholds remain config-driven. */
final class ReportBulkHandlers extends ReportsCommandSupport {

  ReportBulkHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void bulk(CommandSender sender, String[] args) {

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
  void bulkCloseCmd(CommandSender sender, String[] args) {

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
  void bulkExport(CommandSender sender, String[] args) {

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
  void sendStats(CommandSender sender, String[] args) {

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
}
