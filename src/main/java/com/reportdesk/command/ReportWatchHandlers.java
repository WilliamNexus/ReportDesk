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

/** Watchlist subcommands: watch, unwatch and watching. */
final class ReportWatchHandlers extends ReportsCommandSupport {

  ReportWatchHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void watch(CommandSender sender, String[] args) {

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

  void unwatch(CommandSender sender, String[] args) {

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

  void watching(CommandSender sender, String[] args) {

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
}
