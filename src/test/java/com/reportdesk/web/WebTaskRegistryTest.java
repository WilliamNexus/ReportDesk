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

package com.reportdesk.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Guards the bounded task status history behind {@code /api/tasks} (roadmap R6). */
class WebTaskRegistryTest {

  @Test
  void tasksTrackStatusAndRespectCapacity() {
    AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    WebTaskRegistry registry = new WebTaskRegistry(2, clock::get);

    String first = registry.begin("maintenance.purge", "admin");
    String second = registry.begin("export.csv", "viewer");
    registry.succeed(first, "removed=3");
    registry.fail(second, "io error");

    List<Map<String, Object>> adminView = registry.snapshot("admin", true);
    assertEquals(2, adminView.size());
    assertEquals("export.csv", adminView.get(0).get("type"));
    assertEquals("FAILED", adminView.get(0).get("status"));
    assertEquals("SUCCESS", adminView.get(1).get("status"));
    assertEquals("removed=3", adminView.get(1).get("message"));
    assertTrue((Long) adminView.get(0).get("finishedAt") >= (Long) adminView.get(0).get("createdAt"));

    registry.begin("config.reload", "admin");
    assertEquals(2, registry.snapshot("admin", true).size(), "history is bounded by capacity");
  }

  @Test
  void restrictedAccountsOnlySeeTheirOwnTasks() {
    WebTaskRegistry registry = new WebTaskRegistry(10);
    String own = registry.begin("export.csv", "viewer");
    registry.begin("maintenance.backup", "admin");
    registry.succeed(own, "bytes=120");

    List<Map<String, Object>> view = registry.snapshot("viewer", false);
    assertEquals(1, view.size());
    assertEquals("viewer", view.get(0).get("owner"));
    assertEquals("SUCCESS", view.get(0).get("status"));

    assertTrue(registry.snapshot("admin", false).stream()
        .allMatch(item -> "admin".equals(item.get("owner"))));
    assertFalse(view.get(0).containsKey("token"), "task records never contain credentials");
  }
}
