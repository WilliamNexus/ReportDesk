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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.test.TestFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportRepositorySecondaryIndexTest {

  @Test
  void reporterAndResolvedIndexesStayConsistentAcrossMutations() {

    ReportRepository repository = new ReportRepository();

    Report aliceOpen =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    Report aliceResolved =
        TestFixtures.report(
            2L,
            TestFixtures.ALICE,
            "Alice",
            "Bob",
            "chat",
            ReportStatus.RESOLVED,
            2_000L,
            3_000L,
            3_000L);

    Report bobOpen =
        TestFixtures.open(3L, TestFixtures.BOB, "Bob", "BoB", "chat", 4_000L);

    repository.seed(List.of(aliceOpen, aliceResolved, bobOpen));

    assertEquals(2, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(1, repository.countResolvedByReporter(TestFixtures.ALICE));
    assertEquals(0, repository.countResolvedByReporter(TestFixtures.BOB));
    assertEquals(1, repository.countResolvedForTarget("bob"));
    assertEquals(1, repository.countResolvedForTarget("BOB"));
    assertEquals(0, repository.countResolvedForTarget("charlie"));

    assertEquals(List.of(2L, 1L), repository.byReporter(TestFixtures.ALICE).stream().map(Report::id).toList());
    assertEquals(List.of(3L), repository.byReporter(TestFixtures.BOB).stream().map(Report::id).toList());

    // Closing an open report updates both resolved indexes and the open counter.
    repository.put(
        aliceOpen.withClosed(Verdict.RESOLVED, TestFixtures.STAFF, "Staff", "ok", 5_000L));

    assertEquals(2, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(2, repository.countResolvedByReporter(TestFixtures.ALICE));
    assertEquals(2, repository.countResolvedForTarget("Bob"));
    assertEquals(1, repository.countOpenForTarget("Bob"));
    assertEquals(1, repository.openCount());

    // Reopening and deleting unwind every index cleanly.
    repository.put(
        repository
            .get(1L)
            .orElseThrow()
            .withStatus(ReportStatus.OPEN, 6_000L));

    assertEquals(1, repository.countResolvedByReporter(TestFixtures.ALICE));
    assertEquals(1, repository.countResolvedForTarget("bob"));

    repository.remove(1L);
    repository.remove(2L);

    assertEquals(0, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(0, repository.countResolvedByReporter(TestFixtures.ALICE));
    assertEquals(0, repository.countResolvedForTarget("bob"));
    assertTrue(repository.byReporter(TestFixtures.ALICE).isEmpty());

    // Reusing the same reporter/target after full removal rebuilds without drift.
    repository.put(
        TestFixtures.report(
            4L,
            TestFixtures.ALICE,
            "Alice",
            "BoB",
            "chat",
            ReportStatus.RESOLVED,
            7_000L,
            8_000L,
            8_000L));

    assertEquals(1, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(1, repository.countResolvedByReporter(TestFixtures.ALICE));
    assertEquals(1, repository.countResolvedForTarget("BOB"));
  }

  @Test
  void filterWithReporterMatchesFullScan() {

    ReportRepository repository = new ReportRepository();

    repository.seed(
        List.of(
            TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L),
            TestFixtures.report(
                2L,
                TestFixtures.ALICE,
                "Alice",
                "Charlie",
                "chat",
                ReportStatus.RESOLVED,
                2_000L,
                3_000L,
                3_000L),
            TestFixtures.open(3L, TestFixtures.BOB, "Bob", "Bob", "chat", 4_000L)));

    List<ReportFilter> filters =
        List.of(
            ReportFilter.all().withReporter(TestFixtures.ALICE),
            ReportFilter.all()
                .withReporter(TestFixtures.ALICE)
                .withStatus(ReportStatus.RESOLVED)
                .withQuery("charlie"),
            ReportFilter.all()
                .withReporter(TestFixtures.ALICE)
                .withSort(ReportFilter.SortOrder.OLDEST),
            ReportFilter.all().withReporter(TestFixtures.BOB).withCategory("chat"),
            ReportFilter.all().withReporter(UUID.randomUUID()));

    for (ReportFilter filter : filters) {

      List<Report> expected = new ArrayList<>();

      for (Report report : repository.snapshot()) {

        if (filter.matches(report)) {

          expected.add(report);
        }
      }

      expected.sort(filter.comparator());

      assertEquals(expected, repository.filter(filter), "filter=" + filter);
    }
  }

  @Test
  void putMigratesReporterIndexWhenIdIsReplacedWithDifferentReporter() {

    ReportRepository repository = new ReportRepository();

    repository.put(TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L));

    assertEquals(1, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(0, repository.countByReporter(TestFixtures.BOB));

    repository.put(TestFixtures.open(1L, TestFixtures.BOB, "Bob", "Bob", "cheating", 2_000L));

    assertEquals(0, repository.countByReporter(TestFixtures.ALICE));
    assertEquals(1, repository.countByReporter(TestFixtures.BOB));
    assertEquals(List.of(1L), repository.byReporter(TestFixtures.BOB).stream().map(Report::id).toList());
  }
}
