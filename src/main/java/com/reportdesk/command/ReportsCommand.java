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
 * persistence to asynchronous services. Subcommand implementations live in focused handlers
 * sharing {@link ReportsCommandSupport} for permissions, cooldown and input validation.
 */
public final class ReportsCommand extends ReportsCommandSupport
    implements CommandExecutor, TabCompleter {

  private final ReportQueryHandlers query;

  private final ReportActionHandlers actions;

  private final ReportBulkHandlers bulk;

  private final ReportWatchHandlers watch;

  private final ReportAuditHandlers audit;

  private final ReportOpsHandlers ops;

  public ReportsCommand(ReportDeskPlugin plugin) {

    super(plugin);

    this.query = new ReportQueryHandlers(this);

    this.actions = new ReportActionHandlers(this);

    this.bulk = new ReportBulkHandlers(this);

    this.watch = new ReportWatchHandlers(this);

    this.audit = new ReportAuditHandlers(this);

    this.ops = new ReportOpsHandlers(this);
  }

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
      case "menu", "gui", "admin" -> ops.menu(sender);

      case "list" -> query.list(sender, args);

      case "search" -> query.search(sender, args);

      case "view", "info" -> query.view(sender, args);

      case "claim" -> actions.claim(sender, args);

      case "release" -> actions.release(sender, args);

      case "assign" -> actions.assign(sender, args);

      case "transfer" -> actions.transfer(sender, args);

      case "close" -> actions.close(sender, args);

      case "reopen" -> actions.reopen(sender, args);

      case "tp" -> actions.teleport(sender, args);

      case "evidence" -> actions.evidence(sender, args);

      case "note" -> actions.note(sender, args);

      case "reply" -> actions.reply(sender, args);

      case "replies", "thread" -> actions.replies(sender, args);

      case "delete" -> actions.delete(sender, args);

      case "purge" -> actions.purge(sender, args);

      case "overdue" -> query.overdue(sender, args);

      case "sla" -> query.sla(sender, args);

      case "metrics" -> query.metrics(sender);

      case "smart" -> query.smart(sender, args);

      case "bulk" -> bulk.bulk(sender, args);

      case "watch" -> watch.watch(sender, args);

      case "unwatch" -> watch.unwatch(sender, args);

      case "watching" -> watch.watching(sender, args);

      case "stats" -> bulk.sendStats(sender, args);

      case "export" -> ops.export(sender);

      case "audit", "log", "activity" -> audit.audit(sender, args);

      case "reload" -> ops.reload(sender);

      case "update" -> ops.checkUpdate(sender);

      case "network", "net" -> ops.network(sender, args);

      case "native", "dialog" -> ops.nativeForms(sender, args);

      case "config" -> ops.config(sender, args);

      default ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.GENERAL_UNKNOWN_COMMAND, Map.of("command", label)));
    }

    return true;
  }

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
}
