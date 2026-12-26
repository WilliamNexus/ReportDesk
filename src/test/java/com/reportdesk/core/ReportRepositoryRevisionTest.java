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

import com.reportdesk.test.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportRepositoryRevisionTest {

  @Test
  void revisionTracksMutationsAndIsStableOnSeedNoop() {
    ReportRepository repository = new ReportRepository();
    assertEquals(0L, repository.revision());

    Report one = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);
    Report two = TestFixtures.open(2L, TestFixtures.BOB, "Bob", "Charlie", "chat", 2_000L);
    repository.seed(List.of(one, two));
    assertEquals(2L, repository.revision());

    // Re-seeding existing ids does not change the repository contents.
    repository.seed(List.of(one));
    assertEquals(2L, repository.revision());

    repository.put(one.withStatus(ReportStatus.CLAIMED, 2_000L));
    assertEquals(3L, repository.revision());

    assertFalse(repository.remove(404L));
    assertEquals(3L, repository.revision());

    repository.remove(2L);
    assertEquals(4L, repository.revision());
  }

  @Test
  void secondaryIndexesReturnToZeroAndRebuildCleanly() {
    ReportRepository repository = new ReportRepository();
    Report one = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob", "cheating", 1_000L);

    repository.put(one);
    assertEquals(1, repository.countForTarget("Bob"));
    assertEquals(1, repository.countOpenForTarget("bob"));
    assertEquals(1, repository.openCount());

    repository.put(one.withStatus(ReportStatus.RESOLVED, 2_000L));
    assertEquals(1, repository.countForTarget("Bob"));
    assertEquals(0, repository.countOpenForTarget("Bob"));
    assertEquals(0, repository.openCount());

    repository.remove(1L);
    assertEquals(0, repository.countForTarget("Bob"));
    assertEquals(0, repository.countOpenForTarget("Bob"));
    assertEquals(0, repository.openCount());
    assertEquals(0, repository.size());

    // Reusing the same target after full removal must rebuild both indexes without drift.
    repository.put(TestFixtures.open(2L, TestFixtures.BOB, "Bob", "BoB", "chat", 3_000L));
    assertEquals(1, repository.countForTarget("Bob"));
    assertEquals(1, repository.countOpenForTarget("bob"));
    assertEquals(1, repository.openCount());
  }
}
