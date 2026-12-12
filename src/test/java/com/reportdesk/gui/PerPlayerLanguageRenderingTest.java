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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Source guards for per-player client language rendering. Detecting and caching a player's locale
 * is only half of the feature: every panel and command must render through {@code messagesFor} for
 * the viewer, otherwise the server default language leaks back into the UI. These guards keep the
 * GUI, admin GUI and command layers coupled to the viewer-bound rendering path.
 */
class PerPlayerLanguageRenderingTest {

  private static final Path GUI = source("gui", "GuiService.java");

  private static final Path ADMIN_GUI = source("gui", "AdminGuiService.java");

  private static final Path REPORTS_CMD = source("command", "ReportsCommand.java");

  private static final Path VIEW = source("service", "ReportViewService.java");

  private static Path source(String packageName, String fileName) {
    return Path.of("src", "main", "java", "com", "reportdesk", packageName, fileName);
  }

  private static String read(Path path) throws IOException {
    return Files.readString(path, StandardCharsets.UTF_8);
  }

  @Test
  void guiRendersThroughViewerBoundMessages() throws IOException {
    String gui = read(GUI);

    assertTrue(gui.contains("Messages currentMessages()"), "GUI needs a viewer-bound message source");
    assertTrue(
        gui.contains("plugin.messagesFor(activeViewer)"),
        "currentMessages must resolve the cached language of the active viewer");
    assertTrue(gui.contains("void setViewer(Player player)"), "GUI needs an entry-point binder");

    // Only the fallback inside currentMessages may still use the server default language.
    String withoutFallback =
        gui.replace("plugin.messagesFor(activeViewer) : plugin.messages()", "");
    assertFalse(
        withoutFallback.contains("plugin.messages()"),
        "panel rendering must not hard-code the server default language");
  }

  @Test
  void guiEntryPointsBindTheViewer() throws IOException {
    String gui = read(GUI);

    for (String entry :
        new String[] {
          "public void handleClick(InventoryClickEvent event)",
          "public void openPlayerSelect(Player player, int requestedPage)",
          "public void openCategorySelect(Player player)",
          "public void openAdminList(Player player, ReportFilter filter, int requestedPage)",
          "public void openHistory(Player player, ReportFilter filter, int requestedPage)"
        }) {
      assertTrue(gui.contains(entry), "missing GUI entry point: " + entry);
      assertTrue(
          bodyStartsWith(gui, entry, "setViewer(player)"),
          entry + " must bind the viewer before rendering");
    }
  }

  @Test
  void adminGuiSharesTheViewerLanguage() throws IOException {
    String admin = read(ADMIN_GUI);

    assertTrue(
        admin.contains("return gui.currentMessages();"),
        "admin panels must use the same viewer-bound language as the main GUI");
    assertFalse(
        admin.contains("return plugin.messages();"),
        "admin panels must not fall back to the server default language");
  }

  @Test
  void reportsCommandUsesTheSenderLanguage() throws IOException {
    String command = read(REPORTS_CMD);

    assertFalse(
        command.contains("plugin.messages()"),
        "management command output must follow the sender's client language");
    assertTrue(
        command.contains("plugin.messagesFor(sender)"),
        "management command output must resolve messagesFor(sender)");
  }

  @Test
  void viewHelpersAcceptTheResolvedMessages() throws IOException {
    String view = read(VIEW);

    assertTrue(
        view.contains("public String filterLabel(ReportFilter filter, Messages messages)"),
        "filter labels must be rendered with the viewer's messages");
    assertTrue(
        view.contains("public List<String> evidenceSummary(Evidence evidence, Messages messages)"),
        "evidence summaries must be rendered with the viewer's messages");
    assertTrue(
        view.contains("private Map<String, String> linePlaceholders(Report report, Messages messages)"),
        "report lines must be rendered with the viewer's messages");
    assertTrue(
        view.contains("private String slaText(Report report, Messages messages)"),
        "SLA text must be rendered with the viewer's messages");
  }

  /** True when the named method's body opens with the expected statement (ignoring blank lines). */
  private static boolean bodyStartsWith(String source, String signature, String statement) {
    int at = source.indexOf(signature);
    if (at < 0) {
      return false;
    }
    int open = source.indexOf('{', at + signature.length());
    if (open < 0) {
      return false;
    }
    int depth = 0;
    int end = -1;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (c == '{') {
        depth++;
      } else if (c == '}' && --depth == 0) {
        end = i;
        break;
      }
    }
    if (end < 0) {
      return false;
    }
    // The binder must appear before any real rendering work; handleClick has two guard clauses
    // ahead of it because the Player is derived from the event there.
    String prefix = source.substring(open + 1, Math.min(end, open + 600)).replaceAll("\\s", "");
    return prefix.contains(statement.replaceAll("\\s", ""));
  }
}
