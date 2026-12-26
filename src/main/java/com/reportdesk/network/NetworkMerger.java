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

package com.reportdesk.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Pure, Bukkit-free merge engine for cross-server synchronization.
 *
 * <p>All public methods are {@code synchronized}; they only touch in-memory maps and the
 * thread-safe {@link ReportRepository}. Persistence of applied changes is left to the caller's
 * async storage layer so the main thread never blocks on IO.
 */
public final class NetworkMerger {

  public record NetworkPlayer(
      UUID uuid,
      String name,
      String nodeId,
      String proxyServerName,
      String displayName,
      long lastHeartbeatAt) {}

  public record NodeSummary(
      String nodeId,
      String proxyServerName,
      String displayName,
      long lastHeartbeatAt,
      int onlineCount) {}

  public record AppliedReport(Report report, boolean newToThisNode) {}

  public record PendingNotice(
      String eventId,
      UUID targetUuid,
      String messageKey,
      Map<String, String> placeholders,
      long createdAt,
      long expiresAt) {}

  public record TeleportTask(
      String eventId,
      UUID staffUuid,
      String staffName,
      UUID targetUuid,
      String targetName,
      long reportId,
      long expiresAt) {}

  public record MergeOutcome(
      List<AppliedReport> appliedReports,
      List<Long> removedReportIds,
      List<NetworkEnvelope> punishEvents,
      int upsertCandidatesSeen) {

    static MergeOutcome empty() {
      return new MergeOutcome(List.of(), List.of(), List.of(), 0);
    }
  }

  private record NodePresence(
      String nodeId,
      String proxyServerName,
      String displayName,
      long lastHeartbeatAt,
      Map<UUID, String> playersByUuid) {}

  /** Bounded insertion-order set used to deduplicate handled envelopes without unbounded growth. */
  public static final class BoundedIds {
    private final int maxSize;
    private final LinkedHashMap<String, Boolean> map = new LinkedHashMap<>();

    public BoundedIds(int maxSize) {
      this.maxSize = Math.max(64, maxSize);
    }

    public synchronized boolean addIfAbsent(String key) {
      if (key == null || key.isBlank() || map.containsKey(key)) {
        return false;
      }
      map.put(key, Boolean.TRUE);
      while (map.size() > maxSize) {
        var iterator = map.keySet().iterator();
        iterator.next();
        iterator.remove();
      }
      return true;
    }

    boolean contains(String key) {
      return map.containsKey(key);
    }

    int size() {
      return map.size();
    }
  }

  private final PluginConfig.Network settings;
  private final String localNodeId;
  private final int maxNoticePlaceholderChars;

  private final Map<String, NodePresence> nodes = new TreeMap<>();
  private final Map<Long, Long> tombstones = new HashMap<>();
  private final Map<Long, String> winningOriginByReport = new HashMap<>();
  private final Map<String, PendingNotice> pendingNotices = new LinkedHashMap<>();
  private final Map<String, TeleportTask> pendingTeleports = new LinkedHashMap<>();
  private final BoundedIds handledNoticeIds;
  private final BoundedIds handledPunishIds;
  private final BoundedIds handledTeleportIds;

  public NetworkMerger(
      PluginConfig.Network settings, String localNodeId, int maxNoticePlaceholderChars) {
    this.settings = settings;
    this.localNodeId = NetworkProtocol.normalizeNodeId(localNodeId);
    this.maxNoticePlaceholderChars = Math.max(64, maxNoticePlaceholderChars);
    this.handledNoticeIds = new BoundedIds(settings.maxDedupEntries());
    this.handledPunishIds = new BoundedIds(settings.maxDedupEntries());
    this.handledTeleportIds = new BoundedIds(settings.maxDedupEntries());
  }

