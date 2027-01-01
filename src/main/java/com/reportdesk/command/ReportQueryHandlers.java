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

/** Read-only query subcommands: list, search, view, overdue, metrics, sla and smart review. */
final class ReportQueryHandlers extends ReportsCommandSupport {

  ReportQueryHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void list(CommandSender sender, String[] args) {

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

  void search(CommandSender sender, String[] args) {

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

  void view(CommandSender sender, String[] args) {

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

  void overdue(CommandSender sender, String[] args) {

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
  void metrics(CommandSender sender) {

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
  void sla(CommandSender sender, String[] args) {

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
  void sendSlaBlock(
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

  String dimensionLabel(Messages messages, String dimension) {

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
  String dimensionValueLabel(Messages messages, String dimension, String value) {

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

  static String NotificationServicePriorityKey(com.reportdesk.core.ReportPriority priority) {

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
  void smart(CommandSender sender, String[] args) {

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

  void smartReview(CommandSender sender, String[] args) {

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

  static String percent(double ratio) {

    return String.format(Locale.ROOT, "%.0f%%", ratio * 100.0);
  }
}
