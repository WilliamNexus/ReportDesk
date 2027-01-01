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

package com.reportdesk.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.BreakSample;
import com.reportdesk.core.ChatSample;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.MoveSample;
import com.reportdesk.core.PendingNotice;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportChatSelection;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.WatchEntry;
import com.reportdesk.test.TestFixtures;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileStorageTest {

  @TempDir Path temp;

  private final List<String> warnings = new ArrayList<>();

  private FileStorage storage;

  @BeforeEach
  void setUp() {

    // High compaction threshold so per-save tests stay append-only; the

    // dedicated compaction tests use a low threshold via their own instance.

    PluginConfig.Storage settings =
        new PluginConfig.Storage("data", false, 0, 60, 5, 1_000_000, 0L);

    storage = new FileStorage(temp, settings, warnings::add);
  }

  @AfterEach
  void tearDown() {

    if (storage != null) {

      storage.shutdown();
    }
  }

  @Test
  void saveReportAppendsWithoutRewritingSnapshot() {

    Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    Report updated =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.RESOLVED,
            1_000L,
            2_000L,
            2_000L);

    storage.saveReport(first).join();

    // The write-ahead log holds the entry; reports.json is not created yet.

    assertFalse(Files.exists(temp.resolve("data").resolve("reports.json")));

    assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.log")));

    storage.saveReport(updated).join();

    List<Report> loaded = storage.loadReports().join();

    assertEquals(1, loaded.size());

    assertEquals(updated, loaded.get(0));

    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);
  }

  @Test
  void compactionFoldsLogIntoSnapshotAndSurvivesReload() {

    Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    Report second =
        TestFixtures.report(
            2L,
            TestFixtures.BOB,
            "Bob",
            "Charlie",
            "chat",
            ReportStatus.RESOLVED,
            2_000L,
            3_000L,
            3_000L);

    storage.saveReport(first).join();

    storage.saveReport(second).join();

    storage.compactReports().join();

    assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.json")));

    assertFalse(Files.exists(temp.resolve("data").resolve("reports.log")));

    // A fresh storage instance (simulating a restart) must see the same data.

    FileStorage reloaded =
        new FileStorage(
            temp, new PluginConfig.Storage("data", false, 0, 60, 5, 1_000_000, 0L), warnings::add);

    try {

      List<Report> loaded = reloaded.loadReports().join();

      assertEquals(2, loaded.size());

      assertEquals(first, loaded.get(0));

      assertEquals(second, loaded.get(1));

    } finally {

      reloaded.shutdown();
    }
  }

  @Test
  void deleteReportRemovesEntryFromReplay() {

    Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    Report second =
        TestFixtures.report(
            2L,
            TestFixtures.BOB,
            "Bob",
            "Charlie",
            "chat",
            ReportStatus.RESOLVED,
            2_000L,
            3_000L,
            3_000L);

    storage.saveReport(first).join();

    storage.saveReport(second).join();

    storage.deleteReport(1L).join();

    List<Report> loaded = storage.loadReports().join();

    assertEquals(1, loaded.size());

    assertEquals(2L, loaded.get(0).id());

    // Compaction must drop the deleted entry from the snapshot permanently.

    storage.compactReports().join();

    FileStorage reloaded =
        new FileStorage(
            temp, new PluginConfig.Storage("data", false, 0, 60, 5, 1_000_000, 0L), warnings::add);

    try {

      List<Report> snapshot = reloaded.loadReports().join();

      assertEquals(1, snapshot.size());

      assertEquals(2L, snapshot.get(0).id());

    } finally {

      reloaded.shutdown();
    }
  }

  @Test
  void thresholdTriggersAutomaticCompaction() {

    // Compact after just 1 append.

    PluginConfig.Storage settings = new PluginConfig.Storage("data", false, 0, 60, 5, 1, 0L);

    FileStorage low = new FileStorage(temp, settings, warnings::add);

    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

      Report second =
          TestFixtures.report(
              2L,
              TestFixtures.BOB,
              "Bob",
              "Charlie",
              "chat",
              ReportStatus.RESOLVED,
              2_000L,
              3_000L,
              3_000L);

      // Threshold = 1: the very first append compacts (snapshot holds #1).

      low.saveReport(first).join();

      // Second append: log re-created, threshold fires again (snapshot holds #1+#2).

      low.saveReport(second).join();

      assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.json")));

      assertFalse(Files.exists(temp.resolve("data").resolve("reports.log")));

      List<Report> loaded = low.loadReports().join();

      assertEquals(2, loaded.size());

      assertEquals(first, loaded.get(0));

      assertEquals(second, loaded.get(1));

      assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);

    } finally {

      low.shutdown();
    }
  }

  @Test
  void deleteBeforeThresholdLeavesSurvivingSnapshot() {

    // Threshold = 1; a delete marker that arrives before compaction must

    // not resurrect an entry that was already removed.

    PluginConfig.Storage settings = new PluginConfig.Storage("data", false, 0, 60, 5, 1, 0L);

    FileStorage low = new FileStorage(temp, settings, warnings::add);

    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

      Report second = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "chat", 2_000L);

      low.saveReport(first).join();
      // compacts: snapshot = {1}

      low.saveReport(second).join();
      // compacts: snapshot = {1, 2}

      low.deleteReport(1L).join();

      // compacts: snapshot = {2}

      List<Report> loaded = low.loadReports().join();

      assertEquals(1, loaded.size());

      assertEquals(2L, loaded.get(0).id());

      // Simulated restart must keep the deletion.

      FileStorage reloaded = new FileStorage(temp, settings, warnings::add);

      try {

        List<Report> snapshot = reloaded.loadReports().join();

        assertEquals(1, snapshot.size());

        assertEquals(2L, snapshot.get(0).id());

      } finally {

        reloaded.shutdown();
      }

      assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);

    } finally {

      low.shutdown();
    }
  }

  @Test
  void reportsRoundTripThroughSaveReports() {

    Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    Report second =
        TestFixtures.report(
            2L,
            TestFixtures.BOB,
            "Bob",
            "Charlie",
            "chat",
            ReportStatus.RESOLVED,
            2_000L,
            3_000L,
            3_000L);

    storage.saveReports(List.of(first, second)).join();

    List<Report> loaded = storage.loadReports().join();

    assertEquals(2, loaded.size());

    assertEquals(first, loaded.get(0));

    assertEquals(second, loaded.get(1));

    assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.json")));

    assertFalse(Files.exists(temp.resolve("data").resolve("reports.json.tmp")));

    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);
  }

  @Test
  void chatSelectionsRoundTripThroughJson() {

    List<ReportChatSelection> selections =
        List.of(
            new ReportChatSelection(1_000L, "Bob", "you are bad"),
            new ReportChatSelection(2_000L, "Bob", "stop playing"));

    Report report =
        TestFixtures.open(4L, TestFixtures.ALICE, "Alice", "Bob", "chat", 3_000L)
            .withChatSelections(selections, 3_000L);

    storage.saveReports(List.of(report)).join();

    List<Report> loaded = storage.loadReports().join();

    assertEquals(1, loaded.size());

    assertEquals(report, loaded.get(0));

    assertEquals(selections, loaded.get(0).chatSelections());

    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);
  }

  @Test
  void missingFileLoadsAsEmpty() {

    assertTrue(storage.loadReports().join().isEmpty());
  }

  /**
   * ROADMAP P0 #3 regression: opening the evidence GUI must not NPE when the evidence snapshot
   * file does not exist yet. The storage layer returns an empty Optional and the GUI layer maps
   * that to the "no evidence" empty state; both are asserted here so a regression that turns a
   * missing snapshot into a null/throw is caught.
   */
  @Test
  void missingEvidenceSnapshotFileReturnsEmptyWithoutNpe() {

    // No evidence has ever been written, so evidence-N.json does not exist on disk.
    assertFalse(
        Files.exists(temp.resolve("data").resolve("evidence").resolve("evidence-42.json")));

    // The load must complete normally with an empty value, not throw or resolve to null.
    java.util.Optional<Evidence> loaded = assertNoThrow(() -> storage.loadEvidence(42L).join());

    assertTrue(loaded.isEmpty());
  }

  @Test
  void corruptEvidenceSnapshotFileReturnsEmptyWithoutNpe() throws IOException {

    Path evidenceDir = temp.resolve("data").resolve("evidence");

    Files.createDirectories(evidenceDir);

    Files.writeString(
        evidenceDir.resolve("evidence-7.json"), "{not json", StandardCharsets.UTF_8);

    java.util.Optional<Evidence> loaded = storage.loadEvidence(7L).join();

    assertTrue(loaded.isEmpty());

    assertFalse(warnings.isEmpty(), "corrupt evidence snapshot should be reported as a warning");
  }

  private static <T> T assertNoThrow(java.util.function.Supplier<T> supplier) {

    try {

      return supplier.get();
    } catch (RuntimeException exception) {

      throw new AssertionError("unexpected exception from missing-snapshot load", exception);
    }
  }

  @Test
  void corruptFileLoadsAsEmptyAndWarns() throws IOException {

    Path file = temp.resolve("data").resolve("reports.json");

    Files.createDirectories(file.getParent());

    Files.writeString(file, "{not json", StandardCharsets.UTF_8);

    assertTrue(storage.loadReports().join().isEmpty());

    assertFalse(warnings.isEmpty());
  }

  @Test
  void invalidReportEntriesAreSkipped() throws IOException {

    Path file = temp.resolve("data").resolve("reports.json");

    Files.createDirectories(file.getParent());

    Files.writeString(
        file,
        """
{"schema":1,"reports":[
{"id":0,"targetName":"nobody"},
{"id":5,"targetName":"","category":"chat"},
{"id":6,"targetName":"Bob","category":"chat","status":"OPEN","reporterId":"11111111-1111-1111-1111-111111111111"}
]}
""",
        StandardCharsets.UTF_8);

    List<Report> loaded = storage.loadReports().join();

    assertEquals(1, loaded.size());

    assertEquals(6L, loaded.get(0).id());

    assertFalse(warnings.isEmpty());
  }

  @Test
  void corruptSnapshotCompactionPreservesOriginalFileAndWal() throws IOException {

    Path snapshot = temp.resolve("data").resolve("reports.json");
    Path wal = temp.resolve("data").resolve("reports.log");
    Files.createDirectories(snapshot.getParent());
    String corrupt = "{not json";
    Files.writeString(snapshot, corrupt, StandardCharsets.UTF_8);

    Report fresh = TestFixtures.open(7L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
    storage.saveReport(fresh).join();

    assertThrows(CompletionException.class, () -> storage.compactReports().join());

    assertEquals(corrupt, Files.readString(snapshot, StandardCharsets.UTF_8));
    assertTrue(Files.isRegularFile(wal));
    assertTrue(Files.readString(wal, StandardCharsets.UTF_8).contains("\"id\":7"));
    assertEquals(corrupt, Files.readString(onlyCorruptQuarantine(), StandardCharsets.UTF_8));
    assertTrue(warnings.stream().anyMatch(w -> w.contains("snapshot writes are suspended")));
  }

  @Test
  void partiallyCorruptSnapshotCompactionPreservesOriginalFileAndWal() throws IOException {

    Path snapshot = temp.resolve("data").resolve("reports.json");
    Path wal = temp.resolve("data").resolve("reports.log");
    Files.createDirectories(snapshot.getParent());
    String partial =
        """
{"schema":2,"reports":[
{"id":0,"targetName":"nobody"},
{"id":3,"targetName":"Bob","category":"chat","status":"OPEN","reporterId":"11111111-1111-1111-1111-111111111111"}
]}
""";
    Files.writeString(snapshot, partial, StandardCharsets.UTF_8);

    assertEquals(1, storage.loadReports().join().size());

    Report fresh = TestFixtures.open(8L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 2_000L);
    storage.saveReport(fresh).join();

    assertThrows(CompletionException.class, () -> storage.compactReports().join());

    assertEquals(partial, Files.readString(snapshot, StandardCharsets.UTF_8));
    assertTrue(Files.isRegularFile(wal));
    assertEquals(partial, Files.readString(onlyCorruptQuarantine(), StandardCharsets.UTF_8));
  }

  @Test
  void saveReportsRefusesToOverwriteCorruptSnapshot() throws IOException {

    Path snapshot = temp.resolve("data").resolve("reports.json");
    Files.createDirectories(snapshot.getParent());
    String corrupt = "{not json";
    Files.writeString(snapshot, corrupt, StandardCharsets.UTF_8);

    Report fresh = TestFixtures.open(9L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 3_000L);
    assertThrows(CompletionException.class, () -> storage.saveReports(List.of(fresh)).join());

    assertEquals(corrupt, Files.readString(snapshot, StandardCharsets.UTF_8));
    assertEquals(corrupt, Files.readString(onlyCorruptQuarantine(), StandardCharsets.UTF_8));
  }

  @Test
  void corruptQuarantineIgnoresBackupInterval() throws IOException {

    PluginConfig.Storage settings =
        new PluginConfig.Storage("data", true, 5, 60, 5, 1_000_000, 0L);
    FileStorage backed = new FileStorage(temp, settings, warnings::add);
    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
      backed.saveReports(List.of(first)).join();
      // Second snapshot write sees an existing reports.json and creates the throttled backup.
      backed.saveReports(List.of(first)).join();

      try (var stream = Files.list(temp.resolve("data").resolve("backups"))) {
        assertTrue(
            stream.anyMatch(path -> path.getFileName().toString().startsWith("reports-")),
            "expected an interval-throttled backup");
      }

      String corrupt = "{not json";
      Files.writeString(
          temp.resolve("data").resolve("reports.json"), corrupt, StandardCharsets.UTF_8);

      Report second = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "chat", 2_000L);
      backed.saveReport(second).join();

      assertThrows(CompletionException.class, () -> backed.compactReports().join());

      assertEquals(corrupt, Files.readString(onlyCorruptQuarantine(), StandardCharsets.UTF_8));
      assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.log")));

    } finally {

      backed.shutdown();
    }
  }

  private Path onlyCorruptQuarantine() throws IOException {
    try (var stream = Files.list(temp.resolve("data"))) {
      List<Path> files =
          stream
              .filter(path -> path.getFileName().toString().startsWith("reports-corrupt-"))
              .filter(path -> path.getFileName().toString().endsWith(".json"))
              .toList();
      assertEquals(1, files.size(), () -> "expected one corrupt quarantine: " + files);
      return files.get(0);
    }
  }

  @Test
  void evidenceRoundTripAndDeletion() {

    Evidence evidence = sampleEvidence(9L);

    storage.saveEvidence(evidence).join();

    Optional<Evidence> loaded = storage.loadEvidence(9L).join();

    assertTrue(loaded.isPresent());

    assertEquals(evidence, loaded.get());

    assertEquals(1, loaded.get().chat().size());

    assertTrue(storage.deleteEvidence(9L).join());

    assertTrue(storage.loadEvidence(9L).join().isEmpty());

    assertFalse(storage.deleteEvidence(9L).join());
  }

  @Test
  void invalidEvidenceIsIgnored() {

    storage.saveEvidence(sampleEvidence(0L)).join();

    storage.saveEvidence(null).join();

    assertTrue(storage.loadEvidence(0L).join().isEmpty());
  }

  @Test
  void purgeEvidenceOnlyRemovesOldFiles() throws IOException {

    storage.saveEvidence(sampleEvidence(1L)).join();

    storage.saveEvidence(sampleEvidence(2L)).join();

    Path oldFile = storage.evidenceDirectory().resolve("evidence-1.json");

    Files.setLastModifiedTime(oldFile, FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));

    int deleted =
        storage.purgeEvidenceBefore(Instant.parse("2021-01-01T00:00:00Z").toEpochMilli()).join();

    assertEquals(1, deleted);

    assertTrue(storage.loadEvidence(1L).join().isEmpty());

    assertTrue(storage.loadEvidence(2L).join().isPresent());
  }

  @Test
  void csvExportWritesUtf8BomAndHeader() throws IOException {

    Report report = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L);

    Path exported = storage.exportCsv(List.of(report)).join();

    String content = Files.readString(exported, StandardCharsets.UTF_8);

    assertTrue(Files.isRegularFile(exported));

    assertEquals(
        temp.resolve("data").resolve("export").normalize(), exported.getParent().normalize());

    assertTrue(content.startsWith("\ufeff"));

    assertTrue(content.contains("id,created_at,status,category,target,reporter"));
  }

  @Test
  void exportHandlesNullReportCollection() throws IOException {

    Path exported = storage.exportCsv(null).join();

    assertTrue(Files.readString(exported, StandardCharsets.UTF_8).contains("id,created_at"));
  }

  @Test
  void pendingNoticesRoundTripAndSkipInvalidEntries() throws IOException {

    PendingNotice notice =
        new PendingNotice(
            TestFixtures.ALICE,
            "notify.reporter-reply",
            java.util.Map.of("id", "7", "text", "We are checking this."),
            1_500L);

    storage.savePendingNotices(List.of(notice)).join();

    List<PendingNotice> loaded = storage.loadPendingNotices().join();

    assertEquals(List.of(notice), loaded);

    assertTrue(Files.isRegularFile(temp.resolve("data").resolve("pending-notices.json")));

    Path file = temp.resolve("data").resolve("pending-notices.json");

    Files.writeString(
        file,
        """
{"schema":1,"notices":[
{"playerId":"00000000-0000-0000-0000-000000000000","messageKey":"x","placeholders":{},"createdAt":1},
{"playerId":"11111111-1111-1111-1111-111111111111","messageKey":"","placeholders":{},"createdAt":1},
{"playerId":"11111111-1111-1111-1111-111111111111","messageKey":"notify.reporter-claimed","placeholders":{"id":"9"},"createdAt":2}
]}
""",
        StandardCharsets.UTF_8);

    List<PendingNotice> filtered = storage.loadPendingNotices().join();

    assertEquals(1, filtered.size());

    assertEquals("notify.reporter-claimed", filtered.get(0).messageKey());
  }

  @Test
  void watchlistRoundTripsAndHandlesNull() {

    WatchEntry entry = new WatchEntry(TestFixtures.STAFF, "Bob", 2_000L);

    storage.saveWatchlist(List.of(entry)).join();

    assertEquals(List.of(entry), storage.loadWatchlist().join());

    assertTrue(Files.isRegularFile(temp.resolve("data").resolve("watchlist.json")));

    storage.saveWatchlist(null).join();

    assertTrue(storage.loadWatchlist().join().isEmpty());
  }

  @Test
  void walUsesUnixLineSeparatorAndLongLivedChannel() throws Exception {

    Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
    Report second = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "chat", 2_000L);

    storage.saveReport(first).join();
    Object channel = field(storage, "walChannel");
    assertTrue(channel instanceof java.nio.channels.FileChannel);
    assertTrue(((java.nio.channels.FileChannel) channel).isOpen());

    storage.saveReport(second).join();
    assertSame(channel, field(storage, "walChannel"));

    String wal =
        Files.readString(temp.resolve("data").resolve("reports.log"), StandardCharsets.UTF_8);
    assertTrue(wal.contains("\n"));
    assertFalse(wal.contains("\r"));
    assertEquals(2, storage.loadReports().join().size());
  }

  @Test
  void compactionClosesWalChannelAndWritesFsyncedSnapshot() throws Exception {

    PluginConfig.Storage settings = new PluginConfig.Storage("data", false, 0, 60, 5, 1, 0L);
    FileStorage compacting = new FileStorage(temp, settings, warnings::add);
    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
      compacting.saveReport(first).join();

      assertNull(field(compacting, "walChannel"));
      assertTrue(Files.isRegularFile(temp.resolve("data").resolve("reports.json")));
      assertFalse(Files.exists(temp.resolve("data").resolve("reports.log")));
      assertEquals(1, compacting.loadReports().join().size());

    } finally {

      compacting.shutdown();
    }
  }

  @Test
  void walFsyncIntervalPolicyDefersRepeatedForce() throws Exception {

    PluginConfig.Storage settings =
        new PluginConfig.Storage(
            "data",
            false,
            0,
            60,
            5,
            1_000_000,
            0L,
            PluginConfig.WalFsyncMode.INTERVAL,
            600_000);
    FileStorage throttled = new FileStorage(temp, settings, warnings::add);
    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
      Report second = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "chat", 2_000L);

      throttled.saveReport(first).join();
      long firstForce = (Long) field(throttled, "lastWalForceAt");
      assertTrue(firstForce > 0L);

      throttled.saveReport(second).join();
      assertEquals(firstForce, (Long) field(throttled, "lastWalForceAt"));
      assertEquals(2, throttled.loadReports().join().size());

    } finally {

      throttled.shutdown();
    }
  }

  @Test
  void walFsyncOffSkipsForceAndShutdownClosesChannel() throws Exception {

    PluginConfig.Storage settings =
        new PluginConfig.Storage(
            "data",
            false,
            0,
            60,
            5,
            1_000_000,
            0L,
            PluginConfig.WalFsyncMode.OFF,
            1000);
    FileStorage unforced = new FileStorage(temp, settings, warnings::add);
    try {

      Report first = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
      unforced.saveReport(first).join();
      assertEquals(0L, (Long) field(unforced, "lastWalForceAt"));
      assertNotNull(field(unforced, "walChannel"));
      assertEquals(1, unforced.loadReports().join().size());

    } finally {

      unforced.shutdown();
    }

    assertNull(field(unforced, "walChannel"));
  }

  @Test
  void saveReportsKeepsNewerSnapshotOverStaleWal() {

    Report stale =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.OPEN,
            1_000L,
            1_000L,
            0L);
    Report newer =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.RESOLVED,
            1_000L,
            2_000L,
            2_000L);

    storage.saveReport(stale).join();
    storage.saveReports(List.of(newer)).join();

    assertEquals(List.of(newer), storage.loadReports().join());
    assertFalse(Files.exists(temp.resolve("data").resolve("reports.log")));
    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);
  }

  @Test
  void saveReportsKeepsNewerWalOverStaleSnapshot() {

    Report newer =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.RESOLVED,
            1_000L,
            2_000L,
            2_000L);
    Report older =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.OPEN,
            1_000L,
            1_000L,
            0L);

    storage.saveReport(newer).join();
    storage.saveReports(List.of(older)).join();

    assertEquals(List.of(newer), storage.loadReports().join());
  }

  @Test
  void saveReportsDoesNotResurrectReportDeletedInWal() {

    Report original =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.OPEN,
            1_000L,
            1_000L,
            0L);

    storage.saveReport(original).join();
    storage.deleteReport(1L).join();
    storage.saveReports(List.of(original)).join();

    assertTrue(storage.loadReports().join().isEmpty());
  }

  @Test
  void saveReportsAllowsSnapshotNewerThanWalDelete() {

    Report original =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.OPEN,
            1_000L,
            1_000L,
            0L);
    long afterDelete = System.currentTimeMillis() + 10_000L;
    Report recreated =
        TestFixtures.report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "cheating",
            ReportStatus.RESOLVED,
            1_000L,
            afterDelete,
            afterDelete);

    storage.saveReport(original).join();
    storage.deleteReport(1L).join();
    storage.saveReports(List.of(recreated)).join();

    assertEquals(List.of(recreated), storage.loadReports().join());
  }

  private static Object field(FileStorage storage, String name) throws Exception {

    java.lang.reflect.Field field = FileStorage.class.getDeclaredField(name);
    field.setAccessible(true);
    return field.get(storage);
  }

  private static Evidence sampleEvidence(long reportId) {

    return new Evidence(
        1,
        reportId,
        1_500L,
        UUID.fromString("22222222-2222-2222-2222-222222222222"),
        "Bob",
        true,
        "world",
        10.5,
        64,
        -7.25,
        90.0f,
        0.0f,
        "SURVIVAL",
        20.0,
        18,
        5,
        42,
        List.of("DIAMOND_SWORD", "STONE x3"),
        List.of("IRON_HELMET"),
        List.of(new ChatSample(1_400L, "Bob", "hello")),
        List.of(new BreakSample(1_300L, "world", 1, 64, 2, "STONE")),
        List.of(new MoveSample(1_350L, "world", 1.5, 64, 2.5, true)),
        "test");
  }
}