  /**
   * Applies verified peer journal envelopes into in-memory state and {@code repository}, returning
   * the concrete changes that still need local async persistence and notifications.
   */
  public synchronized MergeOutcome applyJournalEvents(
      List<NetworkEnvelope> events, ReportRepository repository, long now) {
    prune(now);
    if (events == null || events.isEmpty()) {
      return MergeOutcome.empty();
    }

    Map<Long, AppliedReport> upsertAccumulator = new LinkedHashMap<>();
    Map<Long, Long> removedAccumulator = new LinkedHashMap<>();
    List<NetworkEnvelope> punishments = new ArrayList<>();
    int upsertSeen = 0;

    for (NetworkEnvelope env : events) {
      if (env == null || env.origin().isBlank()) {
        continue;
      }
      String origin = NetworkProtocol.normalizeNodeId(env.origin());
      boolean isSelf = origin.equals(localNodeId);
      if (isSelf
          && !NetworkProtocol.TYPE_NOTICE.equals(env.type())
          && !NetworkProtocol.TYPE_ACK.equals(env.type())) {
        // Never merge our own state/punishment echoes; own NOTICE/ACK are needed so an
        // offline notice created here is also delivered when the player later rejoins here.
        continue;
      }
      switch (env.type()) {
        case NetworkProtocol.TYPE_UPSERT -> {
          upsertSeen++;
          Report incoming = readReport(env);
          if (incoming == null || incoming.id() <= 0) {
            continue;
          }
          Long tombstoneAt = tombstones.get(incoming.id());
          if (tombstoneAt != null) {
            // Ids are never reused; a tombstoned id must never be resurrected.
            if (repository.remove(incoming.id())) {
              removedAccumulator.put(incoming.id(), incoming.id());
            }
            continue;
          }
          Optional<Report> localOpt = repository.get(incoming.id());
          boolean shouldApply = false;
          boolean newLocally = localOpt.isEmpty();
          if (localOpt.isEmpty()) {
            shouldApply = true;
          } else {
            Report local = localOpt.get();
            if (incoming.updatedAt() > local.updatedAt()) {
              shouldApply = true;
            } else if (incoming.updatedAt() == local.updatedAt()) {
              String previousWinner =
                  winningOriginByReport.getOrDefault(incoming.id(), localNodeId);
              if (origin.compareTo(previousWinner) > 0) {
                shouldApply = true;
              }
            }
          }
          if (shouldApply) {
            repository.put(incoming);
            winningOriginByReport.put(incoming.id(), origin);
            AppliedReport previous = upsertAccumulator.get(incoming.id());
            boolean originallyNew = previous == null ? newLocally : previous.newToThisNode();
            upsertAccumulator.put(incoming.id(), new AppliedReport(incoming, originallyNew));
            removedAccumulator.remove(incoming.id());
          }
        }
        case NetworkProtocol.TYPE_DELETE -> {
          long id = numberField(env.payload(), NetworkProtocol.FIELD_ID, -1L);
          if (id <= 0L) {
            id = numberField(env.payload(), NetworkProtocol.FIELD_REPORT_ID, -1L);
          }
          if (id <= 0L) {
            continue;
          }
          tombstones.merge(id, env.at(), Math::max);
          winningOriginByReport.remove(id);
          upsertAccumulator.remove(id);
          if (repository.remove(id)) {
            removedAccumulator.put(id, id);
          }
        }
        case NetworkProtocol.TYPE_HEARTBEAT -> {
          JsonObject payload = env.payload();
          String proxy = stringField(payload, NetworkProtocol.FIELD_PROXY, 64);
          String display = stringField(payload, NetworkProtocol.FIELD_DISPLAY, 64);
          JsonArray players = payload.has(NetworkProtocol.FIELD_PLAYERS)
                  && payload.get(NetworkProtocol.FIELD_PLAYERS).isJsonArray()
              ? payload.getAsJsonArray(NetworkProtocol.FIELD_PLAYERS)
              : new JsonArray();
          mergeHeartbeat(origin, proxy, display, players, now);
        }
        case NetworkProtocol.TYPE_NOTICE -> acceptNotice(env, now);
        case NetworkProtocol.TYPE_ACK -> {
          String refId = stringField(env.payload(), NetworkProtocol.FIELD_REF_ID, 64);
          if (!refId.isEmpty()) {
            pendingNotices.remove(refId);
            handledNoticeIds.addIfAbsent(refId);
          }
        }
        case NetworkProtocol.TYPE_PUNISH -> {
          String targetNode =
              stringField(env.payload(), NetworkProtocol.FIELD_TARGET_NODE, 32)
                  .toLowerCase(Locale.ROOT);
          if (!targetNode.isEmpty() && !targetNode.equals(localNodeId)) {
            continue;
          }
          if (now - env.at() >= settings.punishRetentionSeconds() * 1_000L
              || env.at() > now + settings.clockSkewSeconds() * 1_000L) {
            continue;
          }
          if (handledPunishIds.addIfAbsent(env.id())) {
            punishments.add(env);
          }
        }
        case NetworkProtocol.TYPE_TP_REQUEST -> {
          acceptTeleportRequest(env, now);
        }
        default -> {
          // Unknown future event type or PING: safely ignored by older readers.
        }
      }
    }

    return new MergeOutcome(
        List.copyOf(upsertAccumulator.values()),
        new ArrayList<>(removedAccumulator.values()),
        List.copyOf(punishments),
        upsertSeen);
  }

