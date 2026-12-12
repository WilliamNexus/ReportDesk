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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

/**
 * Covers the two pure helpers behind the two-tone menu frame: the perimeter test that decides
 * which slots form the brand border and which are the interior background, and the material-name
 * parser used to fall back safely when a configured material name is invalid.
 */
class GuiServiceFrameTest {

  @Test
  void everySlotOfTheTopRowIsBorder() {

    for (int slot = 0; slot <= 8; slot++) {

      assertTrue(GuiService.isFrameBorder(slot), "slot " + slot + " must be border");
    }
  }

  @Test
  void everySlotOfTheBottomRowIsBorder() {

    for (int slot = 45; slot <= 53; slot++) {

      assertTrue(GuiService.isFrameBorder(slot), "slot " + slot + " must be border");
    }
  }

  @Test
  void firstAndLastColumnOfMiddleRowsAreBorder() {

    for (int slot = 9; slot <= 44; slot += 9) {

      int rowStart = slot;

      int rowEnd = slot + 8;

      assertTrue(GuiService.isFrameBorder(rowStart));

      assertTrue(GuiService.isFrameBorder(rowEnd));
    }
  }

  @Test
  void interiorSlotsAreNotBorder() {

    // Row 2 (19-25) interior: columns 1..7 are background, the frame columns are border.
    assertFalse(GuiService.isFrameBorder(20));

    assertFalse(GuiService.isFrameBorder(24));

    assertFalse(GuiService.isFrameBorder(31));

    assertFalse(GuiService.isFrameBorder(40));
  }

  @Test
  void onlyTheFourOuterCornersAreCornerAccent() {

    assertTrue(GuiService.isFrameCorner(0));

    assertTrue(GuiService.isFrameCorner(8));

    assertTrue(GuiService.isFrameCorner(45));

    assertTrue(GuiService.isFrameCorner(53));

    // A perimeter slot that is not a corner is border, not corner.
    assertFalse(GuiService.isFrameCorner(4));

    assertFalse(GuiService.isFrameCorner(9));

    assertFalse(GuiService.isFrameCorner(50));

    // Interior slots are neither corner nor border.
    assertFalse(GuiService.isFrameCorner(22));

    assertFalse(GuiService.isFrameBorder(22));
  }

  @Test
  void cornersAreAlwaysBorderButNotEveryBorderIsACorner() {

    // The corner accent is the most-specific tier; a corner is also a border slot.
    for (int slot : new int[] {0, 8, 45, 53}) {

      assertTrue(GuiService.isFrameCorner(slot), "slot " + slot + " is a corner");

      assertTrue(GuiService.isFrameBorder(slot), "slot " + slot + " is also a border");
    }
  }

  @Test
  void actionReservedCapacityKeepsTheBottomRowFree() {

    // Paged content lists cap at the three interior rows of LIST_GRID (21 slots) so the bottom
    // row can host the per-screen action buttons and the shared navigation bar.
    assertEquals(21, GuiService.actionReservedListCapacity());

    // ...which is exactly LIST_GRID's first three rows (indices 0..20) and stays clear of the
    // action row (slots 37-43).
    for (int index = 0; index < GuiService.actionReservedListCapacity(); index++) {

      int slot = GuiService.listSlot(index);

      assertTrue(slot < 37, "list slot " + slot + " must stay above the action row");
    }
  }

  @Test
  void queueToolbarAndContentAreaNeverOverlap() {

    assertEquals(21, GuiService.contentCapacity());

    int[] toolbar = {
      GuiService.TOOLBAR_FILTER_SLOT,
      GuiService.TOOLBAR_OVERDUE_SLOT,
      GuiService.TOOLBAR_STATS_SLOT,
      GuiService.TOOLBAR_SEARCH_SLOT,
      GuiService.TOOLBAR_NEXT_SLOT
    };

    for (int tool : toolbar) {

      assertTrue(tool >= 10 && tool <= 16, "toolbar slot " + tool + " must stay in the tool row");

      for (int index = 0; index < GuiService.contentCapacity(); index++) {

        assertNotEquals(tool, GuiService.contentSlot(index), "toolbar must not cover report cards");
      }
    }

    assertEquals(19, GuiService.contentSlot(0));

    assertEquals(25, GuiService.contentSlot(6));

    assertEquals(28, GuiService.contentSlot(7));

    assertEquals(43, GuiService.contentSlot(GuiService.contentCapacity() - 1));
  }

