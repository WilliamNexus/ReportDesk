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

import com.google.gson.JsonObject;
import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Report;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.network.NetworkCodec;
import com.reportdesk.network.NetworkEnvelope;
import com.reportdesk.network.NetworkIdGenerator;
import com.reportdesk.network.NetworkJournal;
import com.reportdesk.network.NetworkMerger;
import com.reportdesk.network.NetworkProtocol;
import com.reportdesk.network.PunishmentReceipts;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * Cross-server (群组服) orchestration layer. Disabled by default ({@code network.enabled=false}).
 *
 * <p>Threading &amp; IO contract:
 * <ul>
 *   <li>Every disk read/write goes through {@link NetworkJournal}'s dedicated background executor;
 *       local report persistence uses {@link com.reportdesk.storage.FileStorage}'s executor.
 *   <li>Polling runs on a Bukkit async timer plus live {@code SYNC_PING} wake-ups from peers.
 *       Repository merges happen off the main thread using thread-safe structures; player messages,
 *       teleports and punishment command dispatches are scheduled onto the main/entity schedulers.
 *   <li>Remote-applied reports are persisted via {@code storage().saveReport(...)} directly, never
 *       through {@code plugin.persistReport(...)}, so a merge never re-publishes itself.
 * </ul>
 */
public final class NetworkService {

  private final ReportDeskPlugin plugin;

  private volatile PluginConfig.Network cfg;
  private volatile boolean active;
  private volatile NetworkJournal journal;
  private volatile NetworkMerger merger;
  private volatile NetworkIdGenerator idGenerator;
  private volatile NetworkMessagingBridge messaging;
  private volatile NetworkMerger.BoundedIds liveMessageIds =
      new NetworkMerger.BoundedIds(PluginConfig.Network.defaults().maxDedupEntries());
  private volatile PunishmentReceipts punishReceipts;
  private volatile Path punishReceiptFile;
  private volatile CompletableFuture<Void> punishReceiptsReady =
      CompletableFuture.completedFuture(null);

  private BukkitTask pollTask;
  private BukkitTask heartbeatTask;

  private final AtomicBoolean pollInFlight = new AtomicBoolean();
  private final AtomicLong lastSyncAt = new AtomicLong(0L);
  private final AtomicLong appliedRemoteUpserts = new AtomicLong(0L);
  private final Set<String> noticeInFlight = ConcurrentHashMap.newKeySet();

  public NetworkService(ReportDeskPlugin plugin) {
    this.plugin = plugin;
    PluginConfig.Network initial =
        plugin.config() != null ? plugin.config().network() : PluginConfig.Network.defaults();
    this.cfg = initial == null ? PluginConfig.Network.defaults() : initial;
  }

  // ---------------------------------------------------------------------
  // Lifecycle
  // ---------------------------------------------------------------------

  /**
   * Applies a new {@code network} configuration. Must be called on the server main thread (plugin
   * enable/reload/config editor) so Bukkit channel and task registration stays thread-safe. Does no
   * blocking file IO on the calling thread.
   */
  public synchronized void reconfigure(PluginConfig.Network updated) {
    stopRuntime(false);
    this.cfg = updated == null ? PluginConfig.Network.defaults() : updated;
    if (!cfg.enabled()) {
      active = false;
      return;
    }
    try {
      startRuntime();
    } catch (RuntimeException exception) {
      plugin.warning("[network] could not start network mode: " + exception.getMessage());
      stopRuntime(false);
      active = false;
    }
  }

  /** Called on plugin disable; drains queued journal appends before storage shuts down. */
  public synchronized void shutdown() {
    stopRuntime(true);
    active = false;
  }

