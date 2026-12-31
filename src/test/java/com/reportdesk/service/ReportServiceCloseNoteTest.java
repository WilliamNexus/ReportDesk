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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.InputValidator;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pins the shared close-note rules used by both single and bulk close paths. */
class ReportServiceCloseNoteTest {

  private static InputValidator validator() {
    return new InputValidator(
        new InputValidator.Settings(1, 200, 50, false, false, List.of("badword"), null));
  }

  @Test
  void blankAndValidNotesAreAccepted() {
    assertTrue(ReportService.validateCloseNote(validator(), null).valid());
    assertTrue(ReportService.validateCloseNote(validator(), "   ").valid());
    assertTrue(ReportService.validateCloseNote(validator(), "  resolved  ").valid());
  }

  @Test
  void overlongNotesAreRejectedAfterTrimming() {
    InputValidator.Result result =
        ReportService.validateCloseNote(validator(), "  " + "a".repeat(51) + "  ");
    assertFalse(result.valid());
    assertEquals(InputValidator.Reason.TOO_LONG, result.reason());
  }

  @Test
  void controlCharactersColorCodesAndBlockedWordsAreRejected() {
    assertEquals(
        InputValidator.Reason.ILLEGAL_CHARACTERS,
        ReportService.validateCloseNote(validator(), "line\nbreak").reason());
    assertEquals(
        InputValidator.Reason.ILLEGAL_CHARACTERS,
        ReportService.validateCloseNote(validator(), "\u00a7ccolored").reason());
    InputValidator.Result blocked = ReportService.validateCloseNote(validator(), "this is BADWORD");
    assertEquals(InputValidator.Reason.BLOCKED_WORD, blocked.reason());
    assertEquals("badword", blocked.word());
  }
}