  @Test
  void detailLayoutUsesDistinctSlotsInsideTheCard() {

    int[] detail = {
      GuiService.DETAIL_PRIORITY_SLOT,
      GuiService.DETAIL_STATUS_SLOT,
      GuiService.DETAIL_TARGET_SLOT,
      GuiService.DETAIL_CLOSE_NOTE_SLOT,
      GuiService.DETAIL_REPORT_SLOT,
      GuiService.DETAIL_EVIDENCE_SLOT,
      GuiService.DETAIL_NOTES_SLOT,
      GuiService.DETAIL_CHAT_SLOT,
      GuiService.DETAIL_CLAIM_SLOT,
      GuiService.DETAIL_RELEASE_SLOT,
      GuiService.DETAIL_TELEPORT_SLOT,
      GuiService.DETAIL_VERDICT_SLOT,
      GuiService.DETAIL_REOPEN_SLOT,
      GuiService.DETAIL_NEXT_SLOT,
      GuiService.REPLIES_SLOT,
      GuiService.DETAIL_DELETE_SLOT
    };

    Set<Integer> used = new HashSet<>();

    for (int slot : detail) {

      assertTrue(slot >= 10 && slot <= 43, "detail slot " + slot + " must stay inside the card");

      assertFalse(GuiService.isFrameBorder(slot), "detail slot " + slot + " must not be a border");

      assertTrue(used.add(slot), "detail slot " + slot + " must be used exactly once");
    }
  }

  @Test
  void detailRowsFollowIdentityContentActionOrder() {

    assertTrue(GuiService.DETAIL_PRIORITY_SLOT < 19);

    assertTrue(GuiService.DETAIL_STATUS_SLOT < 19);

    assertTrue(GuiService.DETAIL_TARGET_SLOT < 19);

    assertTrue(GuiService.DETAIL_REPORT_SLOT >= 19 && GuiService.DETAIL_REPORT_SLOT < 28);

    assertTrue(GuiService.DETAIL_EVIDENCE_SLOT >= 19 && GuiService.DETAIL_EVIDENCE_SLOT < 28);

    assertTrue(GuiService.DETAIL_CHAT_SLOT >= 19 && GuiService.DETAIL_CHAT_SLOT < 28);

    assertTrue(GuiService.DETAIL_CLAIM_SLOT >= 28 && GuiService.DETAIL_CLAIM_SLOT < 37);

    assertTrue(GuiService.DETAIL_RELEASE_SLOT >= 28 && GuiService.DETAIL_RELEASE_SLOT < 37);

    assertTrue(GuiService.DETAIL_VERDICT_SLOT >= 28 && GuiService.DETAIL_VERDICT_SLOT < 37);

    assertTrue(GuiService.DETAIL_NEXT_SLOT >= 37 && GuiService.DETAIL_NEXT_SLOT < 44);

    assertTrue(GuiService.REPLIES_SLOT >= 37 && GuiService.REPLIES_SLOT < 44);

    assertTrue(GuiService.DETAIL_DELETE_SLOT >= 37 && GuiService.DETAIL_DELETE_SLOT < 44);
  }

  @Test
  void validMaterialNamesResolve() {

    assertEquals(
        Material.LIGHT_BLUE_STAINED_GLASS_PANE,
        GuiService.safeMaterial("LIGHT_BLUE_STAINED_GLASS_PANE", null));

    // Parsing is case-insensitive and trims surrounding whitespace.
    assertEquals(
        Material.LIGHT_GRAY_STAINED_GLASS_PANE,
        GuiService.safeMaterial(" light_gray_stained_glass_pane ", null));
  }

  @Test
  void blankAndInvalidMaterialNamesReturnTheFallback() {

    Material fallback = Material.GRAY_STAINED_GLASS_PANE;

    assertEquals(fallback, GuiService.safeMaterial(null, fallback));

    assertEquals(fallback, GuiService.safeMaterial("", fallback));

    assertEquals(fallback, GuiService.safeMaterial("   ", fallback));

    assertEquals(fallback, GuiService.safeMaterial("not-a-real-material", fallback));
  }
}
