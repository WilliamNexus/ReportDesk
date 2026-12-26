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
package com.reportdesk.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.reportdesk.test.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportAggregateCacheTest {

  private static final long DAY = TrendStats.MILLISECONDS_PER_DAY * 20_000L;

  @Test
  void statsAreRevisionKeyedAndRefreshWhenSlaDeadlinePasses() {

    Report pending =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", DAY)
            .withPriority(ReportPriority.NORMAL, DAY + 10_000L, DAY);

    ReportAggregateCache cache = new ReportAggregateCache();

    ReportAggregateCache.StatsSnapshot before =
        cache.stats(1L, List.of(pending), DAY + 5_000L);

    assertEquals(1, before.stats().total());
    assertEquals(0, before.overdue());
    assertEquals(DAY + 10_000L, before.nextDueAt());

    // Same revision and no deadline crossed: the exact same immutable snapshot is reused.
    assertSame(before, cache.stats(1L, List.of(pending), DAY + 9_000L));

    // Crossing the captured SLA deadline forces a recomputation without any mutation.
    ReportAggregateCache.StatsSnapshot after =
        cache.stats(1L, List.of(pending), DAY + 11_000L);

    assertNotSame(before, after);
    assertEquals(1, after.overdue());

    // Any repository mutation invalidates immediately, with no time-based staleness.
    Report resolved =
        pending.withClosed(Verdict.RESOLVED, TestFixtures.STAFF, "Staff", "ok", DAY + 12_000L);

    ReportAggregateCache.StatsSnapshot mutated =
        cache.stats(2L, List.of(resolved), DAY + 5_000L);

    assertNotSame(before, mutated);
    assertEquals(1, mutated.stats().resolved());
  }

  @Test
  void trendIsKeyedByRevisionDaysAndUtcDay() {

    Report report =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", DAY + 1_000L);

    ReportAggregateCache cache = new ReportAggregateCache();

    TrendStats.Trend first = cache.trend(1L, List.of(report), 7, DAY + 1_000L);

    assertSame(first, cache.trend(1L, List.of(report), 7, DAY + 2_000L));
    assertNotSame(first, cache.trend(1L, List.of(report), 14, DAY + 2_000L));
    assertNotSame(first, cache.trend(2L, List.of(report), 7, DAY + 2_000L));
    assertNotSame(
        first, cache.trend(1L, List.of(report), 7, DAY + TrendStats.MILLISECONDS_PER_DAY));
  }

  @Test
  void computeWithOverduePreservesComputeStatsAndOverdueDefinition() {

    Report pending =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", DAY)
            .withPriority(ReportPriority.NORMAL, DAY + 10_000L, DAY);

    Report resolved =
        TestFixtures.report(
            2L,
            TestFixtures.BOB,
            "Bob",
            "Charlie",
            "chat",
            ReportStatus.RESOLVED,
            DAY + 2_000L,
            DAY + 3_000L,
            DAY + 3_000L);

    List<Report> reports = List.of(pending, resolved);

    assertEquals(ReportStats.compute(reports), ReportStats.computeWithOverdue(reports, DAY).stats());

    long now = DAY + 11_000L;

    int expectedOverdue = 0;

    for (Report report : reports) {

      if (report.isOverdue(now)) {

        expectedOverdue++;
      }
    }

    assertEquals(expectedOverdue, ReportStats.computeWithOverdue(reports, now).overdue());
  }
}
