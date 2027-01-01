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

package com.reportdesk.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.AuditEntry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Verifies off-main-thread multi-dimensional audit queries and correct pagination (R6). */
class AuditStorageQueryTest {

  @TempDir Path temp;

  private static AuditEntry entry(long at, String actor, String action, AuditEntry.ActorType type) {
    return new AuditEntry(
        at,
        UUID.nameUUIDFromBytes((actor + action).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        actor,
        action,
        7L,
        "detail-" + action,
        type);
  }

  @Test
  void queryFiltersAndPagesNewestFirst() {
    AuditStorage storage = new AuditStorage(temp, true, 5, ignored -> {});
    try {
      long now = System.currentTimeMillis();
      storage.append(entry(now - 5_000L, "Alice", "WEB_CLOSE", AuditEntry.ActorType.WEB)).join();
      storage.append(entry(now - 4_000L, "Bob", "WEB_CONFIG_SET", AuditEntry.ActorType.WEB)).join();
      storage.append(entry(now - 3_000L, "Alice", "PLAYER_SUBMIT", AuditEntry.ActorType.PLAYER)).join();
      storage.append(entry(now - 2_000L, "Alice", "WEB_CLOSE", AuditEntry.ActorType.WEB)).join();

      AuditStorage.AuditResult aliceWeb =
          storage
              .query(
                  new AuditQuery(
                      AuditEntry.ActorType.WEB, "alice", "", "", now - 4_500L, now - 1_000L),
                  1,
                  10)
              .join();

      assertEquals(1, aliceWeb.totalItems());
      assertEquals(1, aliceWeb.totalPages());
      assertEquals(1, aliceWeb.lines().size());
      assertTrue(aliceWeb.lines().get(0).contains("detail-WEB_CLOSE"));

      AuditStorage.AuditResult aliceAllWeb =
          storage
              .query(new AuditQuery(AuditEntry.ActorType.WEB, "alice", "", "", 0L, 0L), 1, 10)
              .join();
      assertEquals(2, aliceAllWeb.totalItems());

      AuditStorage.AuditResult page2 =
          storage.query(AuditQuery.NONE, 2, 2).join();
      assertEquals(4, page2.totalItems());
      assertEquals(2, page2.totalPages());
      assertEquals(2, page2.page());
      assertEquals(2, page2.lines().size());
      assertTrue(
          storage.query(AuditQuery.NONE, 1, 2).join().lines().get(1).contains("PLAYER_SUBMIT"));
      assertTrue(page2.lines().get(0).contains("WEB_CONFIG_SET"));
    } finally {
      storage.shutdown();
    }
  }

  @Test
  void readPageInfoKeepsCompatibleSemantics() {
    List<String> warnings = new ArrayList<>();
    AuditStorage storage = new AuditStorage(temp, true, 5, warnings::add);
    try {
      long now = System.currentTimeMillis();
      storage.append(entry(now - 1_000L, "Alice", "WEB_CLOSE", AuditEntry.ActorType.WEB)).join();
      AuditStorage.AuditPage page =
          storage.readPageInfo(1, 10, AuditEntry.ActorType.PLAYER).join();
      assertEquals(0, page.lines().size());
      assertEquals(1, page.totalPages());
      assertEquals(1, storage.readPageInfo(1, 10, AuditEntry.ActorType.WEB).join().lines().size());
      assertTrue(warnings.isEmpty());
    } finally {
      storage.shutdown();
    }
  }
}
