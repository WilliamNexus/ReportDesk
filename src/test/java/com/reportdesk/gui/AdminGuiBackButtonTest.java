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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for the "players directory back button does nothing" bug. {@code openPlayers}
 * renders an OAK_DOOR back button at slot 48, but {@code clickPlayers} originally had no
 * {@code BACK_SLOT} branch: the click fell through to the player-name lookup with a null value and
 * was silently ignored. Every other admin page pairs its rendered back button with a handler, so
 * this guard keeps the render and the handler of the players directory page coupled.
 */
class AdminGuiBackButtonTest {

  private static final Path SOURCE =
      Path.of("src", "main", "java", "com", "reportdesk", "gui", "AdminGuiService.java");

  @Test
  void playersDirectoryRendersBackButtonAndHandlesTheBackSlot() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    String openPlayers = methodBody(source, "openPlayers");
    assertTrue(
        openPlayers.contains("backButton("),
        "openPlayers must render the back button on the players directory page");

    String clickPlayers = methodBody(source, "clickPlayers");
    assertTrue(
        clickPlayers.contains("BACK_SLOT"),
        "clickPlayers must handle BACK_SLOT, otherwise the players directory back button is dead");
  }

  /** Returns the source text of the named method, matching braces while skipping literals. */
  private static String methodBody(String source, String methodName) {
    int nameAt = source.indexOf("void " + methodName + "(");
    assertTrue(nameAt >= 0, "method not found: " + methodName);

    int open = source.indexOf('{', nameAt);
    assertTrue(open >= 0, "no body for " + methodName);

    int depth = 0;
    boolean inString = false;
    boolean inChar = false;
    boolean escaped = false;

    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);

      if (escaped) {
        escaped = false;
        continue;
      }
      if (inString) {
        if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
        continue;
      }
      if (inChar) {
        if (c == '\\') escaped = true;
        else if (c == '\'') inChar = false;
        continue;
      }
      if (c == '"') {
        inString = true;
        continue;
      }
      if (c == '\'') {
        inChar = true;
        continue;
      }
      if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) {
          return source.substring(open, i + 1);
        }
      }
    }

    return fail("unterminated body for " + methodName);
  }
}