  /** Merges a presence heartbeat (from journal or live plugin message). */
  public synchronized void mergeHeartbeat(
      String originNode,
      String proxyServerName,
      String displayName,
      JsonArray players,
      long now) {
    String origin = NetworkProtocol.normalizeNodeId(originNode);
    Map<UUID, String> playersByUuid = new LinkedHashMap<>();
    if (players != null) {
      for (JsonElement element : players) {
        if (element == null || !element.isJsonObject()) {
          continue;
        }
        JsonObject obj = element.getAsJsonObject();
        String name = stringField(obj, NetworkProtocol.FIELD_PLAYER_NAME, 64);
        UUID uuid = NetworkProtocol.parseUuid(stringField(obj, NetworkProtocol.FIELD_PLAYER_UUID, 64));
        if (!name.isEmpty() && uuid != null) {
          playersByUuid.put(uuid, name);
        }
      }
    }
    String proxy =
        proxyServerName == null || proxyServerName.isBlank()
            ? origin
            : NetworkProtocol.clean(proxyServerName, 64);
    String display =
        displayName == null || displayName.isBlank()
            ? proxy
            : NetworkProtocol.clean(displayName, 64);
    nodes.put(origin, new NodePresence(origin, proxy, display, now, playersByUuid));
  }

  /** Removes local node presence cache (on shutdown/reconfigure); main repository is untouched. */
  public synchronized void clearRuntimeState() {
    nodes.clear();
    tombstones.clear();
    winningOriginByReport.clear();
    pendingNotices.clear();
    pendingTeleports.clear();
  }

  public synchronized Optional<NetworkPlayer> findRemoteOnlineByName(String playerName, long now) {
    if (playerName == null || playerName.isBlank()) {
      return Optional.empty();
    }
    String wanted = playerName.trim().toLowerCase(Locale.ROOT);
    long maxAgeMs = settings.nodeOfflineSeconds() * 1_000L;
    for (NodePresence node : nodes.values()) {
      if (node.nodeId().equals(localNodeId) || now - node.lastHeartbeatAt() > maxAgeMs) {
        continue;
      }
      for (Map.Entry<UUID, String> entry : node.playersByUuid().entrySet()) {
        if (entry.getValue().equalsIgnoreCase(wanted)) {
          return Optional.of(toPlayer(node, entry.getKey(), entry.getValue()));
        }
      }
    }
    return Optional.empty();
  }

  public synchronized Optional<NetworkPlayer> findRemoteOnlineByUuid(UUID playerId, long now) {
    if (playerId == null) {
      return Optional.empty();
    }
    long maxAgeMs = settings.nodeOfflineSeconds() * 1_000L;
    for (NodePresence node : nodes.values()) {
      if (node.nodeId().equals(localNodeId) || now - node.lastHeartbeatAt() > maxAgeMs) {
        continue;
      }
      String name = node.playersByUuid().get(playerId);
      if (name != null) {
        return Optional.of(toPlayer(node, playerId, name));
      }
    }
    return Optional.empty();
  }

  /** Active remote backend nodes (heartbeat within {@code node-offline-seconds}), sorted by nodeId. */
  public synchronized List<NodeSummary> activeRemoteNodes(long now) {
    long maxAgeMs = settings.nodeOfflineSeconds() * 1_000L;
    List<NodeSummary> summaries = new ArrayList<>();
    for (NodePresence node : nodes.values()) {
      if (node.nodeId().equals(localNodeId) || now - node.lastHeartbeatAt() > maxAgeMs) {
        continue;
      }
      summaries.add(
          new NodeSummary(
              node.nodeId(),
              node.proxyServerName(),
              node.displayName(),
              node.lastHeartbeatAt(),
              node.playersByUuid().size()));
    }
    return List.copyOf(summaries);
  }

