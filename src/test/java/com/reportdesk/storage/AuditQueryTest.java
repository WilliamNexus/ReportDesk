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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.AuditEntry;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Multi-dimensional audit filter semantics behind the R6 web console. */
class AuditQueryTest {

  private static final long BASE = 1_700_000_000_000L;

  private static AuditEntry entry(long at, String actor, String action, String detail) {
    return new AuditEntry(
        at,
        UUID.nameUUIDFromBytes(actor.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        actor,
        action,
        42L,
        detail,
        AuditEntry.ActorType.WEB);
  }

  @Test
  void noneMatchesEveryEntry() {
    AuditEntry entry = entry(BASE, "Alice", "WEB_CLOSE", "RESOLVED");
    assertTrue(AuditQuery.NONE.matches(entry));
    assertFalse(AuditQuery.NONE.matches(null));
  }

  @Test
  void actorActionAndKeywordAreCaseInsensitive() {
    AuditEntry entry = entry(BASE, "AliceSmith", "WEB_CLOSE", "spam report #42");

    assertTrue(
        new AuditQuery(null, "alice", "", "", 0L, 0L).matches(entry),
        "actor filters by case-insensitive substring");
    assertFalse(new AuditQuery(null, "bob", "", "", 0L, 0L).matches(entry));

    assertTrue(new AuditQuery(null, "", "web_close", "", 0L, 0L).matches(entry));
    assertFalse(new AuditQuery(null, "", "WEB_CLAIM", "", 0L, 0L).matches(entry));

    assertTrue(new AuditQuery(null, "", "", "SPAM", 0L, 0L).matches(entry));
    assertTrue(new AuditQuery(null, "", "", "42", 0L, 0L).matches(entry),
        "keyword also matches the report id");
    assertTrue(new AuditQuery(null, "", "", "web", 0L, 0L).matches(entry),
        "keyword also matches the actor type");
  }

  @Test
  void timeBoundsAndActorTypeAreInclusive() {
    AuditEntry entry = entry(BASE, "Alice", "WEB_CLOSE", "");

    assertTrue(new AuditQuery(AuditEntry.ActorType.WEB, "", "", "", BASE, BASE).matches(entry));
    assertFalse(
        new AuditQuery(AuditEntry.ActorType.PLAYER, "", "", "", 0L, 0L).matches(entry));
    assertFalse(
        new AuditQuery(null, "", "", "", BASE + 1L, 0L).matches(entry),
        "from bound is inclusive and excludes older rows");
    assertFalse(
        new AuditQuery(null, "", "", "", 0L, BASE - 1L).matches(entry),
        "to bound is inclusive and excludes newer rows");
  }

  @Test
  void blankDimensionsDoNotFilter() {
    AuditEntry entry = entry(BASE, "Alice", "WEB_CLOSE", "");
    assertTrue(new AuditQuery(null, "  ", "  ", "  ", -5L, -5L).matches(entry));
  }
}
