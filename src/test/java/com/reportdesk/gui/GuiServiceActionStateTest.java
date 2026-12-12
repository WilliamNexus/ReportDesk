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

package com.reportdesk.gui;

import static com.reportdesk.gui.GuiService.ActionState.AVAILABLE;
import static com.reportdesk.gui.GuiService.ActionState.NO_NEXT;
import static com.reportdesk.gui.GuiService.ActionState.NO_PERMISSION;
import static com.reportdesk.gui.GuiService.ActionState.TARGET_OFFLINE;
import static com.reportdesk.gui.GuiService.ActionState.WRONG_STATE;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.reportdesk.core.ReportStatus;
import org.junit.jupiter.api.Test;

/** Verifies the pure availability rules behind the context-aware detail action buttons. */
class GuiServiceActionStateTest {

  private static GuiService.ActionState state(
      String action, ReportStatus status, boolean online, boolean admin, boolean close,
      boolean delete, boolean next) {
    return GuiService.detailActionState(action, status, online, admin, close, delete, next);
  }

  @Test
  void claimIsOnlyAvailableForOpenReports() {
    assertEquals(AVAILABLE, state("claim", ReportStatus.OPEN, true, true, true, true, true));
    assertEquals(WRONG_STATE, state("claim", ReportStatus.CLAIMED, true, true, true, true, true));
    assertEquals(WRONG_STATE, state("claim", ReportStatus.RESOLVED, true, true, true, true, true));
    assertEquals(NO_PERMISSION, state("claim", ReportStatus.OPEN, true, false, true, true, true));
  }

  @Test
  void releaseIsOnlyAvailableForClaimedReports() {
    assertEquals(AVAILABLE, state("release", ReportStatus.CLAIMED, true, true, true, true, true));
    assertEquals(WRONG_STATE, state("release", ReportStatus.OPEN, true, true, true, true, true));
    assertEquals(NO_PERMISSION, state("release", ReportStatus.CLAIMED, false, false, true, true, true));
  }

  @Test
  void teleportDependsOnTheOnlineTarget() {
    assertEquals(AVAILABLE, state("teleport", ReportStatus.OPEN, true, true, true, true, true));
    assertEquals(TARGET_OFFLINE, state("teleport", ReportStatus.OPEN, false, true, true, true, true));
    assertEquals(NO_PERMISSION, state("teleport", ReportStatus.OPEN, false, false, true, true, true));
  }

  @Test
  void closeAndReopenAreMutuallyExclusiveAndUseTheClosePermission() {
    assertEquals(AVAILABLE, state("close", ReportStatus.CLAIMED, true, true, true, true, true));
    assertEquals(WRONG_STATE, state("close", ReportStatus.REJECTED, true, true, true, true, true));
    assertEquals(NO_PERMISSION, state("close", ReportStatus.OPEN, true, true, false, true, true));

    assertEquals(AVAILABLE, state("reopen", ReportStatus.AUTO_CLOSED, true, true, true, true, true));
    assertEquals(WRONG_STATE, state("reopen", ReportStatus.OPEN, true, true, true, true, true));
    assertEquals(NO_PERMISSION, state("reopen", ReportStatus.RESOLVED, true, true, false, true, true));
  }

  @Test
  void deleteUsesItsOwnPermissionAndNextUsesTheOpenCount() {
    assertEquals(AVAILABLE, state("delete", ReportStatus.OPEN, true, false, false, true, false));
    assertEquals(NO_PERMISSION, state("delete", ReportStatus.OPEN, true, true, true, false, true));

    assertEquals(AVAILABLE, state("next", ReportStatus.RESOLVED, false, false, false, false, true));
    assertEquals(NO_NEXT, state("next", ReportStatus.OPEN, false, false, false, false, false));
  }

  @Test
  void unknownActionsNeverMuteTheButton() {
    assertEquals(AVAILABLE, state("notes", ReportStatus.OPEN, false, false, false, false, false));
  }

  /**
   * Regression guard for the "next pending" shortcut: with an empty queue the hub and queue
   * toolbar must treat the button as unavailable so a click never sends a chat message (which on
   * Bedrock/Geyser dismisses the open container). One open report is enough to re-enable it.
   */
  @Test
  void nextPendingIsUnavailableOnlyWhenTheQueueIsEmpty() {
    org.junit.jupiter.api.Assertions.assertFalse(GuiService.hasNextPending(0));
    org.junit.jupiter.api.Assertions.assertTrue(GuiService.hasNextPending(1));
    org.junit.jupiter.api.Assertions.assertTrue(GuiService.hasNextPending(42));
  }
}
