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

package com.reportdesk.service;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportReply;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.util.TimeText;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Staff/reporter notifications. Everything is sent on the main thread; the webhook call is
 * asynchronous and never blocks.
 */
public final class NotificationService {

  private final ReportDeskPlugin plugin;

  public NotificationService(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  public void onCreated(Report report) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          PluginConfig.Notifications settings = plugin.config().notifications();

          Map<String, String> placeholders = placeholders(report);

          if (settings.staffEnabled()) {

            sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_NEW, placeholders));

            playStaffSound(settings);
          }

          if (settings.broadcastEnabled()) {

            String broadcast = messages.prefixed(MessageKeys.NOTIFY_BROADCAST_NEW, placeholders);

            for (Player online : Bukkit.getOnlinePlayers()) {

              playerMessage(online, broadcast);
            }
          }

          plugin.webhook().created(report);

          plugin.watchlist().onReportCreated(report);

          plugin.notificationChannelRegistry().dispatchCreated(report, placeholders);
        });
  }

  public void onClaimed(Report report, String staffName) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("staff", staffName == null ? "" : staffName);

          if (plugin.config().notifications().staffEnabled()) {

            sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_CLAIMED, placeholders));
          }

          notifyReporter(report, MessageKeys.NOTIFY_REPORTER_CLAIMED, placeholders);

          plugin.webhook().claimed(report, staffName);

          plugin.notificationChannelRegistry()
              .dispatchClaimed(report, staffName, placeholders);
        });
  }

  /**
   * Notifies staff that a report was assigned or transferred. The staff-wide line is gated by
   * {@code notifications.staff.enabled}; in addition, when the staff broadcast is off the assignee
   * gets a dedicated ping gated by {@code notifications.assign-notify-enabled} and the staff
   * permission, so an admin without the permission stays muted.
   */
  public void onAssigned(Report report, String staffName, boolean transfer) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("staff", staffName == null ? "" : staffName);

          String key =
              transfer ? MessageKeys.NOTIFY_STAFF_TRANSFERRED : MessageKeys.NOTIFY_STAFF_ASSIGNED;

          if (plugin.config().notifications().staffEnabled()) {

            sendStaff(messages.prefixed(key, placeholders));
          } else if (plugin.config().notifications().assignNotifyEnabled()) {

            Player assignee = Bukkit.getPlayer(report.claimedBy());

            if (assignee != null
                && assignee.hasPermission(plugin.config().notifications().staffPermission())) {

              playerMessage(assignee, plugin.messagesFor(assignee).prefixed(key, placeholders));
            }
          }
        });
  }

  public void onClosed(Report report, String staffName) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("staff", staffName == null ? "" : staffName);

          if (plugin.config().notifications().staffEnabled()) {

            sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_CLOSED, placeholders));
          }

          notifyReporter(report, MessageKeys.NOTIFY_REPORTER_CLOSED, placeholders);

          notifyTarget(report, MessageKeys.NOTIFY_TARGET_CLOSED, placeholders);

          plugin.webhook().closed(report, staffName);

          plugin.notificationChannelRegistry()
              .dispatchClosed(report, staffName, placeholders);
        });
  }

  public void onReopened(Report report, String staffName) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("staff", staffName == null ? "" : staffName);

          if (plugin.config().notifications().staffEnabled()) {

            sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_REOPENED, placeholders));
          }

          notifyReporter(report, MessageKeys.NOTIFY_REPORTER_REOPENED, placeholders);

          plugin.notificationChannelRegistry()
              .dispatchReopened(report, staffName, placeholders);
        });
  }

  public void onAutoDetected(Report report, int count, int windowSeconds) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("count", String.valueOf(count));

          placeholders.put("seconds", String.valueOf(windowSeconds));

          sendStaff(messages.prefixed(MessageKeys.EVIDENCE_AUTO_REPORT_STAFF, placeholders));

          plugin.webhook().created(report);
        });
  }

  public void staffAlert(String message) {

    runSync(() -> sendStaff(message));
  }

  /** Staff replies go to the reporter; player replies go to online staff. */
  public void onReply(Report report, ReportReply reply, boolean staff) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          placeholders.put("author", reply.authorName());

          placeholders.put("text", reply.text());

          if (staff) {

            notifyReporter(report, MessageKeys.NOTIFY_REPORTER_REPLY, placeholders);

          } else {

            sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_REPLY, placeholders));
          }
        });
  }

  public void onOverdue(Report report) {

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          long now = System.currentTimeMillis();

          long over = report.slaDueAt() <= 0 ? 0L : Math.max(0L, now - report.slaDueAt());

          placeholders.put("overdue", TimeText.duration(over, messages));

          sendStaff(messages.prefixed(MessageKeys.NOTIFY_STAFF_OVERDUE, placeholders));
        });
  }

  private void notifyReporter(Report report, String key, Map<String, String> placeholders) {

    if (!plugin.config().notifications().reporterEnabled()) {

      return;
    }

    Player reporter = Bukkit.getPlayer(report.reporterId());

    if (reporter == null) {

      // In network mode an offline-to-this-node reporter may be online on another backend (or
      // later join any backend); prefer the acknowledged cluster-wide notice queue.
      if (plugin.network() != null
          && plugin.network().enqueueCrossServerNotice(report.reporterId(), key, placeholders)) {
        return;
      }

      plugin.offlineNotices().enqueue(report, key, placeholders);

      return;
    }

    // The reporter's own language (resolved on join); falls back to the default for console-safe
    // senders or when detection is off/unsupported.
    playerMessage(reporter, plugin.messagesFor(reporter).prefixed(key, placeholders));
  }

  /**
   * Notifies the reported player (if online) that a report concerning them has been resolved;
   * the reporter's identity is never revealed. When the target is offline the notice is queued
   * and delivered on the next join, reusing the reporter offline-notice queue. Gated by
   * {@code notifications.reporter.notify-target-on-close} (default true).
   */
  private void notifyTarget(Report report, String key, Map<String, String> placeholders) {

    if (!plugin.config().notifications().notifyTargetOnClose()) {

      return;
    }

    java.util.UUID targetId = report.targetId();

    if (targetId == null || targetId.equals(new java.util.UUID(0L, 0L))) {

      return;
    }

    Player target = Bukkit.getPlayer(targetId);

    if (target == null) {

      if (plugin.network() != null
          && plugin.network().enqueueCrossServerNotice(targetId, key, placeholders)) {
        return;
      }

      plugin.offlineNotices().enqueueFor(targetId, report, key, placeholders);

      return;
    }

    playerMessage(target, plugin.messagesFor(target).prefixed(key, placeholders));
  }

  /** Extra alert for staff who explicitly follow the reported player. */
  public void onWatchedReport(Report report, java.util.Set<java.util.UUID> watcherIds) {

    if (report == null || watcherIds == null || watcherIds.isEmpty()) {

      return;
    }

    runSync(
        () -> {
          Messages messages = plugin.messages();

          Map<String, String> placeholders = placeholders(report);

          String message = messages.prefixed(MessageKeys.NOTIFY_STAFF_WATCHED, placeholders);

          for (java.util.UUID watcherId : watcherIds) {

            Player online = Bukkit.getPlayer(watcherId);

            if (online != null && online.hasPermission("reportdesk.admin")) {

              playerMessage(online, message);
            }
          }
        });
  }

  private void sendStaff(String message) {

    PluginConfig.Notifications settings = plugin.config().notifications();

    String permission = settings.staffPermission();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (!online.hasPermission(permission)) {

        continue;
      }

      playerMessage(online, message);
    }

    // The console sender is not an entity; it is safe on the global thread even under Folia.
    Bukkit.getConsoleSender().sendMessage(message);
  }

  private void playStaffSound(PluginConfig.Notifications settings) {

    if (!settings.staffSoundEnabled() || settings.staffSound().isBlank()) {

      return;
    }

    String sound = settings.staffSound();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (!online.hasPermission(settings.staffPermission())) {

        continue;
      }

      playSoundForPlayer(online, sound);
    }
  }

  /**
   * Sends a chat message to a specific player, region-aware. On Folia a chat message is an
   * entity operation that must run on the player's owning region, so the send is routed there; on
   * other cores it is a plain synchronous send. Safe to call from the global (or any) thread.
   */
  private void playerMessage(Player player, String message) {

    if (player == null) {

      return;
    }

    if (plugin.taskScheduler().isFolia()) {

      plugin
          .taskScheduler()
          .forPlayer(
              player.getUniqueId(),
              () -> {
                Player current = Bukkit.getPlayer(player.getUniqueId());

                if (current != null && current.isOnline()) {

                  current.sendMessage(message);
                }
              });

      return;
    }

    player.sendMessage(message);
  }

  /**
   * Plays a sound for a specific player, region-aware. On Folia the entity play is routed to the
   * player's owning region; on other cores it is a plain synchronous play.
   */
  private void playSoundForPlayer(Player player, String sound) {

    if (player == null) {

      return;
    }

    if (plugin.taskScheduler().isFolia()) {

      plugin
          .taskScheduler()
          .forPlayer(
              player.getUniqueId(),
              () -> {
                Player current = Bukkit.getPlayer(player.getUniqueId());

                if (current == null) {

                  return;
                }

                try {

                  current.playSound(current.getLocation(), sound, 0.8f, 1.2f);

                } catch (RuntimeException ignored) {

                  // Invalid sound configured; do not break notifications.
                }
              });

      return;
    }

    try {

      player.playSound(player.getLocation(), sound, 0.8f, 1.2f);

    } catch (RuntimeException ignored) {

      // Invalid sound configured; do not break notifications.
    }
  }

  public Map<String, String> placeholders(Report report) {

    Messages messages = plugin.messages();

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("id", String.valueOf(report.id()));

    placeholders.put("target", report.targetName());

    placeholders.put("reporter", report.reporterName());

    placeholders.put("category", plugin.categoryDisplay(report.category()));

    placeholders.put("status", messages.plain(statusKey(report.status())));

    placeholders.put(
        "verdict",
        report.verdict().isBlank()
            ? messages.plain(MessageKeys.GENERAL_NONE)
            : messages.plain(verdictKey(report.verdict())));

    placeholders.put(
        "created", com.reportdesk.util.TimeText.absolute(report.createdAt(), messages));

    placeholders.put(
        "claimed",
        report.claimedByName().isBlank()
            ? messages.plain(MessageKeys.GENERAL_NONE)
            : report.claimedByName());

    placeholders.put(
        "closed",
        report.closedByName().isBlank()
            ? messages.plain(MessageKeys.GENERAL_NONE)
            : report.closedByName());

    placeholders.put(
        "detail",
        report.detail().isBlank() ? messages.plain(MessageKeys.GENERAL_NONE) : report.detail());

    placeholders.put("priority", messages.plain(priorityKey(report.priority())));

    placeholders.put(
        "sla",
        report.slaDueAt() <= 0
            ? messages.plain(MessageKeys.GENERAL_SLA_NONE)
            : TimeText.absolute(report.slaDueAt(), messages));

    placeholders.put(
        "overdue",
        messages.plain(
            report.isOverdue(System.currentTimeMillis())
                ? MessageKeys.GENERAL_YES
                : MessageKeys.GENERAL_NO));

    placeholders.put("replies", String.valueOf(report.replies().size()));

    placeholders.put("unread", String.valueOf(report.unreadReplies()));

    placeholders.put("server", report.server());

    placeholders.put(
        "target_server",
        report.targetServer().isBlank() ? report.server() : report.targetServer());

    return placeholders;
  }

  public static String statusKey(com.reportdesk.core.ReportStatus status) {

    return switch (status) {
      case OPEN -> MessageKeys.STATUS_OPEN;

      case CLAIMED -> MessageKeys.STATUS_CLAIMED;

      case RESOLVED -> MessageKeys.STATUS_RESOLVED;

      case REJECTED -> MessageKeys.STATUS_REJECTED;

      case DUPLICATE -> MessageKeys.STATUS_DUPLICATE;

      case AUTO_CLOSED -> MessageKeys.STATUS_AUTO_CLOSED;
    };
  }

  public static String priorityKey(ReportPriority priority) {

    if (priority == null) {

      return MessageKeys.PRIORITY_NORMAL;
    }

    return switch (priority) {
      case LOW -> MessageKeys.PRIORITY_LOW;

      case HIGH -> MessageKeys.PRIORITY_HIGH;

      case URGENT -> MessageKeys.PRIORITY_URGENT;

      default -> MessageKeys.PRIORITY_NORMAL;
    };
  }

  public static String verdictKey(String verdict) {

    if (verdict == null || verdict.isBlank()) {

      return MessageKeys.GENERAL_NONE;
    }

    return switch (verdict.toUpperCase(java.util.Locale.ROOT)) {
      case "RESOLVED" -> MessageKeys.VERDICT_RESOLVED;

      case "REJECTED" -> MessageKeys.VERDICT_REJECTED;

      case "DUPLICATE" -> MessageKeys.VERDICT_DUPLICATE;

      case "INSUFFICIENT" -> MessageKeys.VERDICT_INSUFFICIENT;

      case "AUTO_CLOSED" -> MessageKeys.VERDICT_AUTO_CLOSED;

      default -> MessageKeys.GENERAL_NONE;
    };
  }

  private void runSync(Runnable action) {

    if (com.reportdesk.util.PrimaryThread.isPrimaryThread()) {

      action.run();

    } else {

      Bukkit.getScheduler().runTask(plugin, action);
    }
  }
}
