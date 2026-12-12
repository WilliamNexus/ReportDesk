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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.test.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportFilterTest {

  @Test
  void changingStatusPreservesCategoryQueryClaimAndSort() {

    ReportFilter filter =
        ReportFilter.all()
            .withStatus(ReportStatus.OPEN)
            .withCategory("chat")
            .withQuery("bob")
            .withClaimedBy(TestFixtures.STAFF)
            .withSort(ReportFilter.SortOrder.OLDEST);

    ReportFilter cleared = filter.withStatus(null);

    assertTrue(cleared.statuses().isEmpty());

    assertEquals("chat", cleared.category());

    assertEquals("bob", cleared.query());

    assertEquals(TestFixtures.STAFF, cleared.claimedBy());

    assertEquals(ReportFilter.SortOrder.OLDEST, cleared.sort());
  }

  @Test
  void reporterFilterRestrictsMatchesToOneReportersReports() {

    Report aliceOpen = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L);

    Report bobOpen = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "grief", 1_000L);

    ReportFilter aliceOnly = ReportFilter.all().withReporter(TestFixtures.ALICE);

    assertTrue(aliceOnly.matches(aliceOpen));

    assertFalse(aliceOnly.matches(bobOpen));

    assertFalse(ReportFilter.all().withReporter(TestFixtures.STAFF).matches(aliceOpen));
  }

  @Test
  void reporterSurvivesEveryFilterTransformation() {

    ReportFilter base = ReportFilter.all().withReporter(TestFixtures.ALICE);

    assertTrue(base.withStatus(ReportStatus.OPEN).reporter().equals(TestFixtures.ALICE));

    assertTrue(base.withCategory("chat").reporter().equals(TestFixtures.ALICE));

    assertTrue(base.withQuery("bob").reporter().equals(TestFixtures.ALICE));

    assertTrue(base.withClaimedBy(TestFixtures.STAFF).reporter().equals(TestFixtures.ALICE));

    assertTrue(
        base.withSort(ReportFilter.SortOrder.OLDEST).reporter().equals(TestFixtures.ALICE));

    assertTrue(
        base.withPriority(ReportPriority.HIGH).reporter().equals(TestFixtures.ALICE));

    assertTrue(base.withOverdueOnly(true).reporter().equals(TestFixtures.ALICE));

    assertTrue(base.cycleStatus().reporter().equals(TestFixtures.ALICE));

    assertTrue(base.cyclePriority().reporter().equals(TestFixtures.ALICE));

    // The admin-facing factories stay reporter-free.
    assertNull(ReportFilter.all().reporter());

    assertNull(ReportFilter.ofStatus(ReportStatus.OPEN).reporter());
  }

  @Test
  void completedFilterMatchesOnlyReportsSatisfyingEveryField() {

    ReportFilter filter =
        ReportFilter.all().withStatus(ReportStatus.OPEN).withCategory("cheating").withQuery("bob");

    assertTrue(
        filter.matches(
            TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L)));

    assertFalse(
        filter.matches(TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L)));

    assertFalse(
        filter.matches(
            TestFixtures.open(3L, TestFixtures.ALICE, "Alice", "Charlie", "cheating", 1_000L)));
  }

  @Test
  void sortComparatorOrdersByCreationTimeThenId() {

    Report early = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L);

    Report late = TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 2_000L);

    Report sameTime = TestFixtures.open(3L, TestFixtures.ALICE, "Alice", "Bob", "chat", 2_000L);

    List<Report> newest = new java.util.ArrayList<>(List.of(early, late, sameTime));

    newest.sort(ReportFilter.all().comparator());

    assertEquals(List.of(3L, 2L, 1L), newest.stream().map(Report::id).toList());

    List<Report> oldest = new java.util.ArrayList<>(List.of(late, sameTime, early));

    oldest.sort(ReportFilter.all().withSort(ReportFilter.SortOrder.OLDEST).comparator());

    assertEquals(List.of(1L, 2L, 3L), oldest.stream().map(Report::id).toList());
  }

  @Test
  void priorityAndOverdueFiltersMatchReports() {

    Report low = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L);

    Report urgent =
        TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 2_000L)
            .withPriority(ReportPriority.URGENT, System.currentTimeMillis() - 60_000L, 2_000L);

    ReportFilter priorityFilter = ReportFilter.all().withPriority(ReportPriority.URGENT);

    assertFalse(priorityFilter.matches(low));

    assertTrue(priorityFilter.matches(urgent));

    ReportFilter overdueFilter = ReportFilter.all().withOverdueOnly(true);

    assertFalse(overdueFilter.matches(low));

    assertTrue(overdueFilter.matches(urgent));

    assertEquals(
        ReportPriority.LOW, ReportFilter.all().cyclePriority().priorities().iterator().next());

    assertEquals(
        ReportPriority.URGENT,
        ReportFilter.all()
            .withPriority(ReportPriority.HIGH)
            .cyclePriority()
            .priorities()
            .iterator()
            .next());

    assertTrue(
        ReportFilter.all()
            .withPriority(ReportPriority.URGENT)
            .cyclePriority()
            .priorities()
            .isEmpty());
  }

  @Test
  void prioritySortKeepsHigherPriorityFirstThenNewest() {

    Report low = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 3_000L);

    Report highOld =
        TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L)
            .withPriority(ReportPriority.HIGH, 0L, 1_000L);

    Report highNew =
        TestFixtures.open(3L, TestFixtures.ALICE, "Alice", "Bob", "chat", 2_000L)
            .withPriority(ReportPriority.HIGH, 0L, 2_000L);

    List<Report> reports = new java.util.ArrayList<>(List.of(low, highOld, highNew));

    reports.sort(ReportFilter.all().withSort(ReportFilter.SortOrder.PRIORITY).comparator());

    assertEquals(List.of(3L, 2L, 1L), reports.stream().map(Report::id).toList());
  }

  @Test
  void priorityQueryMatchesPriorityId() {

    Report urgent =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L)
            .withPriority(ReportPriority.URGENT, 0L, 1_000L);

    assertTrue(ReportFilter.all().withQuery("urgent").matches(urgent));

    assertFalse(ReportFilter.all().withQuery("low").matches(urgent));
  }

  @Test
  void smartSortKeepsHighestScoreFirstThenNewest() {

    Report highScore =
        TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "chat", 1_000L)
            .withSmartScore(90);

    Report lowScore =
        TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 2_000L)
            .withSmartScore(10);

    Report unscored = TestFixtures.open(3L, TestFixtures.ALICE, "Alice", "Bob", "chat", 3_000L);

    Report highScoreNewer =
        TestFixtures.open(4L, TestFixtures.ALICE, "Alice", "Bob", "chat", 4_000L)
            .withSmartScore(90);

    List<Report> reports = new java.util.ArrayList<>(List.of(lowScore, unscored, highScore, highScoreNewer));

    reports.sort(ReportFilter.all().withSort(ReportFilter.SortOrder.SMART).comparator());

    // Highest score first; within a score the newest wins; unscored (0) sinks to the end.

    assertEquals(List.of(4L, 1L, 2L, 3L), reports.stream().map(Report::id).toList());
  }
}
