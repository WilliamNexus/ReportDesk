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

package com.reportdesk.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.ReportRepository;
import com.reportdesk.test.TestFixtures;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NetworkIdGeneratorTest {

  @Test
  void distinctNodesProduceDisjointPositiveIdsBelowSafeIntegerLimit() {
    ReportRepository repository = new ReportRepository();
    NetworkIdGenerator a = new NetworkIdGenerator("node-a");
    NetworkIdGenerator b = new NetworkIdGenerator("node-b");

    Set<Long> seen = new HashSet<>();
    for (int i = 0; i < 500; i++) {
      long idA = a.nextId(repository);
      long idB = b.nextId(repository);
      assertTrue(idA > 0L && idA < (1L << 52));
      assertTrue(idB > 0L && idB < (1L << 52));
      assertNotEquals(idA, idB);
      assertTrue(seen.add(idA));
      assertTrue(seen.add(idB));
      repository.put(TestFixtures.open(idA, TestFixtures.ALICE, "Alice", "Bob", "chat", 1L));
    }
  }

  @Test
  void resumesAboveExistingLowSequenceForSameNodePrefix() {
    ReportRepository repository = new ReportRepository();
    NetworkIdGenerator firstRun = new NetworkIdGenerator("Surv-1");
    long first = firstRun.nextId(repository);
    long second = firstRun.nextId(repository);
    assertEquals(first + 1L, second);

    // Simulate restart on a different machine loading a persisted report from the same nodeId.
    ReportRepository reloaded = new ReportRepository();
    reloaded.seed(java.util.List.of(TestFixtures.open(
        first, TestFixtures.ALICE, "Alice", "Bob", "chat", 1L)));
    NetworkIdGenerator secondRun = new NetworkIdGenerator("SURV-1");
    long afterRestart = secondRun.nextId(reloaded);
    assertTrue(afterRestart > first, "restart must not re-allocate an id already on disk");
    assertEquals(first >> 32, afterRestart >> 32);
  }

  @Test
  void repositoryIdSupplierIsOptInAndRestorable() {
    ReportRepository repository = new ReportRepository();
    assertEquals(1L, repository.nextId());
    assertEquals(2L, repository.nextId());

    repository.setIdSupplier(() -> 42L);
    assertEquals(42L, repository.nextId());

    repository.setIdSupplier(null);
    assertEquals(3L, repository.nextId(), "clearing supplier restores original sequential counter");
  }
}