  private void startRuntime() {
    Path raw = Path.of(cfg.sharedDirectory());
    Path shared =
        raw.isAbsolute()
            ? raw.normalize()
            : plugin.getDataFolder().toPath().resolve(raw).normalize();

    NetworkJournal newJournal =
        new NetworkJournal(
            shared,
            cfg,
            plugin::warning,
            System::currentTimeMillis,
            plugin.config().storage().shutdownTimeoutSeconds());
    NetworkMerger newMerger =
        new NetworkMerger(
            cfg, newJournal.nodeId(), plugin.config().audit().detailMaxChars());

    journal = newJournal;
    merger = newMerger;
    idGenerator = new NetworkIdGenerator(cfg.nodeId());
    liveMessageIds = new NetworkMerger.BoundedIds(cfg.maxDedupEntries());
    plugin.repository().setIdSupplier(() -> idGenerator.nextId(plugin.repository()));

    Path receiptFile = plugin.getDataFolder().toPath().resolve("network-punish-receipts.log");
    PunishmentReceipts receipts =
        new PunishmentReceipts(cfg.maxDedupEntries(), cfg.punishRetentionSeconds() * 1_000L);
    punishReceipts = receipts;
    punishReceiptFile = receiptFile;
    punishReceiptsReady =
        newJournal
            .submitIo(
                () -> {
                  receipts.loadFrom(receiptFile, System.currentTimeMillis());
                  return (Void) null;
                })
            .exceptionally(error -> (Void) null);

    if (cfg.pluginMessaging() || cfg.crossServerTeleport()) {
      NetworkMessagingBridge bridge = new NetworkMessagingBridge(plugin, this);
      bridge.register(cfg.pluginMessaging());
      messaging = bridge;
    }

    active = true;

    long pollTicks = Math.max(20L, cfg.syncIntervalSeconds() * 20L);
    pollTask =
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::requestPoll, pollTicks, pollTicks);

    long heartbeatTicks = Math.max(20L, cfg.heartbeatIntervalSeconds() * 20L);
    heartbeatTask =
        Bukkit.getScheduler()
            .runTaskTimerAsynchronously(plugin, this::scheduleJournalHeartbeat, heartbeatTicks, heartbeatTicks);

