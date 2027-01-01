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

package com.reportdesk.perf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.BulkClosePlan;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.SlaStats;
import com.reportdesk.core.Verdict;
import com.reportdesk.test.TestFixtures;
import com.reportdesk.web.WebAggregates;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * E3 in-memory performance baseline. These tests use generous upper bounds (seconds, not
 * milliseconds) so they catch an accidental O(n^2) regression or cache bypass on a busy server
 * without becoming flaky under CI load. Every benchmark also asserts the exact computed result so
 * a fast-but-wrong shortcut cannot pass.
 */
class PerformanceBaselineTest {

  private static final int REPORT_COUNT = 5_000;
  private static final long GENEROUS_LIMIT_MILLIS = 3_000L;

  private static List<Report> sampleReports() {
    List<Report> reports = new ArrayList<>(REPORT_COUNT);
    for (int i = 1; i <= REPORT_COUNT; i++) {
      ReportStatus status = i % 2 == 0 ? ReportStatus.OPEN : ReportStatus.RESOLVED;
      UUID reporter = i % 10 == 0 ? TestFixtures.BOB : TestFixtures.ALICE;
      String target = "Target-" + (i % 50);
      reports.add(
          TestFixtures.report(
              (long) i,
              reporter,
              reporter.equals(TestFixtures.ALICE) ? "Alice" : "Bob",
              target,
              "cheating",
              status,
              1_000L + i,
              1_000L + i,
              1_000L + i));
    }
    return reports;
  }

  @Test
  void repositoryFilterPageAndSecondaryIndexStayBoundedAtFiveThousandReports() {
    List<Report> reports = sampleReports();
    ReportRepository repository = new ReportRepository();
    long start = System.nanoTime();
    repository.seed(reports);

    List<Report> open = repository.filter(ReportFilter.ofStatus(ReportStatus.OPEN));
    Page<Report> page = repository.page(ReportFilter.all(), 7, 20);
    int byReporter = repository.byReporter(TestFixtures.ALICE).size();
    long elapsed = (System.nanoTime() - start) / 1_000_000L;

    assertEquals(REPORT_COUNT, repository.size());
    assertEquals(2_500, open.size());
    assertEquals(20, page.items().size());
    assertEquals(250, page.totalPages());
    assertEquals(4_500, byReporter);
    assertTrue(
        elapsed < GENEROUS_LIMIT_MILLIS,
        "5k-report seed/filter/page/index took " + elapsed + "ms");
  }

  @Test
  void webAggregateSinglePassAndRevisionCacheStayBounded() {
    List<Report> reports = sampleReports();
    WebAggregates aggregates = new WebAggregates();
    long start = System.nanoTime();
    WebAggregates.Snapshot first = aggregates.get(1L, reports, 5_000L);
    WebAggregates.Snapshot cached = aggregates.get(1L, reports, 5_000L);
    WebAggregates.Snapshot nextRevision = aggregates.get(2L, reports, 5_000L);
    long elapsed = (System.nanoTime() - start) / 1_000_000L;

    assertSame(first, cached, "unchanged revision must reuse the cached snapshot");
    assertEquals(1L, first.revision());
    assertEquals(2L, nextRevision.revision());
    assertEquals(2_500, first.stats().get("open"));
    assertEquals(2_500, first.stats().get("resolved"));
    assertEquals(50, first.targets().size());
    assertTrue(elapsed < GENEROUS_LIMIT_MILLIS, "5k-report aggregation took " + elapsed + "ms");
  }

  @Test
  void slaAndBulkClosePlanningStayBounded() {
    List<Report> reports = sampleReports();
    ReportRepository repository = new ReportRepository();
    repository.seed(reports);

    long start = System.nanoTime();
    List<Report> withDeadlines =
        reports.stream()
            .map(r -> r.withPriority(com.reportdesk.core.ReportPriority.NORMAL, 5_000L, 1_000L))
            .toList();
    SlaStats.SlaReport sla = SlaStats.compute(withDeadlines, 100_000_000L);
    List<Long> ids = new ArrayList<>();
    for (int i = 1; i <= REPORT_COUNT; i++) {
      ids.add((long) i);
    }
    BulkClosePlan.Plan plan =
        BulkClosePlan.plan(
            repository, ids, 100, Verdict.RESOLVED, TestFixtures.ALICE, "Alice", "", 9_000L);
    long elapsed = (System.nanoTime() - start) / 1_000_000L;

    assertEquals(2_500, sla.totalOverdue());
    assertEquals(50, plan.toClose().size(), "only OPEN reports in the capped slice are closable");
    assertEquals(50, plan.skipped(), "RESOLVED reports in the capped slice must be skipped");
    assertTrue(plan.capped(), "bulk cap must remain enforced at scale");
    assertTrue(elapsed < GENEROUS_LIMIT_MILLIS, "5k-report SLA/bulk planning took " + elapsed + "ms");
  }
}
