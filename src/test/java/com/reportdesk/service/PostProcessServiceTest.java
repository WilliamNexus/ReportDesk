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

package com.reportdesk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * P2#21: the pure placeholder-expansion path of the post-processing layer. The Bukkit command
 * dispatch is covered at integration level; this test pins down the template resolution rules so a
 * regression cannot silently rewrite how {@code %player%} / {@code %reporter%} are substituted.
 */
class PostProcessServiceTest {

  private static final Report REPORT =
      new Report(
          42L,
          UUID.randomUUID(),
          "alice",
          UUID.randomUUID(),
          "bob",
          "cheating",
          "flying around",
          ReportStatus.RESOLVED,
          1000L,
          2000L,
          null,
          "",
          0L,
          null,
          "",
          0L,
          Verdict.RESOLVED.name(),
          "",
          List.of(),
          null,
          false,
          "test");

  @Test
  void resolvesEveryPlaceholder() {

    String resolved =
        PostProcessService.resolve(
            "ban %player% 10d %reason% #%id% by %staff% (%verdict%, %category%) reward %reporter%",
            REPORT,
            Verdict.RESOLVED,
            "moderator");

    assertEquals(
        "ban bob 10d flying around #42 by moderator (resolved, cheating) reward alice",
        resolved);
  }

  @Test
  void stripsALeadSlashSoItReadsLikeAPunishmentCommand() {

    assertEquals(
        "warn bob", PostProcessService.resolve("/warn %player%", REPORT, Verdict.RESOLVED, "mod"));
  }

  @Test
  void nullVerdictAndStaffRenderEmptyNotNull() {

    assertEquals("", PostProcessService.resolve("%verdict%", REPORT, null, null));

    assertEquals("", PostProcessService.resolve("%staff%", REPORT, Verdict.RESOLVED, null));
  }

  @Test
  void verdictIsLowerCased() {

    String resolved = PostProcessService.resolve("%verdict%", REPORT, Verdict.REJECTED, "mod");

    assertEquals("rejected", resolved);
  }

  @Test
  void multiLineValuesAreFlattened() {

    // detail with newlines / tabs is flattened so a command line never breaks.
    Report withDetail =
        new Report(
            1L,
            UUID.randomUUID(),
            "alice",
            UUID.randomUUID(),
            "bob",
            "chat",
            "line one\nline two\ttab",
            ReportStatus.RESOLVED,
            0L,
            0L,
            null,
            "",
            0L,
            null,
            "",
            0L,
            Verdict.RESOLVED.name(),
            "",
            List.of(),
            null,
            false,
            "test");

    assertEquals(
        "line one line two tab",
        PostProcessService.resolve("%reason%", withDetail, Verdict.RESOLVED, "mod"));
  }
}
