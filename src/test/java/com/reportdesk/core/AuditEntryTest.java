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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditEntryTest {

  @Test
  void fromLineRoundTrips() {
    AuditEntry entry =
        new AuditEntry(
            1_735_000_000_000L,
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            "Alice",
            "report.claim",
            42L,
            "staff claimed the report",
            AuditEntry.ActorType.PLAYER);
    AuditEntry parsed = AuditEntry.fromLine(entry.toLine());
    assertEquals(entry, parsed);
    assertEquals("report.claim", parsed.action());
    assertEquals(42L, parsed.reportId());
    assertEquals(AuditEntry.ActorType.PLAYER, parsed.actorType());
  }

  @Test
  void missingReportIdIsZero() {
    AuditEntry entry = new AuditEntry(1L, null, null, "boot", -1L, null);
    AuditEntry parsed = AuditEntry.fromLine(entry.toLine());
    assertEquals(0L, parsed.reportId());
    assertEquals(entry.actorId(), parsed.actorId());
    assertEquals("", parsed.actorName());
    assertEquals("boot", parsed.action());
    assertEquals("", parsed.detail());
  }

  @Test
  void controlCharactersAreSanitized() {
    AuditEntry entry =
        new AuditEntry(1L, UUID.randomUUID(), "St\taff", "NOTE\n", 1L, "line1\r\nline2\tend");

    assertEquals("St aff", entry.actorName());
    assertEquals("NOTE ", entry.action());
    assertEquals("line1  line2 end", entry.detail());
    assertEquals(7, entry.toLine().split("\t", -1).length);
  }

  @Test
  void invalidLinesReturnNull() {
    assertNull(AuditEntry.fromLine(null));
    assertNull(AuditEntry.fromLine("   "));
    assertNull(AuditEntry.fromLine("not-a-timestamp\trest"));
    assertNull(AuditEntry.fromLine("1970-01-01T00:00:00Z\tbadauthor\taction"));
  }

  @Test
  void lineEndsWithTabSeparatorOnlyWhenDetailEmpty() {
    AuditEntry entry = new AuditEntry(2L, UUID.randomUUID(), "Bob", "close", 7L, "");
    String line = entry.toLine();
    assertTrue(line.endsWith("\tUNKNOWN"));
    assertEquals(7, line.split("\t", -1).length);
    assertEquals("", AuditEntry.fromLine(line).detail());
  }

  @Test
  void legacySixColumnLinesAreClassifiedByAction() {
    String uuid = "00000000-0000-0000-0000-000000000001";
    String staffLine = "2026-01-01T00:00:00Z\t" + uuid + "\tAdmin\tCLAIM\t1\t-";
    String playerLine = "2026-01-01T00:00:00Z\t" + uuid + "\tSteve\tPLAYER_REPLY\t1\thello";
    String webLine = "2026-01-01T00:00:00Z\t" + uuid + "\twebadmin\tWEB_RELOAD\t-\t";

    assertEquals(AuditEntry.ActorType.STAFF, AuditEntry.fromLine(staffLine).actorType());
    assertEquals(AuditEntry.ActorType.PLAYER, AuditEntry.fromLine(playerLine).actorType());
    assertEquals(AuditEntry.ActorType.WEB, AuditEntry.fromLine(webLine).actorType());
    assertEquals(AuditEntry.ActorType.UNKNOWN, AuditEntry.parseType("not-a-type"));
  }
}