    // Initial heartbeats and sync happen after the current tick without blocking startup.
    plugin.taskScheduler().mainTask(() -> {
      if (!active) {
        return;
      }
      writeJournalHeartbeat();
      punishReceiptsReady.thenRun(this::requestPoll);
    });
  }

  private void stopRuntime(boolean awaitJournalDrain) {
    active = false;
    punishReceiptsReady = CompletableFuture.completedFuture(null);
    punishReceipts = null;
    punishReceiptFile = null;
    if (pollTask != null) {
      pollTask.cancel();
      pollTask = null;
    }
    if (heartbeatTask != null) {
      heartbeatTask.cancel();
      heartbeatTask = null;
    }
    if (plugin.repository() != null) {
      plugin.repository().setIdSupplier(null);
    }
    if (messaging != null) {
      messaging.unregister();
      messaging = null;
    }
    NetworkJournal oldJournal = journal;
    journal = null;
    merger = null;
    idGenerator = null;
    noticeInFlight.clear();
    if (oldJournal != null) {
      if (awaitJournalDrain) {
        oldJournal.shutdown();
      } else {
        // Drain already-queued writes off the main thread so reload never stalls on shared storage.
        CompletableFuture.runAsync(oldJournal::shutdown);
      }
    }
  }

  // ---------------------------------------------------------------------
  // Public state & helpers used by ReportService / commands / listeners
  // ---------------------------------------------------------------------

  public boolean active() {
    return active;
  }

  public PluginConfig.Network settings() {
    return cfg;
  }

  public String localNodeId() {
    NetworkJournal current = journal;
    return current != null ? current.nodeId() : NetworkProtocol.normalizeNodeId(cfg.nodeId());
  }

  public Path sharedDirectory() {
    NetworkJournal current = journal;
    if (current != null) {
      return current.sharedDir();
    }
    Path raw = Path.of(cfg.sharedDirectory());
    return raw.isAbsolute()
        ? raw.normalize()
        : plugin.getDataFolder().toPath().resolve(raw).normalize();
  }

  public long lastSyncAt() {
    return lastSyncAt.get();
  }

  public long appliedRemoteUpserts() {
    return appliedRemoteUpserts.get();
  }

  public long rejectedSignatureCount() {
    NetworkJournal current = journal;
    return current == null ? 0L : current.rejectedSignatureCount();
  }

  public boolean messagingConnected() {
    NetworkMessagingBridge bridge = messaging;
    return active && cfg.pluginMessaging() && bridge != null && bridge.canSend();
  }

  public int activeRemoteNodeCount() {
    return activeRemoteNodes().size();
  }

  public List<NetworkMerger.NodeSummary> activeRemoteNodes() {
    NetworkMerger m = merger;
    return !active || m == null ? List.of() : m.activeRemoteNodes(System.currentTimeMillis());
  }

  public int remoteOnlineCount() {
    NetworkMerger m = merger;
    return !active || m == null ? 0 : m.remoteOnlineCount(System.currentTimeMillis());
  }

  public int pendingNoticeCount() {
    NetworkMerger m = merger;
    return !active || m == null ? 0 : m.pendingNoticeCount(System.currentTimeMillis());
  }

  public boolean crossServerOnlineCheckEnabled() {
    return active && cfg.crossServerOnlineCheck();
  }

  public NetworkMerger.NetworkPlayer findRemoteOnline(String playerName) {
    if (!active || merger == null) {
      return null;
    }
    return merger.findRemoteOnlineByName(playerName, System.currentTimeMillis()).orElse(null);
  }

  /** Maintenance gating: when network mode is off, maintenance always runs as before. */
  public boolean allowsMaintenance() {
    return !active || cfg.maintenanceAllowedOnThisNode();
  }

  // ---------------------------------------------------------------------
  // Local persistence hooks
  // ---------------------------------------------------------------------

  /**
   * Publishes a local report upsert to this node's journal once its local async save has been queued
   * to disk. No-op when network mode is disabled.
   */
  public void onLocalReportSaved(Report report, CompletableFuture<Void> persistedFuture) {
    if (!active || report == null) {
      return;
    }
    NetworkJournal current = journal;
    if (current == null) {
      return;
    }
    CompletableFuture<Void> ready =
        persistedFuture == null ? CompletableFuture.completedFuture(null) : persistedFuture;

    ready
        .thenCompose(
            ignored -> {
              if (!active || current != journal) {
                return CompletableFuture.completedFuture(null);
              }
              return current.append(
                  NetworkProtocol.TYPE_UPSERT,
                  () -> {
                    JsonObject payload = new JsonObject();
                    payload.addProperty(NetworkProtocol.FIELD_REPORT_ID, report.id());
                    payload.add(NetworkProtocol.FIELD_REPORT, NetworkCodec.GSON.toJsonTree(report));
                    return payload;
                  });
            })
        .whenComplete(
            (ok, error) -> {
              if (error != null) {
                plugin.warning("[network] failed to publish report #" + report.id() + ": "
                    + error.getMessage());
              } else if (active && current == journal) {
                notifyPeersNow();
              }
            });

    if (cfg.syncEvidence() && report.evidence().present()) {
      ready.thenCompose(ignored -> pushEvidence(current, report.id()))
          .whenComplete(
              (ok, error) -> {
                if (error != null) {
                  plugin.warning("[network] evidence publish failed for #" + report.id() + ": "
                      + error.getMessage());
                }
              });
    }
  }

  public void onLocalReportDeleted(long reportId, long deletedAt) {
    if (!active || reportId <= 0L) {
      return;
    }
    NetworkJournal current = journal;
    if (current == null) {
      return;
    }
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_ID, reportId);
    current.append(NetworkProtocol.TYPE_DELETE, payload)
        .whenComplete(
            (env, error) -> {
              if (error == null && active && current == journal) {
                notifyPeersNow();
              }
            });
  }

  // ---------------------------------------------------------------------
  // Cross-server online & player notices
  // ---------------------------------------------------------------------

  public boolean playerNoticesEnabled() {
    return active && cfg.playerNotices();
  }

  /**
   * Queues a player notification into the shared journal for delivery on whichever node currently
   * hosts that player (or when the player next joins any node). Returns true when queued.
   */
  public boolean enqueueCrossServerNotice(
      UUID targetUuid, String messageKey, Map<String, String> placeholders) {
    if (!playerNoticesEnabled()
        || targetUuid == null
        || messageKey == null
        || messageKey.isBlank()) {
      return false;
    }
    NetworkJournal current = journal;
    if (current == null) {
      return false;
    }
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_TO_UUID, targetUuid.toString());
    payload.addProperty(NetworkProtocol.FIELD_KEY, NetworkProtocol.clean(messageKey, 96));
    JsonObject ph = new JsonObject();
    if (placeholders != null) {
      for (Map.Entry<String, String> entry : placeholders.entrySet()) {
        if (entry.getKey() != null && entry.getValue() != null) {
          ph.addProperty(entry.getKey(), entry.getValue());
        }
      }
    }
    payload.add(NetworkProtocol.FIELD_PLACEHOLDERS, ph);
    current.append(NetworkProtocol.TYPE_NOTICE, payload)
        .whenComplete(
            (env, error) -> {
              if (error != null) {
                plugin.warning("[network] failed to queue cross-server notice: " + error.getMessage());
              } else if (active && current == journal) {
                notifyPeersNow();
              }
            });
    return true;
  }

  // ---------------------------------------------------------------------
  // Punishment routing (only local config templates ever execute)
  // ---------------------------------------------------------------------

  /**
   * Routes a punishment to another node when configured. Returns true only when the origin must
   * skip its normal local execution; when returning false the caller executes locally as usual.
   */
  public boolean routePunishment(Report report, Verdict verdict, String staffName) {
    if (!active || report == null || verdict == null) {
      return false;
    }
    String routing = cfg.punishRouting();
    if (PluginConfig.Network.PUNISH_LOCAL.equals(routing)) {
      return false;
    }
    if (PluginConfig.Network.PUNISH_ALL.equals(routing)) {
      // Broadcast to every other node (self origin ignores own PUNISH), then let the caller run
      // the normal local execution once with channels.
      publishPunish(report, verdict, staffName, "");
      return false;
    }
    // target-server routing: execute on the backend where the target is currently online.
    NetworkMerger.NetworkPlayer remote = findRemoteOnline(report.targetName());
    if (remote == null) {
      return false;
    }
    publishPunish(report, verdict, staffName, remote.nodeId());
    plugin.logSystem(
        "PUNISH_REMOTE",
        "network",
        report.id(),
        "routed to node " + remote.nodeId() + " (" + remote.displayName() + ")");
    return true;
  }

  private void publishPunish(Report report, Verdict verdict, String staffName, String targetNode) {
    NetworkJournal current = journal;
    if (current == null) {
      return;
    }
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_REPORT_ID, report.id());
    payload.addProperty(NetworkProtocol.FIELD_TARGET_NODE, targetNode == null ? "" : targetNode);
    payload.addProperty(NetworkProtocol.FIELD_VERDICT, verdict.name());
    payload.addProperty(NetworkProtocol.FIELD_STAFF, NetworkProtocol.clean(staffName, 64));
    payload.addProperty(NetworkProtocol.FIELD_CLOSED_AT, report.closedAt());
    current.append(NetworkProtocol.TYPE_PUNISH, payload)
        .whenComplete(
            (env, error) -> {
              if (error != null) {
                plugin.warning("[network] failed to publish punishment task: " + error.getMessage());
              } else if (active && current == journal) {
                notifyPeersNow();
              }
            });
  }

  // ---------------------------------------------------------------------
  // Cross-server teleport
  // ---------------------------------------------------------------------

  public boolean canCrossServerTeleport() {
    return active && cfg.crossServerTeleport();
  }

  /** Initiates a cross-server teleport: Connect staff via proxy + durable arrival request. */
  public void initiateCrossServerTeleport(
      Player staff, Report report, NetworkMerger.NetworkPlayer remote) {
    if (!active || staff == null || report == null || remote == null) {
      return;
    }
    NetworkJournal current = journal;
    if (current != null) {
      JsonObject payload = new JsonObject();
      payload.addProperty(NetworkProtocol.FIELD_TARGET_NODE, remote.nodeId());
      payload.addProperty(NetworkProtocol.FIELD_STAFF_UUID, staff.getUniqueId().toString());
      payload.addProperty(NetworkProtocol.FIELD_STAFF, NetworkProtocol.clean(staff.getName(), 64));
      payload.addProperty(NetworkProtocol.FIELD_TARGET_UUID, remote.uuid().toString());
      payload.addProperty(NetworkProtocol.FIELD_TARGET_NAME, NetworkProtocol.clean(remote.name(), 64));
      payload.addProperty(NetworkProtocol.FIELD_REPORT_ID, report.id());
      current.append(NetworkProtocol.TYPE_TP_REQUEST, payload)
          .whenComplete(
              (env, error) -> {
                if (error == null && active && current == journal) {
                  notifyPeersNow();
                }
              });
    }
    NetworkMessagingBridge bridge = messaging;
    if (bridge != null && bridge.canSend()) {
      bridge.connectPlayer(staff.getUniqueId(), remote.proxyServerName());
    }
    staff.sendMessage(
        plugin.messagesFor(staff).prefixed(
            MessageKeys.NETWORK_TELEPORT_CONNECTING,
            Map.of("server", remote.displayName(), "target", remote.name(), "proxy", remote.proxyServerName())));
    plugin.logStaff(
        "TELEPORT_CROSS",
        staff,
        report.id(),
        "switching to " + remote.nodeId() + " / " + remote.proxyServerName());
  }

  // ---------------------------------------------------------------------
  // Player session hooks (called from PlayerSessionListener)
  // ---------------------------------------------------------------------

  public void onPlayerJoin(Player player) {
    if (!active || player == null) {
      return;
    }
    // Deliver any pending cross-server notices/teleports already known on this node.
    drainLocalQueues();
    scheduleLiveHeartbeatSoon();
  }

  public void onPlayerQuit(Player player) {
    if (!active || player == null) {
      return;
    }
    scheduleLiveHeartbeatSoon();
  }

  private void scheduleLiveHeartbeatSoon() {
    if (!cfg.pluginMessaging() || messaging == null) {
      return;
    }
    plugin.taskScheduler().mainTask(() -> {
      if (active && messaging != null) {
        broadcastLiveHeartbeat();
      }
    });
  }

  // ---------------------------------------------------------------------
  // Polling & merging
  // ---------------------------------------------------------------------

  /** Coalesced asynchronous poll of the shared journal. Safe to call from any thread. */
  public void requestPoll() {
    if (!active || !pollInFlight.compareAndSet(false, true)) {
      return;
    }
    NetworkJournal current = journal;
    NetworkMerger currentMerger = merger;
    if (current == null || currentMerger == null) {
      pollInFlight.set(false);
      return;
    }
    current.poll()
        .whenComplete(
            (events, error) -> {
              try {
                if (!active || current != journal || currentMerger != merger) {
                  return;
                }
                if (error != null) {
                  plugin.warning("[network] journal poll failed: " + rootMessage(error));
                  return;
                }
                long now = System.currentTimeMillis();
                NetworkMerger.MergeOutcome outcome =
                    currentMerger.applyJournalEvents(events, plugin.repository(), now);
                lastSyncAt.set(now);
                handlePersistedMerge(current, outcome);
              } catch (RuntimeException exception) {
                plugin.warning("[network] merge failed: " + exception.getMessage());
              } finally {
                pollInFlight.set(false);
              }
            });
  }

  /** Persist merged reports/deletes asynchronously, then schedule Bukkit side effects on main. */
  private void handlePersistedMerge(
      NetworkJournal sourceJournal, NetworkMerger.MergeOutcome outcome) {
    if (!outcome.appliedReports().isEmpty() || !outcome.removedReportIds().isEmpty()) {
      appliedRemoteUpserts.addAndGet(outcome.appliedReports().size());
    }
    for (NetworkMerger.AppliedReport applied : outcome.appliedReports()) {
      Report report = applied.report();
      // Direct storage save (NOT plugin.persistReport) prevents re-publishing remote echoes.
      plugin.storage().saveReport(report);
      if (applied.newToThisNode()) {
        // First time this report is seen locally: include it in anti-spam state once.
        plugin.rateLimiter().seed(List.of(report));
      }
      if (cfg.syncEvidence() && report.evidence().present()) {
        pullEvidence(sourceJournal, report.id());
      }
    }
    for (Long removedId : outcome.removedReportIds()) {
      if (removedId != null) {
        plugin.storage().deleteReport(removedId);
      }
    }
    plugin.taskScheduler().mainTask(() -> handleMainThreadEffects(outcome));
  }

  private void handleMainThreadEffects(NetworkMerger.MergeOutcome outcome) {
    NetworkMerger m = merger;
    if (!active || m == null) {
      return;
    }

    if (cfg.staffNotifications() && plugin.config().notifications().staffEnabled()) {
      for (NetworkMerger.AppliedReport applied : outcome.appliedReports()) {
        Report report = applied.report();
        if (applied.newToThisNode() && report != null && report.isOpen()) {
          String text =
              plugin.messages().prefixed(
                  MessageKeys.NOTIFY_STAFF_NEW, plugin.notification().placeholders(report));
          plugin.notification().staffAlert(text);
        }
      }
    }

    if (!outcome.punishEvents().isEmpty()) {
      for (NetworkEnvelope env : outcome.punishEvents()) {
        executeRemotePunishment(env);
      }
    }

    drainLocalQueues();
  }

  private void executeRemotePunishment(NetworkEnvelope env) {
    final long reportId;
    final Verdict verdict;
    final String staffName;
    try {
      JsonObject payload = env.payload();
      if (!payload.has(NetworkProtocol.FIELD_REPORT_ID) || !payload.has(NetworkProtocol.FIELD_VERDICT)) {
        return;
      }
      reportId = payload.get(NetworkProtocol.FIELD_REPORT_ID).getAsLong();
      verdict =
          Verdict.valueOf(
              NetworkProtocol.clean(payload.get(NetworkProtocol.FIELD_VERDICT).getAsString(), 32));
      staffName =
          payload.has(NetworkProtocol.FIELD_STAFF)
              ? payload.get(NetworkProtocol.FIELD_STAFF).getAsString()
              : "remote";
    } catch (RuntimeException exception) {
      plugin.warning("[network] skipped invalid remote punishment envelope: " + exception.getMessage());
      return;
    }

    NetworkJournal current = journal;
    PunishmentReceipts receipts = punishReceipts;
    Path file = punishReceiptFile;
    if (current == null || receipts == null || file == null) {
      return;
    }
    long now = System.currentTimeMillis();
    if (receipts.hasHandled(env.id(), now)) {
      return;
    }

    // Persist the idempotency receipt off-thread BEFORE executing local punishment templates so a
    // node restart within punish-retention-seconds cannot replay an already-executed punishment.
    punishReceiptsReady
        .thenCompose(
            ignored ->
                current.submitIo(
                    () -> {
                      try {
                        return receipts.claimAndPersist(file, env.id(), System.currentTimeMillis());
                      } catch (IOException exception) {
                        throw new java.util.concurrent.CompletionException(exception);
                      }
                    }))
        .thenAccept(
            claimed -> {
              if (!claimed || !active || current != journal) {
                return;
              }
              plugin.taskScheduler().mainTask(
                  () -> {
                    if (!active) {
                      return;
                    }
                    Report report = plugin.repository().get(reportId).orElse(null);
                    if (report == null) {
                      return;
                    }
                    plugin.punishment().applyRemote(report, verdict, staffName);
                  });
            })
        .exceptionally(
            error -> {
              plugin.warning("[network] failed to persist punishment receipt: " + rootMessage(error));
              return null;
            });
  }

  /** Main-thread delivery of pending cross-server notices and cross-server teleports. */
  private void drainLocalQueues() {
    NetworkMerger m = merger;
    if (!active || m == null) {
      return;
    }
    long now = System.currentTimeMillis();

    if (playerNoticesEnabled()) {
      for (Player online : Bukkit.getOnlinePlayers()) {
        for (NetworkMerger.PendingNotice notice : m.pendingNoticesFor(online.getUniqueId(), now)) {
          deliverNoticeAsync(m, notice);
        }
      }
    }

    if (canCrossServerTeleport()) {
      for (NetworkMerger.TeleportTask task : m.pendingTeleports(now)) {
        Player staff = Bukkit.getPlayer(task.staffUuid());
        if (staff == null || !staff.isOnline()) {
          continue;
        }
        if (!staff.hasPermission("reportdesk.admin")) {
          m.completeTeleport(task.eventId());
          continue;
        }
        Player target =
            task.targetUuid() != null ? Bukkit.getPlayer(task.targetUuid()) : null;
        if (target == null && !task.targetName().isBlank()) {
          target = Bukkit.getPlayerExact(task.targetName());
        }
        if (target == null || !target.isOnline()) {
          continue;
        }
        // Remove from pending synchronously before scheduling so no other sweep duplicates it.
        m.completeTeleport(task.eventId());
        scheduleCrossServerTeleportMove(task.eventId(), staff, target, task.reportId());
      }
    }
  }

  private void deliverNoticeAsync(NetworkMerger m, NetworkMerger.PendingNotice notice) {
    if (!noticeInFlight.add(notice.eventId())) {
      return;
    }
    UUID targetUuid = notice.targetUuid();
    plugin.taskScheduler().forPlayer(
        targetUuid,
        () -> {
          try {
            Player target = Bukkit.getPlayer(targetUuid);
            if (target != null && target.isOnline()) {
              target.sendMessage(
                  plugin.messagesFor(target).prefixed(notice.messageKey(), notice.placeholders()));
              m.completeNotice(notice.eventId());
              NetworkJournal current = journal;
              if (current != null) {
                JsonObject ack = new JsonObject();
                ack.addProperty(NetworkProtocol.FIELD_REF_ID, notice.eventId());
                current.append(NetworkProtocol.TYPE_ACK, ack);
              }
            }
          } finally {
            noticeInFlight.remove(notice.eventId());
          }
        });
  }

  private void scheduleCrossServerTeleportMove(
      String eventId, Player staff, Player target, long reportId) {
    UUID staffId = staff.getUniqueId();
    UUID targetId = target.getUniqueId();
    plugin.taskScheduler().forPlayer(
        targetId,
        () -> {
          Player currentTarget = Bukkit.getPlayer(targetId);
          if (currentTarget == null || !currentTarget.isOnline()) {
            return;
          }
          org.bukkit.Location location = currentTarget.getLocation();
          String targetName = currentTarget.getName();
          plugin.taskScheduler().forPlayer(
              staffId,
              () -> {
                Player currentStaff = Bukkit.getPlayer(staffId);
                if (currentStaff == null || !currentStaff.isOnline()) {
                  return;
                }
                currentStaff.teleport(location);
                currentStaff.sendMessage(
                    plugin.messagesFor(currentStaff)
                        .prefixed(MessageKeys.ADMIN_TELEPORTED, Map.of("target", targetName)));
                plugin.logStaff("TELEPORT", currentStaff, reportId, "cross-server target=" + targetName);
              });
        });
  }

  // ---------------------------------------------------------------------
  // Evidence synchronization (background journal executor only)
  // ---------------------------------------------------------------------

  private CompletableFuture<Boolean> pushEvidence(NetworkJournal sourceJournal, long reportId) {
    return sourceJournal.submitIo(
        () -> {
          try {
            Path local = plugin.storage().evidenceFilePath(reportId);
            if (!Files.isRegularFile(local)) {
              return Boolean.FALSE;
            }
            Path sharedDir = sourceJournal.sharedEvidenceDirectory();
            Files.createDirectories(sharedDir);
            Path target = sharedDir.resolve(local.getFileName().toString());
            Path tmp =
                target.resolveSibling(target.getFileName() + "." + sourceJournal.nodeId() + ".tmp");
            Files.copy(local, tmp, StandardCopyOption.REPLACE_EXISTING);
            moveAtomically(tmp, target);
            return Boolean.TRUE;
          } catch (IOException exception) {
            plugin.warning("[network] evidence copy to shared dir failed for #" + reportId + ": "
                + exception.getMessage());
            return Boolean.FALSE;
          }
        });
  }

  private void pullEvidence(NetworkJournal sourceJournal, long reportId) {
    sourceJournal.submitIo(
        () -> {
          try {
            Path local = plugin.storage().evidenceFilePath(reportId);
            if (Files.isRegularFile(local)) {
              return Boolean.TRUE;
            }
            Path shared = sourceJournal.sharedEvidenceDirectory().resolve("evidence-" + reportId + ".json");
            if (!Files.isRegularFile(shared)) {
              return Boolean.FALSE;
            }
            Files.createDirectories(local.getParent());
            Path tmp = local.resolveSibling(local.getFileName() + "." + sourceJournal.nodeId() + ".tmp");
            Files.copy(shared, tmp, StandardCopyOption.REPLACE_EXISTING);
            moveAtomically(tmp, local);
            return Boolean.TRUE;
          } catch (IOException exception) {
            plugin.warning("[network] evidence pull from shared dir failed for #" + reportId + ": "
                + exception.getMessage());
            return Boolean.FALSE;
          }
        });
  }

  private static void moveAtomically(Path source, Path target) throws IOException {
    try {
      Files.move(
          source,
          target,
          StandardCopyOption.REPLACE_EXISTING,
          StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException exception) {
      Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  // ---------------------------------------------------------------------
  // Heartbeats
  // ---------------------------------------------------------------------

  private void scheduleJournalHeartbeat() {
    if (!active) {
      return;
    }
    // Gather online player names/UUIDs on the main thread, then hand an immutable snapshot
    // to the background journal executor.
    plugin.taskScheduler().mainTask(this::writeJournalHeartbeat);
  }

  private void writeJournalHeartbeat() {
    NetworkJournal current = journal;
    if (!active || current == null) {
      return;
    }
    Map<UUID, String> players = new LinkedHashMap<>();
    for (Player online : Bukkit.getOnlinePlayers()) {
      players.put(online.getUniqueId(), online.getName());
    }
    String proxy = cfg.proxyServerName();
    String display = plugin.config().serverName();
    JsonObject payload = NetworkMerger.heartbeatPayload(proxy, display, players);
    current.append(NetworkProtocol.TYPE_HEARTBEAT, payload);
    if (cfg.pluginMessaging() && messaging != null) {
      messaging.broadcastInner(NetworkProtocol.TYPE_HEARTBEAT, payload, NetworkProtocol.FORWARD_ALL);
    }
  }

  private void broadcastLiveHeartbeat() {
    NetworkMessagingBridge bridge = messaging;
    if (!active || bridge == null || !cfg.pluginMessaging()) {
      return;
    }
    Map<UUID, String> players = new LinkedHashMap<>();
    for (Player online : Bukkit.getOnlinePlayers()) {
      players.put(online.getUniqueId(), online.getName());
    }
    bridge.broadcastInner(
        NetworkProtocol.TYPE_HEARTBEAT,
        NetworkMerger.heartbeatPayload(cfg.proxyServerName(), plugin.config().serverName(), players),
        NetworkProtocol.FORWARD_ALL);
  }

  private void notifyPeersNow() {
    NetworkMessagingBridge bridge = messaging;
    if (active && cfg.pluginMessaging() && bridge != null) {
      bridge.broadcastInner(
          NetworkProtocol.TYPE_SYNC_PING, new JsonObject(), NetworkProtocol.FORWARD_ALL);
    }
  }

  // ---------------------------------------------------------------------
  // Package-private accessors for NetworkMessagingBridge
  // ---------------------------------------------------------------------

  boolean activeForLiveMessages() {
    return active && cfg.pluginMessaging() && messaging != null;
  }

  NetworkMerger mergerInstance() {
    return merger;
  }

  boolean acceptLiveMessageId(String envelopeId) {
    return liveMessageIds.addIfAbsent(envelopeId);
  }

  private static String rootMessage(Throwable throwable) {
    Throwable current = throwable;
    while (current.getCause() != null && current.getCause() != current) {
      current = current.getCause();
    }
    return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
  }

  /** Snapshot of pending teleport tasks (used for diagnostics). */
  public List<NetworkMerger.TeleportTask> pendingTeleportsSnapshot() {
    NetworkMerger m = merger;
    return !active || m == null ? List.of() : new ArrayList<>(m.pendingTeleports(System.currentTimeMillis()));
  }
}
