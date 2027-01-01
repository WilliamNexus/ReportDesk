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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.test.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure aggregation tests for the {@code /reports metrics} health view (roadmap R1). */
class HealthMetricsServiceTest {

  @Test
  void countsCreationsAndClosingsInsideThe24hWindow() {

    long now = 1_000_000_000_000L;

    Report freshOpen = TestFixtures.open(1, TestFixtures.ALICE, "Alice", "Bob", "chat", now - 1_000L);

    Report oldOpen =
        TestFixtures.open(2, TestFixtures.ALICE, "Alice", "Bob", "chat", now - 25L * 3_600_000L);

    Report freshClosed =
        TestFixtures.report(
            3,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "chat",
            ReportStatus.RESOLVED,
            now - 2L * 3_600_000L,
            now - 3_600_000L,
            now - 3_600_000L);

    Report oldClosed =
        TestFixtures.report(
            4,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "chat",
            ReportStatus.RESOLVED,
            now - 72L * 3_600_000L,
            now - 48L * 3_600_000L,
            now - 48L * 3_600_000L);

    HealthMetricsService.Snapshot snapshot =
        HealthMetricsService.aggregateReports(
            List.of(freshOpen, oldOpen, freshClosed, oldClosed), now, 0);

    assertEquals(2L, snapshot.createdLast24h(), "fresh open + fresh closed created within 24h");

    assertEquals(1L, snapshot.closedLast24h(), "only the freshly closed report counts");

    assertEquals(2, snapshot.open(), "both open reports are non-terminal");

    assertEquals(0, snapshot.overdue(), "no SLA deadlines configured");
  }

  @Test
  void overdueMatchesSlaStatsSemantics() {

    long now = 2_000_000_000_000L;

    // Overdue: non-terminal with a passed deadline (same rule as SlaStats.compute).
    Report overdue =
        new Report(
            1,
            TestFixtures.ALICE,
            "Alice",
            null,
            "Bob",
            "chat",
            "detail",
            ReportStatus.OPEN,
            now - 10_000L,
            now - 10_000L,
            null,
            "",
            0L,
            null,
            "",
            0L,
            "",
            "",
            List.of(),
            null,
            false,
            "test",
            com.reportdesk.core.ReportPriority.HIGH,
            now - 5_000L,
            0L,
            List.of(),
            0L,
            List.of(),
            0,
            "",
            "",
            "");

    // Deadline not yet passed.
    Report inTime =
        new Report(
            2,
            TestFixtures.ALICE,
            "Alice",
            null,
            "Bob",
            "chat",
            "detail",
            ReportStatus.CLAIMED,
            now - 10_000L,
            now - 10_000L,
            null,
            "",
            0L,
            null,
            "",
            0L,
            "",
            "",
            List.of(),
            null,
            false,
            "test",
            com.reportdesk.core.ReportPriority.NORMAL,
            now + 60_000L,
            0L,
            List.of(),
            0L,
            List.of(),
            0,
            "",
            "",
            "");

    // Terminal: never overdue even with a passed deadline.
    Report closedOverdue =
        new Report(
            3,
            TestFixtures.ALICE,
            "Alice",
            null,
            "Bob",
            "chat",
            "detail",
            ReportStatus.RESOLVED,
            now - 10_000L,
            now - 10_000L,
            null,
            "",
            0L,
            null,
            "",
            now - 1_000L,
            "",
            "",
            List.of(),
            null,
            false,
            "test",
            com.reportdesk.core.ReportPriority.NORMAL,
            now - 5_000L,
            0L,
            List.of(),
            0L,
            List.of(),
            0,
            "",
            "",
            "");

    HealthMetricsService.Snapshot snapshot =
        HealthMetricsService.aggregateReports(List.of(overdue, inTime, closedOverdue), now, 0);

    assertEquals(1, snapshot.overdue(), "only the open report past its deadline is overdue");

    assertEquals(2, snapshot.open(), "closed report is not open");

    // Cross-check against SlaStats on the same input: the metric must not drift.
    var sla = com.reportdesk.core.SlaStats.compute(List.of(overdue, inTime, closedOverdue), now);

    assertEquals(sla.totalOverdue(), snapshot.overdue());
  }

  @Test
  void nullReportsAndEmptyCollectionsAreSafe() {

    long now = 3_000_000_000_000L;

    HealthMetricsService.Snapshot empty = HealthMetricsService.aggregateReports(List.of(), now, 7);

    assertEquals(0L, empty.createdLast24h());

    assertEquals(0L, empty.closedLast24h());

    assertEquals(0, empty.open());

    assertEquals(0, empty.overdue());

    assertEquals(7, empty.watchedTargets());

    HealthMetricsService.Snapshot withNull =
        HealthMetricsService.aggregateReports(java.util.Arrays.asList((Report) null), now, 0);

    assertEquals(0L, withNull.createdLast24h());
  }

  @Test
  void byteFormattingIsStableAndMonotonic() {

    assertEquals("0 B", HealthMetricsService.formatBytes(0L));

    assertEquals("0 B", HealthMetricsService.formatBytes(-5L));

    assertEquals("512 B", HealthMetricsService.formatBytes(512L));

    String kib = HealthMetricsService.formatBytes(2048L);

    assertTrue(kib.endsWith("KiB"), () -> "expected KiB suffix, got " + kib);

    String mib = HealthMetricsService.formatBytes(5L * 1024L * 1024L);

    assertTrue(mib.endsWith("MiB"), () -> "expected MiB suffix, got " + mib);

    String gib = HealthMetricsService.formatBytes(3L * 1024L * 1024L * 1024L);

    assertTrue(gib.endsWith("GiB"), () -> "expected GiB suffix, got " + gib);
  }
}
