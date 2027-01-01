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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * E1 regression guard: the monolithic {@code GuiService} is split into focused collaborators while
 * its public surface and the Paper 1.20 -> 1.21 binary compatibility invariants stay intact.
 */
class GuiSplitStructureTest {

  private static final Path GUI_DIR = Path.of("src/main/java/com/reportdesk/gui");

  private static final List<String> COLLABORATORS =
      List.of(
          "PlayerFlowGui.java",
          "AdminListGui.java",
          "AdminDetailGui.java",
          "PlayerHistoryGui.java",
          "PostProcessGui.java");

  private static final int MAX_FILE_LINES = 2000;

  @Test
  void guiFilesStayWithinTheSplitSizeBudget() throws IOException {
    for (String name : COLLABORATORS) {
      Path file = GUI_DIR.resolve(name);
      assertTrue(Files.isRegularFile(file), "missing GUI collaborator: " + name);
      assertTrue(
          Files.readAllLines(file).size() < MAX_FILE_LINES,
          name + " grew past the E1 split size budget");
    }

    assertTrue(
        Files.readAllLines(GUI_DIR.resolve("GuiService.java")).size() < MAX_FILE_LINES,
        "GuiService.java grew back into a monolith");
  }

  @Test
  void publicGuiServiceSurfaceIsPreserved() {
    Set<String> methods =
        List.of(GuiService.class.getMethods()).stream()
            .filter(m -> m.getDeclaringClass() == GuiService.class)
            .map(m -> m.getName() + "/" + m.getParameterCount())
            .collect(Collectors.toSet());

    for (String expected :
        List.of(
            "beginReport/1",
            "beginReport/2",
            "openPlayerSelect/2",
            "openCategorySelect/1",
            "openConfirm/1",
            "openAdminList/1",
            "openAdminList/3",
            "openFilter/3",
            "showStats/1",
            "openDetail/2",
            "openVerdict/2",
            "openDelete/2",
            "openNotes/3",
            "openReplies/3",
            "openEvidence/3",
            "loadEvidence/2",
            "loadChatReview/2",
            "openChatReview/4",
            "openHistory/3",
            "openHistoryDetail/2",
            "openHistoryReplies/3",
            "openPostProcess/6",
            "handleClick/1",
            "forget/1",
            "adminGui/0")) {
      assertTrue(methods.contains(expected), "public GuiService method lost: " + expected);
    }
    assertEquals(25, methods.size(), "unexpected public GuiService surface change");
  }

  @Test
  void everyGuiClassAvoidsRemovedInventoryViewAndEnchantmentApis() throws IOException {
    for (String name :
        List.of(
            "GuiClickListener.java",
            "GuiService.java",
            "PlayerFlowGui.java",
            "AdminListGui.java",
            "AdminDetailGui.java",
            "PlayerHistoryGui.java",
            "PostProcessGui.java")) {
      String simple = name.replace(".java", "");
      try (InputStream stream =
          GuiService.class.getResourceAsStream(simple + ".class")) {
        assertTrue(stream != null, "missing compiled class for " + name);
        String constantPool = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
        assertFalse(
            constantPool.contains("getTopInventory") || constantPool.contains("getBottomInventory"),
            name + " calls InventoryView methods directly");
        assertFalse(
            constantPool.contains("DURABILITY"),
            name + " references a removed Enchantment static field");
      }
    }
  }
}
