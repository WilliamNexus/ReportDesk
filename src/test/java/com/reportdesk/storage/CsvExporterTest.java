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

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportNote;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.test.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvExporterTest {

  @Test
  void headerIsAlwaysPresent() {

    String csv = CsvExporter.toCsv(null);

    assertEquals(
        "id,created_at,status,category,target,reporter,claimed_by,closed_by,verdict,detail,notes,reported_from,ip_hash\n",
        csv);
  }

  @Test
  void rowsContainReportFieldsAndNoteCount() {

    Report report =
        TestFixtures.report(
                3L,
                TestFixtures.ALICE,
                "Alice",
                "Bob",
                "cheating",
                ReportStatus.RESOLVED,
                1_700_000_000_000L,
                1_700_000_100_000L,
                1_700_000_100_000L)
            .withNote(
                new ReportNote(TestFixtures.STAFF, "Staff", 1_700_000_050_000L, "note"),
                1_700_000_050_000L);

    String csv = CsvExporter.toCsv(List.of(report));

    String[] lines = csv.split("\n");

    assertEquals(2, lines.length);

    assertTrue(lines[1].startsWith("3,"));

    assertTrue(lines[1].contains(",RESOLVED,cheating,Bob,Alice,"));

    assertTrue(lines[1].endsWith(",1,,"));
  }

  @Test
  void commasQuotesAndNewlinesAreEscaped() {

    Report report =
        TestFixtures.open(
            1L, TestFixtures.ALICE, "Alice, \"The Great\"", "Bob", "chat", 1_700_000_000_000L);

    Report withDetail =
        new Report(
            report.id(),
            report.reporterId(),
            report.reporterName(),
            report.targetId(),
            report.targetName(),
            report.category(),
            "line1\nline2, \"quoted\"",
            report.status(),
            report.createdAt(),
            report.updatedAt(),
            report.claimedBy(),
            report.claimedByName(),
            report.claimedAt(),
            report.closedBy(),
            report.closedByName(),
            report.closedAt(),
            report.verdict(),
            report.closeNote(),
            report.notes(),
            report.evidence(),
            report.systemGenerated(),
            report.server());

    String csv = CsvExporter.toCsv(List.of(withDetail));

    assertTrue(csv.contains("\"Alice, \"\"The Great\"\"\""));

    assertTrue(csv.contains("line1 line2, \"\"quoted\"\""));

    assertTrue(csv.contains("\"line1 line2, \"\"quoted\"\"\""));
  }

  @Test
  void semicolonsAreQuotedForSpreadsheetCompatibility() {

    Report report = TestFixtures.open(1L, TestFixtures.ALICE, "Alice", "Bob;Charlie", "chat", 1L);

    assertTrue(CsvExporter.toCsv(List.of(report)).contains("\"Bob;Charlie\""));
  }

  @Test
  void formulaPrefixesAreNeutralised() {

    for (String prefix : new String[] {"=", "+", "-", "@", "\t"}) {

      String sanitized = CsvExporter.sanitizeCell(prefix + "HYPERLINK(\"http://evil\")");

      assertTrue(sanitized.startsWith("'" + prefix), "prefix " + prefix + " was not neutralised");
    }
  }

  @Test
  void leadingNewlineCannotHideAFormulaAndPlainCellsAreUntouched() {

    assertEquals("' =1+1", CsvExporter.sanitizeCell("\n=1+1"));

    assertEquals("Hello", CsvExporter.sanitizeCell("Hello"));

    assertEquals("", CsvExporter.sanitizeCell(null));

    // Numbers and ordinary text keep their first character so export stays readable.
    assertEquals("123", CsvExporter.sanitizeCell("123"));
  }

  @Test
  void exportedDetailWithFormulaPrefixIsNeutralised() {

    Report report =
        new Report(
            1L,
            TestFixtures.ALICE,
            "Alice",
            null,
            "Bob",
            "chat",
            "=HYPERLINK(\"http://evil\",\"click\")",
            ReportStatus.OPEN,
            1L,
            1L,
            null,
            "",
            0L,
            null,
            "",
            0L,
            "",
            "",
            java.util.List.of(),
            com.reportdesk.core.EvidenceMeta.none(),
            false,
            "server");

    String csv = CsvExporter.toCsv(List.of(report));

    // The detail column must start with the apostrophe, not the formula character.
    assertTrue(csv.contains("\"'=HYPERLINK(\"\"http://evil\"\",\"\"click\"\")\""));
  }
}
