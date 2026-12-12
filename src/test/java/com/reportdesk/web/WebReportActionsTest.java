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

import com.reportdesk.web.WebReportActions.Assignment;
import org.junit.jupiter.api.Test;

/** Guards the web-console action mapping that must stay aligned with the service layer. */
class WebReportActionsTest {

  @Test
  void assignActionMapsToAssign() {
    assertEquals(Assignment.ASSIGN, Assignment.fromAction("assign"));
    assertFalse(Assignment.fromAction("assign").isTransfer());
  }

  @Test
  void transferActionMapsToTransfer() {
    assertEquals(Assignment.TRANSFER, Assignment.fromAction("transfer"));
    assertTrue(Assignment.fromAction("transfer").isTransfer());
  }

  @Test
  void mappingIsCaseInsensitive() {
    assertEquals(Assignment.TRANSFER, Assignment.fromAction("TRANSFER"));
    assertEquals(Assignment.TRANSFER, Assignment.fromAction("Transfer"));
    assertEquals(Assignment.ASSIGN, Assignment.fromAction("ASSIGN"));
  }

  @Test
  void unknownActionFallsBackToAssign() {
    assertEquals(Assignment.ASSIGN, Assignment.fromAction(null));
    assertEquals(Assignment.ASSIGN, Assignment.fromAction(""));
    assertEquals(Assignment.ASSIGN, Assignment.fromAction("something-else"));
  }

  @Test
  void isMineMatchesClaimantNameCaseInsensitively() {
    assertTrue(WebReportActions.isMine("admin", "admin"));
    assertTrue(WebReportActions.isMine("admin", "Admin"));
    assertTrue(WebReportActions.isMine("  admin ", "admin"));
  }

  @Test
  void isMineRejectsDifferentOrMissingNames() {
    assertFalse(WebReportActions.isMine("admin", "moderator"));
    assertFalse(WebReportActions.isMine("admin", ""));
    assertFalse(WebReportActions.isMine(null, "admin"));
    assertFalse(WebReportActions.isMine("", "admin"));
    assertFalse(WebReportActions.isMine("admin", null));
  }
}
