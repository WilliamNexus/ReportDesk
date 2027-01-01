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

/** Audit log subcommands: audit, search and export. */
final class ReportAuditHandlers extends ReportsCommandSupport {

  ReportAuditHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void audit(CommandSender sender, String[] args) {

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

  static boolean isActorTypeToken(String token) {

    return switch (token) {
      case "staff", "player", "system", "console", "web" -> true;

      default -> false;
    };
  }

  /** {@code /reports audit search <keyword...>} — newest activity lines matching the keyword. */
  void auditSearch(CommandSender sender, String[] args) {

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
  void auditExport(CommandSender sender) {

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
}
