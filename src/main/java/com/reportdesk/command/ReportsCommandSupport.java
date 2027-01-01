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

/** Shared parameter validation, permissions, cooldown and output surface for /reports handlers. */
abstract class ReportsCommandSupport {

  static final List<String> SUBCOMMANDS =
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

  final ReportDeskPlugin plugin;

  final Map<UUID, Long> lastUse;

  ReportsCommandSupport(ReportDeskPlugin plugin) {

    this.plugin = plugin;

    this.lastUse = new ConcurrentHashMap<>();
  }

  ReportsCommandSupport(ReportsCommandSupport shared) {

    this.plugin = shared.plugin;

    this.lastUse = shared.lastUse;
  }

  /** Drops the per-sender cooldown state when the player leaves; called from the quit listener. */
  public void forget(UUID playerId) {

    if (playerId == null) {

      return;
    }

    lastUse.remove(playerId);
  }

  void sendHelp(CommandSender sender) {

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

  Report report(CommandSender sender, String[] args, int index) {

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

  void sendResult(CommandSender sender, ReportService.OpResult result) {

    sender.sendMessage(plugin.messagesFor(sender).prefixed(result.messageKey(), result.placeholders()));
  }

  boolean require(CommandSender sender, String permission) {

    if (sender.hasPermission(permission)) {

      return true;
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_NO_PERMISSION, Map.of()));

    return false;
  }

  boolean allowAction(CommandSender sender) {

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

  Player actor(CommandSender sender) {

    return sender instanceof Player player ? player : null;
  }

  void runOnMain(Runnable task) {

    if (!plugin.isEnabled()) {

      return;
    }

    try {

      Bukkit.getScheduler().runTask(plugin, task);

    } catch (RuntimeException exception) {

      plugin.getLogger().warning("Could not run command callback: " + exception.getMessage());
    }
  }

  void usage(CommandSender sender, String usage) {

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_USAGE, Map.of("usage", usage)));
  }

  static String join(String[] args, int start) {

    if (start >= args.length) {

      return "";
    }

    return String.join(" ", Arrays.copyOfRange(args, start, args.length)).trim();
  }

  static Integer parseInteger(String value) {

    try {

      return Integer.parseInt(value.trim());

    } catch (RuntimeException exception) {

      return null;
    }
  }

  static Long parseLong(String value) {

    try {

      return Long.parseLong(value.trim());

    } catch (RuntimeException exception) {

      return null;
    }
  }

  List<String> listSuggestions() {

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

  List<String> reportIds() {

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

  List<String> onlinePlayerNames() {

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      names.add(online.getName());
    }

    return names;
  }

  /** Online players holding the admin node, for assign/transfer tab completion. */
  List<String> onlineAdminNames() {

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (online.hasPermission("reportdesk.admin")) {

        names.add(online.getName());
      }
    }

    return names;
  }

  static List<String> filter(List<String> values, String prefix) {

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
