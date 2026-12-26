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
import java.util.List;
import org.junit.jupiter.api.Test;

class PlayerDirectoryCacheTest {

  @Test
  void listAndFindMatchPlayerSummaryBuildForAnyOnlineSetAndQuery() {

    List<Report> reports =
        List.of(
            TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 100L),
            TestFixtures.open(2L, TestFixtures.BOB, "Bob", "bob", "chat", 200L),
            TestFixtures.report(
                3L,
                TestFixtures.ALICE,
                "Alice",
                "Carol",
                "chat",
                ReportStatus.RESOLVED,
                300L,
                400L,
                400L));

    PlayerDirectoryCache cache = new PlayerDirectoryCache();

    for (List<String> online :
        List.of(List.<String>of(), List.of("Carol", "Dave"), List.of("BOB", "Eve"))) {

      List<PlayerSummary> expectedAll = PlayerSummary.build(reports, online);

      for (String query : List.of("", " bOb ", "dave", "nobody")) {

        assertEquals(
            PlayerSummary.build(reports, online, query),
            cache.list(1L, reports, online, query),
            "online=" + online + " query=" + query);
      }

      for (String name : List.of("bob", "BOB", "Carol", "Dave", "dave", "Nobody", "")) {

        assertEquals(
            findByName(expectedAll, name),
            cache.find(1L, reports, online, name),
            "online=" + online + " name=" + name);
      }
    }
  }

  @Test
  void aggregationTracksRepositoryRevisionWhileOnlineSetVaries() {

    List<Report> initial =
        List.of(TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 100L));

    List<Report> updated =
        List.of(
            initial.get(0),
            TestFixtures.open(2L, TestFixtures.ALICE, "Alice", "Bob", "chat", 200L));

    PlayerDirectoryCache cache = new PlayerDirectoryCache();

    assertEquals(
        1,
        findByName(cache.list(1L, initial, List.of(), ""), "Bob").reportsAsTarget());

    assertEquals(
        2,
        findByName(cache.list(2L, updated, List.of("Bob"), ""), "Bob").reportsAsTarget());

    assertEquals(
        true,
        findByName(cache.list(2L, updated, List.of("Bob"), ""), "Bob").online());

    assertEquals(2, cache.list(2L, updated, List.of("Bob"), "").size());
  }

  private static PlayerSummary findByName(List<PlayerSummary> summaries, String name) {

    if (name == null || name.isBlank()) {

      return null;
    }

    for (PlayerSummary summary : summaries) {

      if (summary.name().equalsIgnoreCase(name.trim())) {

        return summary;
      }
    }

    return null;
  }
}
