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

package com.reportdesk.listener;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Guards for the optional marked-item report entry (roadmap R3): disabled by default, zero
 * listener registration when off, switch short-circuit on the first line, and no high-frequency
 * events or cooldown bypass.
 */
class ReportEntryHeadTest {

  @Test
  void markedItemEntryIsDisabledByDefault() {

    PluginConfig config = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

    assertFalse(config.gui().reportEntryHeadEnabled(), "enhancement layer must default to off");
  }

  @Test
  void markedItemEntryCanBeEnabledExplicitly() {

    PluginConfig config =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of(
                        "gui",
                        Map.of("report-entry-head", Map.of("enabled", true)))));

    assertTrue(config.gui().reportEntryHeadEnabled());

    // Invalid types fall back to false rather than enabling the enhancement.
    PluginConfig invalid =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of("gui", Map.of("report-entry-head", Map.of("enabled", "yes")))));

    assertFalse(invalid.gui().reportEntryHeadEnabled());
  }

  @Test
  void listenerUsesOnlyInventoryClickEventWithImmediateSwitchShortCircuit() throws IOException {

    String listener = Files.readString(Path.of("src/main/java/com/reportdesk/listener/ReportEntryHeadListener.java"));

    String handler =
        listener.substring(listener.indexOf("public void onInventoryClick"));

    assertTrue(
        handler.trim().startsWith("public void onInventoryClick(InventoryClickEvent event)"),
        "only InventoryClickEvent is handled");

    int openBrace = handler.indexOf('{');

    String body = handler.substring(openBrace + 1).trim();

    assertTrue(
        body.startsWith("if (!plugin.config().gui().reportEntryHeadEnabled())"),
        "the first statement must short-circuit on the switch");

    assertTrue(listener.contains("plugin.gui().beginReport(player)"), "reuses the normal GUI flow");

    assertFalse(listener.contains("PlayerMoveEvent"));

    assertFalse(listener.contains("BlockBreakEvent"));

    assertFalse(listener.contains("PlayerInteractEvent"));

    String plugin = Files.readString(Path.of("src/main/java/com/reportdesk/ReportDeskPlugin.java"));

    String registration =
        plugin.substring(plugin.indexOf("private void applyEvidenceListeners()"));

    assertTrue(
        registration.contains("if (config.gui().reportEntryHeadEnabled())"),
        "listener must not be registered at all when the switch is off");

    int guard = registration.indexOf("if (config.gui().reportEntryHeadEnabled())");

    int listenerRef = registration.indexOf("new com.reportdesk.listener.ReportEntryHeadListener");

    assertTrue(guard > 0 && listenerRef > guard, "registration must be inside the enabled guard");
  }
}