  /** Distinct UUIDs online on active remote nodes (excludes this node). */
  public synchronized int remoteOnlineCount(long now) {
    long maxAgeMs = settings.nodeOfflineSeconds() * 1_000L;
    java.util.Set<UUID> seen = new java.util.HashSet<>();
    for (NodePresence node : nodes.values()) {
      if (node.nodeId().equals(localNodeId) || now - node.lastHeartbeatAt() > maxAgeMs) {
        continue;
      }
      seen.addAll(node.playersByUuid().keySet());
    }
    return seen.size();
  }

  // ---------------------------------------------------------------------
  // Cross-server notices + ACK
  // ---------------------------------------------------------------------

  public synchronized List<PendingNotice> pendingNoticesFor(UUID playerUuid, long now) {
    if (playerUuid == null) {
      return List.of();
    }
    prune(now);
    List<PendingNotice> result = new ArrayList<>();
    for (PendingNotice notice : pendingNotices.values()) {
      if (playerUuid.equals(notice.targetUuid())) {
        result.add(notice);
      }
    }
    result.sort(Comparator.comparingLong(PendingNotice::createdAt));
    return List.copyOf(result);
  }

  public synchronized int pendingNoticeCount(long now) {
    prune(now);
    return pendingNotices.size();
  }

  public synchronized void completeNotice(String eventId) {
    pendingNotices.remove(eventId);
    handledNoticeIds.addIfAbsent(eventId);
  }

  // ---------------------------------------------------------------------
  // Cross-server teleports
  // ---------------------------------------------------------------------

  public synchronized List<TeleportTask> pendingTeleports(long now) {
    prune(now);
    List<TeleportTask> list = new ArrayList<>(pendingTeleports.values());
    list.sort(Comparator.comparingLong(TeleportTask::expiresAt));
    return List.copyOf(list);
  }

  public synchronized void completeTeleport(String eventId) {
    pendingTeleports.remove(eventId);
    handledTeleportIds.addIfAbsent(eventId);
  }

  public synchronized int pendingTeleportCount() {
    return pendingTeleports.size();
  }

  // ---------------------------------------------------------------------
  // Payload builders (shared by journal and live messaging)
  // ---------------------------------------------------------------------

