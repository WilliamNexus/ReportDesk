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
package com.reportdesk.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.test.TestFixtures;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebAggregatesTest {

  private static List<Report> sampleReports() {
    return List.of(
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L),
        TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Bob", "chat", 2_000L),
        TestFixtures.report(
            3L,
            TestFixtures.ALICE,
            "Alice",
            "Charlie",
            "cheating",
            ReportStatus.RESOLVED,
            3_000L,
            5_000L,
            5_000L));
  }

  @Test
  void singlePassStatsAndDirectoryMatchConsoleContract() {
    WebAggregates.Snapshot snapshot = WebAggregates.compute(7L, sampleReports());

    assertEquals(7L, snapshot.revision());
    assertEquals(3, snapshot.stats().get("total"));
    assertEquals(2, snapshot.stats().get("open"));
    assertEquals(1, snapshot.stats().get("resolved"));
    assertEquals(1, snapshot.stats().get("closed"));
    assertEquals(0, snapshot.stats().get("overdue"));
    assertEquals(2_000L, snapshot.stats().get("avg"));
    assertEquals(Map.of("cheating", 2, "chat", 1), snapshot.stats().get("byCat"));
    assertEquals(Map.of("Bob", 2, "Charlie", 1), snapshot.stats().get("byTarget"));

    List<Map<String, Object>> players = snapshot.players();
    assertEquals(3, players.size());
    assertEquals("Bob", players.get(0).get("name"));
    assertEquals(2, players.get(0).get("asTarget"));
    assertEquals(1, players.get(0).get("asReporter"));
    assertEquals(2, players.get(0).get("open"));
    assertEquals(0, players.get(0).get("resolved"));
    assertEquals(2_000L, players.get(0).get("last"));
    assertEquals(74, players.get(0).get("trust"));
    assertEquals(false, players.get(0).get("online"));

    assertEquals("Charlie", players.get(1).get("name"));
    assertEquals(1, players.get(1).get("resolved"));
    assertEquals(92, players.get(1).get("trust"));

    assertEquals("Alice", players.get(2).get("name"));
    assertEquals(2, players.get(2).get("asReporter"));
    assertEquals(100, players.get(2).get("trust"));
  }

  @Test
  void targetSummariesMergeCaseInsensitivelyAndTrackOpenCount() {
    WebAggregates.Snapshot snapshot =
        WebAggregates.compute(
            1L,
            List.of(
                TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L),
                TestFixtures.open(2L, TestFixtures.BOB, "Bob", "BOB", "chat", 2_000L),
                TestFixtures.report(
                    3L,
                    TestFixtures.ALICE,
                    "Alice",
                    "Charlie",
                    "cheating",
                    ReportStatus.RESOLVED,
                    3_000L,
                    5_000L,
                    5_000L)));

    assertEquals(new WebAggregates.TargetSummary(2, 2, 2_000L), snapshot.targets().get("bob"));
    assertEquals(new WebAggregates.TargetSummary(1, 0, 3_000L), snapshot.targets().get("charlie"));
    assertEquals(2, snapshot.targets().size());
    assertEquals(Map.of("Bob", 1, "BOB", 1, "Charlie", 1), snapshot.stats().get("byTarget"));
  }

  @Test
  void cacheReusesSnapshotUntilRevisionChangesAndIsImmutable() {
    WebAggregates aggregates = new WebAggregates();

    WebAggregates.Snapshot first = aggregates.get(10L, sampleReports());
    WebAggregates.Snapshot cached = aggregates.get(10L, List.of());

    assertSame(first, cached, "same revision must reuse the cached snapshot");
    assertEquals(3, cached.stats().get("total"));

    assertThrows(UnsupportedOperationException.class, () -> cached.stats().put("extra", 1));
    assertThrows(UnsupportedOperationException.class, () -> cached.players().clear());

    WebAggregates.Snapshot updated =
        aggregates.get(
            11L,
            List.of(
                TestFixtures.open(4L, TestFixtures.ALICE, "Alice", "Dave", "other", 4_000L)));

    assertNotSame(first, updated, "a new revision must recompute");
    assertEquals(1, updated.stats().get("total"));
    assertEquals(11L, updated.revision());
  }

  @Test
  void cacheExpiresWhenSlaDeadlinePassesWithoutRepositoryMutation() {
    Report due =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L)
            .withPriority(ReportPriority.HIGH, 10_000L, 1_000L);
    WebAggregates aggregates = new WebAggregates();

    WebAggregates.Snapshot before = aggregates.get(5L, List.of(due), 9_000L);
    assertEquals(0, before.stats().get("overdue"));
    assertEquals(10_000L, before.nextDueAt());
    assertSame(before, aggregates.get(5L, List.of(due), 9_500L));

    WebAggregates.Snapshot after = aggregates.get(5L, List.of(due), 10_001L);
    assertNotSame(before, after);
    assertEquals(1, after.stats().get("overdue"));
    assertEquals(0L, after.nextDueAt());
  }

  @Test
  void emptyAndNullInputsProduceSafeZeroedSnapshot() {
    WebAggregates.Snapshot empty = WebAggregates.compute(0L, null);

    assertEquals(0, empty.stats().get("total"));
    assertEquals(0L, empty.stats().get("avg"));
    assertEquals(List.of(), empty.players());
    assertEquals(Map.of(), empty.targets());
  }
}
