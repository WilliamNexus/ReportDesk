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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.reportdesk.config.PluginConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NetworkJournalTest {

  private static final String SECRET = "journal-test-secret-0123456789abcdef";

  @TempDir Path sharedDir;

  private PluginConfig.Network settings(String nodeId) {
    return new PluginConfig.Network(
        true, nodeId, nodeId, SECRET, "net", 5, 15, 60, 120, true, true, true, "local",
        true, 60, 120, true, true, "", 100000, 64, 168L, 24L, 20000);
  }

  private NetworkJournal journal(String nodeId) {
    return new NetworkJournal(sharedDir, settings(nodeId), ignored -> {}, System::currentTimeMillis, 5);
  }

  private static JsonObject reportPayload(long reportId) {
    JsonObject report = new JsonObject();
    report.addProperty("id", reportId);
    report.addProperty("updatedAt", 1000L + reportId);
    JsonObject wrapper = new JsonObject();
    wrapper.add(NetworkProtocol.FIELD_REPORT, report);
    wrapper.addProperty(NetworkProtocol.FIELD_REPORT_ID, reportId);
    return wrapper;
  }

  @Test
  void twoNodesExchangeSignedEventsWithoutSharingWalFiles() throws Exception {
    NetworkJournal a = journal("node-a");
    NetworkJournal b = journal("node-b");
    try {
      assertTrue(a.poll().get(5, TimeUnit.SECONDS).isEmpty());

      NetworkEnvelope written =
          b.append(NetworkProtocol.TYPE_UPSERT, reportPayload(42L)).get(5, TimeUnit.SECONDS);
      assertEquals(1L, written.seq());
      assertEquals("node-b", written.origin());

      List<NetworkEnvelope> seenByA = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(1, seenByA.size());
      assertEquals(written.seq(), seenByA.get(0).seq());

      // Second poll without new appends is incremental and returns nothing.
      assertTrue(a.poll().get(5, TimeUnit.SECONDS).isEmpty());

      // Each node only owns its own file under <shared>/nodes.
      assertTrue(Files.isRegularFile(sharedDir.resolve("nodes/node-b.log")));
      assertTrue(!Files.exists(sharedDir.resolve("nodes/node-a.log")));
      assertEquals("node-b", b.nodeId());
      assertEquals(sharedDir.resolve("evidence"), b.sharedEvidenceDirectory());
    } finally {
      a.shutdown();
      b.shutdown();
    }
  }

  @Test
  void partialTrailingLineIsNeverConsumedUntilNewlineArrives() throws Exception {
    NetworkJournal a = journal("node-a");
    try {
      Path nodeBFile = sharedDir.resolve("nodes/node-b.log");
      Files.createDirectories(nodeBFile.getParent());

      NetworkEnvelope seq1 = NetworkCodec.sign(SECRET, new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-b", 1L, UUID.randomUUID().toString(),
          NetworkProtocol.TYPE_UPSERT, System.currentTimeMillis(), reportPayload(10L), ""));
      NetworkEnvelope seq2 = NetworkCodec.sign(SECRET, new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-b", 2L, UUID.randomUUID().toString(),
          NetworkProtocol.TYPE_UPSERT, System.currentTimeMillis(), reportPayload(11L), ""));

      Files.writeString(nodeBFile, NetworkCodec.encode(seq1) + "\n", StandardCharsets.UTF_8);
      Files.writeString(nodeBFile, NetworkCodec.encode(seq2), StandardCharsets.UTF_8,
          StandardOpenOption.APPEND);

      List<NetworkEnvelope> first = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(1, first.size());
      assertEquals(1L, first.get(0).seq());

      // Completing the newline releases the buffered partial line exactly once.
      Files.writeString(nodeBFile, "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
      List<NetworkEnvelope> second = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(1, second.size());
      assertEquals(2L, second.get(0).seq());
      assertTrue(a.poll().get(5, TimeUnit.SECONDS).isEmpty());
    } finally {
      a.shutdown();
    }
  }

  @Test
  void forgedSignaturesAndSpoofedOriginsDoNotBlockLaterValidEvents() throws Exception {
    NetworkJournal a = journal("node-a");
    try {
      Path nodeBFile = sharedDir.resolve("nodes/node-b.log");
      Files.createDirectories(nodeBFile.getParent());

      NetworkEnvelope valid1 = NetworkCodec.sign(SECRET, new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-b", 1L, "e1", NetworkProtocol.TYPE_UPSERT, 100L, reportPayload(1L), ""));
      NetworkEnvelope badSig = NetworkCodec.sign("other-secret-other-secret-123456", new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-b", 2L, "e2", NetworkProtocol.TYPE_UPSERT, 100L, reportPayload(2L), ""));
      NetworkEnvelope spoofOrigin = NetworkCodec.sign(SECRET, new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-z", 3L, "e3", NetworkProtocol.TYPE_UPSERT, 100L, reportPayload(3L), ""));
      NetworkEnvelope valid4 = NetworkCodec.sign(SECRET, new NetworkEnvelope(
          NetworkProtocol.VERSION, "node-b", 4L, "e4", NetworkProtocol.TYPE_UPSERT, 100L, reportPayload(4L), ""));

      StringBuilder content = new StringBuilder();
      for (NetworkEnvelope env : List.of(valid1, badSig, spoofOrigin, valid4)) {
        content.append(NetworkCodec.encode(env)).append('\n');
      }
      Files.writeString(nodeBFile, content.toString(), StandardCharsets.UTF_8);

      List<NetworkEnvelope> polled = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(2, polled.size());
      assertEquals(List.of(1L, 4L), polled.stream().map(NetworkEnvelope::seq).toList());
      assertEquals(1L, a.rejectedSignatureCount());
    } finally {
      a.shutdown();
    }
  }

  @Test
  void compactionKeepsLatestStatePreservesMonotonicSeqAndDoesNotReapplyOldEvents() throws Exception {
    NetworkJournal b = journal("node-b");
    NetworkJournal a = journal("node-a");
    try {
      b.append(NetworkProtocol.TYPE_UPSERT, reportPayload(100L)).get(5, TimeUnit.SECONDS); // seq 1
      b.append(NetworkProtocol.TYPE_UPSERT, reportPayload(100L)).get(5, TimeUnit.SECONDS); // seq 2
      b.append(NetworkProtocol.TYPE_UPSERT, reportPayload(101L)).get(5, TimeUnit.SECONDS); // seq 3
      JsonObject deletePayload = new JsonObject();
      deletePayload.addProperty(NetworkProtocol.FIELD_ID, 101L);
      b.append(NetworkProtocol.TYPE_DELETE, deletePayload).get(5, TimeUnit.SECONDS); // seq 4
      b.append(NetworkProtocol.TYPE_HEARTBEAT, new JsonObject()).get(5, TimeUnit.SECONDS); // seq 5
      b.append(NetworkProtocol.TYPE_HEARTBEAT, new JsonObject()).get(5, TimeUnit.SECONDS); // seq 6

      assertEquals(6, a.poll().get(5, TimeUnit.SECONDS).size());

      b.compactNow().get(5, TimeUnit.SECONDS);

      List<String> lines = Files.readAllLines(sharedDir.resolve("nodes/node-b.log"), StandardCharsets.UTF_8);
      assertEquals(3, lines.size(), "latest upsert for 100, delete tombstone for 101 and latest heartbeat survive");
      assertEquals(List.of(2L, 4L, 6L), List.of(
          NetworkCodec.decode(lines.get(0)).seq(),
          NetworkCodec.decode(lines.get(1)).seq(),
          NetworkCodec.decode(lines.get(2)).seq()));
      assertTrue(NetworkCodec.verify(SECRET, NetworkCodec.decode(lines.get(0))));

      // Shrunk peer file is re-read from byte 0, but monotonic seq deduplication skips old seqs.
      assertTrue(a.poll().get(5, TimeUnit.SECONDS).isEmpty());

      // A brand-new node receives the compacted current state (incl. tombstone so 101 stays deleted).
      NetworkJournal fresh = journal("node-c");
      try {
        List<NetworkEnvelope> freshView = fresh.poll().get(5, TimeUnit.SECONDS);
        assertEquals(List.of(2L, 4L, 6L), freshView.stream().map(NetworkEnvelope::seq).toList());
        NetworkMerger merger = new NetworkMerger(settings("node-c"), "node-c", 300);
        com.reportdesk.core.ReportRepository repo = new com.reportdesk.core.ReportRepository();
        merger.applyJournalEvents(freshView, repo, System.currentTimeMillis());
        assertTrue(repo.get(100L).isPresent());
        assertTrue(repo.get(101L).isEmpty(), "tombstone retained after compaction prevents resurrection");
      } finally {
        fresh.shutdown();
      }

      // Next sequence continues from 7 rather than resetting to 1.
      NetworkEnvelope afterCompact = b.append(NetworkProtocol.TYPE_UPSERT, reportPayload(102L)).get(5, TimeUnit.SECONDS);
      assertEquals(7L, afterCompact.seq());
      List<NetworkEnvelope> incremental = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(1, incremental.size());
      assertEquals(7L, incremental.get(0).seq());
    } finally {
      a.shutdown();
      b.shutdown();
    }
  }

  @Test
  void ownNoticeIsReturnedToItsAuthorNode() throws Exception {
    NetworkJournal a = journal("node-a");
    try {
      JsonObject notice = new JsonObject();
      notice.addProperty(NetworkProtocol.FIELD_TO_UUID, UUID.randomUUID().toString());
      notice.addProperty(NetworkProtocol.FIELD_KEY, "notice.key");
      a.append(NetworkProtocol.TYPE_NOTICE, notice).get(5, TimeUnit.SECONDS);

      List<NetworkEnvelope> own = a.poll().get(5, TimeUnit.SECONDS);
      assertEquals(1, own.size());
      assertEquals(NetworkProtocol.TYPE_NOTICE, own.get(0).type());
    } finally {
      a.shutdown();
    }
  }
}
