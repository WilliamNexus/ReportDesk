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

import com.reportdesk.test.TestFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportRepositoryPageEquivalenceTest {

  @Test
  void boundedTopKPageMatchesFullFilterAndSliceForAllSortOrders() {

    ReportRepository repository = new ReportRepository();

    List<Report> seeded = new ArrayList<>();

    UUID[] reporters = {TestFixtures.ALICE, TestFixtures.BOB, TestFixtures.STAFF};

    String[] categories = {"cheating", "chat", "grief"};

    for (int i = 1; i <= 48; i++) {

      long createdAt = 1_000L + (i / 2) * 100L; // deliberate ties

      ReportPriority priority = ReportPriority.values()[i % ReportPriority.values().length];

      Report report =
          TestFixtures.open(
                  i,
                  reporters[i % reporters.length],
                  "Player" + (i % reporters.length),
                  "Target" + (i % 7),
                  categories[i % categories.length],
                  createdAt)
              .withPriority(priority, 0L, createdAt)
              .withSmartScore((i * 7) % 60);

      seeded.add(i % 5 == 0 ? report.withStatus(ReportStatus.CLAIMED, createdAt + 1L) : report);
    }

    repository.seed(seeded);

    List<ReportFilter> filters =
        List.of(
            ReportFilter.all(),
            ReportFilter.all().withSort(ReportFilter.SortOrder.OLDEST),
            ReportFilter.all().withSort(ReportFilter.SortOrder.PRIORITY),
            ReportFilter.all().withSort(ReportFilter.SortOrder.SMART),
            ReportFilter.all().withReporter(TestFixtures.ALICE),
            ReportFilter.all()
                .withReporter(TestFixtures.BOB)
                .withStatus(ReportStatus.OPEN)
                .withCategory("chat"),
            new ReportFilter(
                    Set.of(ReportStatus.OPEN, ReportStatus.CLAIMED),
                    "",
                    "target3",
                    null,
                    ReportFilter.SortOrder.NEWEST),
            ReportFilter.all().withReporter(UUID.randomUUID()));

    for (ReportFilter filter : filters) {

      for (int size : new int[] {1, 5, 12, 60}) {

        for (int requestedPage : new int[] {-1, 1, 2, 4, 99}) {

          Page<Report> expected = Page.of(repository.filter(filter), requestedPage, size);

          assertEquals(
              expected,
              repository.page(filter, requestedPage, size),
              "filter=" + filter + " size=" + size + " page=" + requestedPage);
        }
      }
    }
  }

  @Test
  void emptyRepositoryAndNullFilterReturnEmptyPage() {

    Page<Report> page = new ReportRepository().page(null, 3, 10);

    assertEquals(0, page.totalItems());
    assertEquals(1, page.page());
    assertEquals(1, page.totalPages());
    assertEquals(List.of(), page.items());
  }
}