  public static JsonObject heartbeatPayload(
      String proxyServerName, String displayName, Map<UUID, String> players) {
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_PROXY, proxyServerName == null ? "" : proxyServerName);
    payload.addProperty(NetworkProtocol.FIELD_DISPLAY, displayName == null ? "" : displayName);
    JsonArray array = new JsonArray();
    if (players != null) {
      players.entrySet().stream()
          .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
          .forEach(
              entry -> {
                JsonObject obj = new JsonObject();
                obj.addProperty(NetworkProtocol.FIELD_PLAYER_NAME, entry.getValue());
                obj.addProperty(NetworkProtocol.FIELD_PLAYER_UUID, entry.getKey().toString());
                array.add(obj);
              });
    }
    payload.add(NetworkProtocol.FIELD_PLAYERS, array);
    return payload;
  }

  // ---------------------------------------------------------------------
  // Internals
  // ---------------------------------------------------------------------

  private void acceptNotice(NetworkEnvelope env, long now) {
    if (!handledNoticeIds.addIfAbsent(env.id())) {
      return;
    }
    JsonObject payload = env.payload();
    UUID targetUuid =
        NetworkProtocol.parseUuid(stringField(payload, NetworkProtocol.FIELD_TO_UUID, 64));
    String key = stringField(payload, NetworkProtocol.FIELD_KEY, 96);
    if (targetUuid == null || key.isEmpty()) {
      return;
    }
    Map<String, String> placeholders = new LinkedHashMap<>();
    if (payload.has(NetworkProtocol.FIELD_PLACEHOLDERS)
        && payload.get(NetworkProtocol.FIELD_PLACEHOLDERS).isJsonObject()) {
      JsonObject raw = payload.getAsJsonObject(NetworkProtocol.FIELD_PLACEHOLDERS);
      for (Map.Entry<String, JsonElement> entry : raw.entrySet()) {
        String phKey = NetworkProtocol.clean(entry.getKey(), 64);
        if (!phKey.isEmpty() && entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
          placeholders.put(
              phKey,
              NetworkProtocol.clean(
                  entry.getValue().getAsString(), maxNoticePlaceholderChars));
        }
      }
    }
    long expiresAt = now + settings.noticeRetentionHours() * 3_600_000L;
    pendingNotices.put(
        env.id(), new PendingNotice(env.id(), targetUuid, key, placeholders, now, expiresAt));
  }

  private void acceptTeleportRequest(NetworkEnvelope env, long now) {
    String targetNode =
        stringField(env.payload(), NetworkProtocol.FIELD_TARGET_NODE, 32).toLowerCase(Locale.ROOT);
    if (!targetNode.isEmpty() && !targetNode.equals(localNodeId)) {
      return;
    }
    if (handledTeleportIds.contains(env.id())) {
      return;
    }
    if (now - env.at() >= settings.teleportTimeoutSeconds() * 1_000L
        || env.at() > now + settings.clockSkewSeconds() * 1_000L) {
      return;
    }
    JsonObject payload = env.payload();
    UUID staffUuid =
        NetworkProtocol.parseUuid(stringField(payload, NetworkProtocol.FIELD_STAFF_UUID, 64));
    if (staffUuid == null) {
      return;
    }
    String staffName = stringField(payload, NetworkProtocol.FIELD_STAFF, 64);
    UUID targetUuid =
        NetworkProtocol.parseUuid(stringField(payload, NetworkProtocol.FIELD_TARGET_UUID, 64));
    String targetName = stringField(payload, NetworkProtocol.FIELD_TARGET_NAME, 64);
    long reportId = numberField(payload, NetworkProtocol.FIELD_REPORT_ID, 0L);
    if (targetUuid == null && targetName.isEmpty()) {
      return;
    }
    long expiresAt = now + settings.teleportTimeoutSeconds() * 1_000L;
    pendingTeleports.put(
        env.id(),
        new TeleportTask(
            env.id(), staffUuid, staffName, targetUuid, targetName, reportId, expiresAt));
  }

  private Report readReport(NetworkEnvelope env) {
    try {
      if (!env.payload().has(NetworkProtocol.FIELD_REPORT)
          || !env.payload().get(NetworkProtocol.FIELD_REPORT).isJsonObject()) {
        return null;
      }
      return NetworkCodec.GSON.fromJson(
          env.payload().getAsJsonObject(NetworkProtocol.FIELD_REPORT), Report.class);
    } catch (RuntimeException exception) {
      return null;
    }
  }

  private void prune(long now) {
    long tombstoneMs = settings.tombstoneRetentionHours() * 3_600_000L;
    tombstones.entrySet().removeIf(e -> now - e.getValue() > tombstoneMs);
    for (Long removedId : removedIdsWithoutWinners()) {
      winningOriginByReport.remove(removedId);
    }
    pendingNotices.entrySet().removeIf(e -> now >= e.getValue().expiresAt());
    pendingTeleports.entrySet().removeIf(e -> now >= e.getValue().expiresAt());
  }

  private List<Long> removedIdsWithoutWinners() {
    List<Long> ids = new ArrayList<>(tombstones.keySet());
    return ids;
  }

  private static NetworkPlayer toPlayer(NodePresence node, UUID uuid, String name) {
    return new NetworkPlayer(
        uuid,
        name,
        node.nodeId(),
        node.proxyServerName(),
        node.displayName(),
        node.lastHeartbeatAt());
  }

  private static String stringField(JsonObject object, String key, int maxLength) {
    if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) {
      return "";
    }
    try {
      return NetworkProtocol.clean(object.get(key).getAsString(), maxLength);
    } catch (RuntimeException exception) {
      return "";
    }
  }

  private static long numberField(JsonObject object, String key, long fallback) {
    if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) {
      return fallback;
    }
    try {
      return object.get(key).getAsLong();
    } catch (RuntimeException exception) {
      return fallback;
    }
  }
}
