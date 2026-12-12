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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verifies the bootstrapped admin password is surfaced in console, in game and on disk. */
class WebBootstrapNoticeTest {

  private static final String PASSWORD = "abc123xyz";
  private static final String URL = "http://127.0.0.1:8888";

  @Test
  void noGeneratedPasswordMeansNoNotice() {
    assertNull(WebBootstrapNotice.of(null));
    assertNull(WebBootstrapNotice.of(""));
    assertNull(WebBootstrapNotice.of("   "));
  }

  @Test
  void consoleBannerIsLoudAndCarriesCredentials() {
    WebBootstrapNotice notice = WebBootstrapNotice.of(PASSWORD);
    assertNotNull(notice);
    List<String> lines = notice.consoleLines(URL);

    assertTrue(lines.size() >= 12, "banner must span many lines to survive log scrollback");
    assertTrue(String.join("\n", lines).contains("ACTION REQUIRED"));
    assertTrue(lines.contains("#     password : " + PASSWORD));
    assertTrue(lines.contains("#     console  : " + URL));
    assertTrue(
        lines.contains("#     file     : plugins/ReportDesk/" + WebBootstrapNotice.CREDENTIALS_FILE));
    assertEquals("#".repeat(78), lines.get(1));
  }

  @Test
  void playerReminderIsColouredAndActionable() {
    WebBootstrapNotice notice = WebBootstrapNotice.of(PASSWORD);
    assertNotNull(notice);
    List<String> lines = notice.playerLines(URL);

    assertEquals(4, lines.size());
    assertTrue(lines.get(0).contains("§c§l"));
    assertTrue(lines.get(0).contains("ACTION REQUIRED"));
    assertTrue(lines.get(1).contains(PASSWORD));
    assertTrue(lines.get(2).contains(URL));
    assertTrue(lines.get(3).contains(WebBootstrapNotice.CREDENTIALS_FILE));
    for (String line : lines) {
      assertFalse(line.contains("null"), "no null must leak into player messages");
    }
  }

  @Test
  void credentialsFileContainsPasswordAndNextStep() {
    WebBootstrapNotice notice = WebBootstrapNotice.of(PASSWORD);
    assertNotNull(notice);
    String text = new String(notice.credentialsFile(URL), StandardCharsets.UTF_8);

    assertTrue(text.contains("password: " + PASSWORD));
    assertTrue(text.contains("username: admin"));
    assertTrue(text.contains(URL));
    assertTrue(text.contains("regenerated"));
    assertTrue(text.contains("web-api.accounts"));
  }

  @Test
  void pluginWiresNoticeIntoConsoleFileAndJoin() throws IOException {
    Path plugin = Path.of("src/main/java/com/reportdesk/ReportDeskPlugin.java");
    Path listener = Path.of("src/main/java/com/reportdesk/listener/PlayerSessionListener.java");
    assertTrue(Files.exists(plugin) && Files.exists(listener));

    String pluginCode = Files.readString(plugin, StandardCharsets.UTF_8);
    assertTrue(pluginCode.contains("notice.consoleLines(url)"), "console banner must be printed");
    assertTrue(pluginCode.contains("writeBootstrapCredentialsAsync"), "file write must be async");
    assertTrue(pluginCode.contains("CompletableFuture.runAsync"), "no main-thread file IO");

    String listenerCode = Files.readString(listener, StandardCharsets.UTF_8);
    assertTrue(listenerCode.contains("plugin.webBootstrapNotice()"), "admins must be reminded");
    assertTrue(
        listenerCode.contains("reportdesk.admin"), "reminder must be limited to administrators");
  }
}
