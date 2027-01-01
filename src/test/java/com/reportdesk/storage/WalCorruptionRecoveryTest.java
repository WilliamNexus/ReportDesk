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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Report;
import com.reportdesk.test.TestFixtures;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * E3 high-value regression: torn or malformed write-ahead log lines must never discard healthy
 * entries, and a subsequent save must recover cleanly on the next startup.
 */
class WalCorruptionRecoveryTest {

  @TempDir Path temp;

  private final List<String> warnings = new ArrayList<>();

  private FileStorage openStorage() {
    PluginConfig.Storage settings =
        new PluginConfig.Storage("data", false, 0, 60, 5, 1_000_000, 0L);
    return new FileStorage(temp, settings, warnings::add);
  }

  private Path wal() {
    return temp.resolve("data").resolve("reports.log");
  }

  private static Map<Long, Report> byId(List<Report> reports) {
    return reports.stream().collect(Collectors.toMap(Report::id, r -> r));
  }

  private static String line(long id, String target, long updatedAt) {
    return "{\"id\":"
        + id
        + ",\"reporterUuid\":\""
        + TestFixtures.ALICE
        + "\",\"reporterName\":\"Alice\",\"targetName\":\""
        + target
        + "\",\"reason\":\"cheating\",\"status\":\"OPEN\",\"priority\":\"NORMAL\","
        + "\"createdAt\":"
        + updatedAt
        + ",\"updatedAt\":"
        + updatedAt
        + "}";
  }

  @Test
  void tornFinalWalLineIsDroppedAndLaterSaveRecovers() throws IOException {
    FileStorage first = openStorage();
    try {
      first.saveReport(TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L))
          .join();
      first.saveReport(TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Carl", "hacking", 1_100L))
          .join();
    } finally {
      first.shutdown();
    }

    // Snapshot holds ids 1 and 2. Simulate a crash after one complete WAL append and halfway
    // through a second append (unterminated final line).
    Files.writeString(
        wal(),
        line(3L, "Dave", 1_200L) + "\n" + "{\"id\":4,\"targetName\":\"Bro",
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND);

    FileStorage second = openStorage();
    try {
      Map<Long, Report> recovered = byId(second.loadReports().join());
      assertEquals(3, recovered.size());
      assertTrue(recovered.containsKey(1L));
      assertTrue(recovered.containsKey(2L));
      assertEquals("Dave", recovered.get(3L).targetName());
    } finally {
      second.shutdown();
    }

    // Next startup with a fresh append after the torn bytes: the corrupt line is skipped and the
    // newly committed report is preserved together with the snapshot and earlier WAL entry.
    FileStorage third = openStorage();
    try {
      third.saveReport(TestFixtures.open(5L, TestFixtures.ALICE, "Alice", "Eve", "spam", 1_300L))
          .join();
    } finally {
      third.shutdown();
    }

    FileStorage fourth = openStorage();
    try {
      Map<Long, Report> recovered = byId(fourth.loadReports().join());
      assertEquals(4, recovered.size());
      assertTrue(recovered.containsKey(1L));
      assertTrue(recovered.containsKey(2L));
      assertEquals("Dave", recovered.get(3L).targetName());
      assertEquals("Eve", recovered.get(5L).targetName());
    } finally {
      fourth.shutdown();
    }
    assertTrue(warnings.stream().anyMatch(w -> w.contains("write-ahead log")));
  }

  @Test
  void malformedLinesBetweenHealthyEntriesDoNotAbortReplay() throws IOException {
    FileStorage first = openStorage();
    try {
      first.saveReport(TestFixtures.open(10L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L))
          .join();
      first.saveReport(TestFixtures.open(11L, TestFixtures.ALICE, "Alice", "Carl", "hacking", 1_100L))
          .join();
    } finally {
      first.shutdown();
    }

    Files.write(
        wal(),
        List.of(
            line(12L, "Dave", 1_200L),
            "{not valid json at all",
            "[]",
            line(13L, "Eve", 1_300L)),
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND);

    FileStorage second = openStorage();
    try {
      Map<Long, Report> recovered = byId(second.loadReports().join());
      assertEquals(4, recovered.size());
      assertTrue(recovered.containsKey(10L));
      assertTrue(recovered.containsKey(11L));
      assertEquals("Dave", recovered.get(12L).targetName());
      assertEquals("Eve", recovered.get(13L).targetName());
    } finally {
      second.shutdown();
    }
    assertTrue(warnings.stream().anyMatch(w -> w.contains("write-ahead log")));
  }
}
