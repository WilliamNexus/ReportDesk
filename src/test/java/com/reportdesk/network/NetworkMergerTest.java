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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.EvidenceMeta;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.test.TestFixtures;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NetworkMergerTest {

  private static final String SECRET = "merger-test-secret-0123456789abcdef";
  private static final String LOCAL_NODE = "node-0";
  private static final long NOW = 1_000_000L;

  private PluginConfig.Network settings() {
    return new PluginConfig.Network(
        true, LOCAL_NODE, "SurvLobby", SECRET, "net", 5, 15, 60, 120, true, true, true, "local",
        true, 60, 120, true, true, "", 500, 16, 168L, 24L, 20000);
  }

  private NetworkMerger merger() {
    return new NetworkMerger(settings(), LOCAL_NODE, 300);
  }

  private static Report report(long id, long updatedAt, String targetServer) {
    return new Report(
        id, TestFixtures.ALICE, "Alice", TestFixtures.BOB, "Bob", "chat", "detail",
        ReportStatus.OPEN, updatedAt - 100L, updatedAt, null, "", 0L, null, "", 0L, "", "",
        List.of(), EvidenceMeta.none(), false, "lobby", ReportPriority.NORMAL, 0L, 0L,
        List.of(), 0L, List.of(), 0, "", "", targetServer);
  }

  private static NetworkEnvelope env(String origin, long seq, String type, JsonObject payload, long at) {
    return NetworkCodec.sign(SECRET, new NetworkEnvelope(
        NetworkProtocol.VERSION, origin, seq, UUID.randomUUID().toString(), type, at, payload, ""));
  }

  private static JsonObject upsertPayload(Report report) {
    JsonObject payload = new JsonObject();
    payload.add(NetworkProtocol.FIELD_REPORT, NetworkCodec.GSON.toJsonTree(report));
    return payload;
  }

  @Test
  void lastWriteWinsByUpdatedAtThenOriginTieBreakAndIgnoresSelfState() {
    NetworkMerger merger = merger();
    ReportRepository repo = new ReportRepository();

    var first = merger.applyJournalEvents(
        List.of(env("node-b", 1L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(10L, 500L, "survival")), NOW)),
        repo, NOW);
    assertEquals(1, first.appliedReports().size());
    assertTrue(first.appliedReports().get(0).newToThisNode());
    assertEquals("survival", repo.get(10L).orElseThrow().targetServer());

    // Older updatedAt loses.
    var stale = merger.applyJournalEvents(
        List.of(env("node-c", 2L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(10L, 400L, "other")), NOW)),
        repo, NOW);
    assertTrue(stale.appliedReports().isEmpty());
    assertEquals(1, stale.upsertCandidatesSeen());
    assertEquals("survival", repo.get(10L).orElseThrow().targetServer());

    // Equal updatedAt from lexicographically smaller origin loses to node-b.
    var smaller = merger.applyJournalEvents(
        List.of(env("node-a", 1L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(10L, 500L, "a-server")), NOW)),
        repo, NOW);
    assertTrue(smaller.appliedReports().isEmpty());
    assertEquals("survival", repo.get(10L).orElseThrow().targetServer());

    // Equal updatedAt from lexicographically larger origin (node-c > node-b) wins.
    var larger = merger.applyJournalEvents(
        List.of(env("node-c", 3L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(10L, 500L, "c-server")), NOW)),
        repo, NOW);
    assertEquals(1, larger.appliedReports().size());
    assertFalse(larger.appliedReports().get(0).newToThisNode());
    assertEquals("c-server", repo.get(10L).orElseThrow().targetServer());

    // Own UPSERT echo never mutates local state.
    var self = merger.applyJournalEvents(
        List.of(env(LOCAL_NODE, 99L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(10L, 999999L, "self")), NOW)),
        repo, NOW);
    assertEquals(0, self.upsertCandidatesSeen());
    assertEquals("c-server", repo.get(10L).orElseThrow().targetServer());
  }

  @Test
  void deleteTombstoneRemovesLocalCopyAndPreventsResurrection() {
    NetworkMerger merger = merger();
    ReportRepository repo = new ReportRepository();
    repo.put(report(55L, 1000L, "survival"));

    JsonObject deletePayload = new JsonObject();
    deletePayload.addProperty(NetworkProtocol.FIELD_ID, 55L);
    var outcome = merger.applyJournalEvents(
        List.of(env("node-b", 1L, NetworkProtocol.TYPE_DELETE, deletePayload, NOW)), repo, NOW);
    assertEquals(List.of(55L), outcome.removedReportIds());
    assertTrue(repo.get(55L).isEmpty());

    // A later-arriving old UPSERT for the same id cannot resurrect it.
    merger.applyJournalEvents(
        List.of(env("node-c", 2L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(55L, 99999L, "survival")), NOW)),
        repo, NOW);
    assertTrue(repo.get(55L).isEmpty());

    // Clearing runtime state (node restart) also clears in-memory tombstones.
    merger.clearRuntimeState();
    merger.applyJournalEvents(
        List.of(env("node-c", 3L, NetworkProtocol.TYPE_UPSERT, upsertPayload(report(55L, 100000L, "survival")), NOW)),
        repo, NOW);
    assertTrue(repo.get(55L).isPresent());
  }

  @Test
  void heartbeatTracksRemotePresenceAndExpiresOfflineNodes() {
    NetworkMerger merger = merger();
    UUID playerId = UUID.randomUUID();
    JsonObject payload = NetworkMerger.heartbeatPayload(
        "Survival-2", "生存服二区", Map.of(playerId, "Steve"));

    merger.mergeHeartbeat("node-b", "Survival-2", "生存服二区",
        payload.getAsJsonArray(NetworkProtocol.FIELD_PLAYERS), NOW);
    merger.mergeHeartbeat(LOCAL_NODE, "LocalProxy", "本机", new com.google.gson.JsonArray(), NOW);

    assertEquals(1, merger.activeRemoteNodes(NOW).size());
    assertEquals(1, merger.remoteOnlineCount(NOW));
    var found = merger.findRemoteOnlineByName("steve", NOW).orElseThrow();
    assertEquals(playerId, found.uuid());
    assertEquals("node-b", found.nodeId());
    assertEquals("Survival-2", found.proxyServerName());
    assertTrue(merger.findRemoteOnlineByUuid(playerId, NOW).isPresent());
    assertEquals(0, merger.activeRemoteNodes(NOW + 61_000L).size());
    assertTrue(merger.findRemoteOnlineByName("Steve", NOW + 61_000L).isEmpty());
  }

  @Test
  void crossServerNoticesDeduplicateDeliverAckAndExpire() {
    NetworkMerger merger = merger();
    UUID target = UUID.randomUUID();
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_TO_UUID, target.toString());
    payload.addProperty(NetworkProtocol.FIELD_KEY, "report.close");
    JsonObject ph = new JsonObject();
    ph.addProperty("id", "42");
    payload.add(NetworkProtocol.FIELD_PLACEHOLDERS, ph);

    NetworkEnvelope notice = env("node-b", 1L, NetworkProtocol.TYPE_NOTICE, payload, NOW);
    merger.applyJournalEvents(List.of(notice, notice), new ReportRepository(), NOW);
    assertEquals(1, merger.pendingNoticeCount(NOW));
    assertEquals(1, merger.pendingNoticesFor(target, NOW).size());
    assertEquals("42", merger.pendingNoticesFor(target, NOW).get(0).placeholders().get("id"));

    // Own node also consumes its own NOTICE entries (e.g. player later rejoins the reporting server).
    JsonObject ownPayload = payload.deepCopy();
    NetworkEnvelope ownNotice = new NetworkEnvelope(
        1, LOCAL_NODE, 5L, "own-notice-id", NetworkProtocol.TYPE_NOTICE, NOW, ownPayload, "");
    merger.applyJournalEvents(List.of(ownNotice), new ReportRepository(), NOW);
    assertEquals(2, merger.pendingNoticesFor(target, NOW).size());

    merger.completeNotice(notice.id());
    merger.completeNotice("own-notice-id");
    assertEquals(0, merger.pendingNoticesFor(target, NOW).size());
    // Replaying compacted NOTICE after local delivery does not re-enqueue.
    merger.applyJournalEvents(List.of(notice), new ReportRepository(), NOW);
    assertEquals(0, merger.pendingNoticesFor(target, NOW).size());

    // ACK arriving before a delayed NOTICE suppresses the later NOTICE.
    JsonObject ackPayload = new JsonObject();
    String lateId = "late-notice-id";
    ackPayload.addProperty(NetworkProtocol.FIELD_REF_ID, lateId);
    NetworkEnvelope lateNotice = new NetworkEnvelope(
        1, "node-b", 9L, lateId, NetworkProtocol.TYPE_NOTICE, NOW, payload, "");
    merger.applyJournalEvents(
        List.of(env("node-c", 2L, NetworkProtocol.TYPE_ACK, ackPayload, NOW), lateNotice),
        new ReportRepository(), NOW);
    assertEquals(0, merger.pendingNoticesFor(target, NOW).size());

    // Unacknowledged notices expire after noticeRetentionHours.
    NetworkEnvelope freshNotice = env("node-b", 10L, NetworkProtocol.TYPE_NOTICE, payload, NOW);
    merger.applyJournalEvents(List.of(freshNotice), new ReportRepository(), NOW);
    assertEquals(1, merger.pendingNoticeCount(NOW));
    assertEquals(0, merger.pendingNoticeCount(NOW + 24L * 3_600_000L + 10L));
  }

  @Test
  void punishRoutingFiltersTargetNodeHonoursTtlAndDedupes() {
    NetworkMerger merger = merger();

    JsonObject otherTarget = new JsonObject();
    otherTarget.addProperty(NetworkProtocol.FIELD_TARGET_NODE, "node-b");
    otherTarget.addProperty(NetworkProtocol.FIELD_VERDICT, "BAN");
    assertTrue(merger.applyJournalEvents(
        List.of(env("node-b", 1L, NetworkProtocol.TYPE_PUNISH, otherTarget, NOW)), new ReportRepository(), NOW)
        .punishEvents().isEmpty());

    JsonObject localTarget = new JsonObject();
    localTarget.addProperty(NetworkProtocol.FIELD_TARGET_NODE, "NODE-A");
    localTarget.addProperty(NetworkProtocol.FIELD_VERDICT, "WARN");
    // Our merger nodeId is node-0, so target NODE-A does not match either.
    assertTrue(merger.applyJournalEvents(
        List.of(env("node-b", 2L, NetworkProtocol.TYPE_PUNISH, localTarget, NOW)), new ReportRepository(), NOW)
        .punishEvents().isEmpty());

    localTarget.addProperty(NetworkProtocol.FIELD_TARGET_NODE, LOCAL_NODE);
    NetworkEnvelope valid = env("node-b", 3L, NetworkProtocol.TYPE_PUNISH, localTarget, NOW);
    assertEquals(1, merger.applyJournalEvents(List.of(valid), new ReportRepository(), NOW).punishEvents().size());
    assertEquals(0, merger.applyJournalEvents(List.of(valid), new ReportRepository(), NOW).punishEvents().size());

    // Expired and far-future events are ignored.
    assertTrue(merger.applyJournalEvents(
        List.of(env("node-b", 4L, NetworkProtocol.TYPE_PUNISH, localTarget, NOW - 121_000L)),
        new ReportRepository(), NOW).punishEvents().isEmpty());
    assertTrue(merger.applyJournalEvents(
        List.of(env("node-b", 5L, NetworkProtocol.TYPE_PUNISH, localTarget, NOW + 121_000L)),
        new ReportRepository(), NOW).punishEvents().isEmpty());
  }

  @Test
  void teleportRequestsAreTargetedDeduplicatedAndExpire() {
    NetworkMerger merger = merger();
    JsonObject payload = new JsonObject();
    payload.addProperty(NetworkProtocol.FIELD_TARGET_NODE, LOCAL_NODE);
    payload.addProperty(NetworkProtocol.FIELD_STAFF_UUID, TestFixtures.STAFF.toString());
    payload.addProperty(NetworkProtocol.FIELD_STAFF, "Admin");
    payload.addProperty(NetworkProtocol.FIELD_TARGET_UUID, TestFixtures.BOB.toString());
    payload.addProperty(NetworkProtocol.FIELD_TARGET_NAME, "Bob");
    payload.addProperty(NetworkProtocol.FIELD_REPORT_ID, 77L);

    NetworkEnvelope task = env("node-b", 1L, NetworkProtocol.TYPE_TP_REQUEST, payload, NOW);
    merger.applyJournalEvents(List.of(task), new ReportRepository(), NOW);
    assertEquals(1, merger.pendingTeleportCount());
    var teleport = merger.pendingTeleports(NOW).get(0);
    assertEquals(77L, teleport.reportId());
    assertEquals(TestFixtures.STAFF, teleport.staffUuid());

    merger.completeTeleport(teleport.eventId());
    assertEquals(0, merger.pendingTeleportCount());
    merger.applyJournalEvents(List.of(task), new ReportRepository(), NOW);
    assertEquals(0, merger.pendingTeleportCount());

    // Uncompleted requests expire after teleportTimeoutSeconds (60s).
    NetworkEnvelope second = env("node-b", 2L, NetworkProtocol.TYPE_TP_REQUEST, payload, NOW + 1000L);
    merger.applyJournalEvents(List.of(second), new ReportRepository(), NOW + 1000L);
    assertEquals(1, merger.pendingTeleportCount());
    assertEquals(0, merger.pendingTeleports(NOW + 62_000L).size());
  }
}
