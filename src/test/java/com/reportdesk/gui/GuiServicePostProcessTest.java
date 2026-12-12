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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * P2#21: pins the post-processing panel slot geometry. The card frame (corners + border + panel)
 * and the shared bottom navigation bar are shared by every ReportDesk menu, so this panel's
 * template slots, labels and action buttons must stay inside the content region and never collide
 * with each other or with the nav bar.
 */
class GuiServicePostProcessTest {

  /** Slots owned by the shared bottom navigation bar that no content may occupy. */
  private static final Set<Integer> NAV_BAR =
      Set.of(45, 46, 47, 48, 49, 50, 51, 52, 53);

  @Test
  void templateSlotsStayInsideTheContentRegion() {

    for (int slot : GuiService.POST_PROCESS_PUNISH_SLOTS) {

      assertContentSlot(slot);
    }

    for (int slot : GuiService.POST_PROCESS_REWARD_SLOTS) {

      assertContentSlot(slot);
    }
  }

  @Test
  void actionButtonsStayInTheRowAboveTheNavBar() {

    for (int slot :
        new int[] {
          GuiService.POST_PROCESS_PUNISH_ALL,
          GuiService.POST_PROCESS_REWARD_ALL,
          GuiService.POST_PROCESS_SKIP
        }) {

      assertContentSlot(slot);

      assertFalse(NAV_BAR.contains(slot), "action button " + slot + " lands on the nav bar");
    }
  }

  @Test
  void labelsAreInteriorNotOnTheFrameBorder() {

    assertFalse(
        GuiService.isFrameBorder(GuiService.POST_PROCESS_PUNISH_LABEL),
        "punishment label slot is on the frame border");

    assertFalse(
        GuiService.isFrameBorder(GuiService.POST_PROCESS_REWARD_LABEL),
        "reward label slot is on the frame border");
  }

  @Test
  void noTwoOwnersClaimTheSameSlot() {

    Set<Integer> owners = new HashSet<>();

    owners.add(GuiService.HEADER_SLOT);

    owners.add(GuiService.POST_PROCESS_PUNISH_LABEL);

    owners.add(GuiService.POST_PROCESS_REWARD_LABEL);

    for (int slot : GuiService.POST_PROCESS_PUNISH_SLOTS) {

      owners.add(slot);
    }

    for (int slot : GuiService.POST_PROCESS_REWARD_SLOTS) {

      owners.add(slot);
    }

    owners.add(GuiService.POST_PROCESS_PUNISH_ALL);

    owners.add(GuiService.POST_PROCESS_REWARD_ALL);

    owners.add(GuiService.POST_PROCESS_SKIP);

    // Distinct owners: 1 header + 2 labels + 5 + 5 + 3 = 16.

    assertEquals(16, owners.size(), "post-process slot owners must not collide");
  }

  private static void assertContentSlot(int slot) {

    assertTrue(slot >= 9 && slot <= 44, "slot " + slot + " must be inside the card body");

    assertFalse(
        GuiService.isFrameCorner(slot) || GuiService.isFrameBorder(slot),
        "slot " + slot + " must not sit on the card frame");

    assertFalse(NAV_BAR.contains(slot), "slot " + slot + " must not sit on the nav bar");
  }
}
