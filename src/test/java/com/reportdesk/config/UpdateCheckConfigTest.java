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

package com.reportdesk.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Pins the update-check settings: the check runs once per start by default, an unusable endpoint
 * disables it instead of producing a request, and every key is editable in the admin editor.
 */
class UpdateCheckConfigTest {

  private static PluginConfig load(Map<String, Object> values) {

    return new ConfigLoader(ignored -> {}).load(new MapConfigSource(values));
  }

  @Test
  void defaultsCheckTheProjectReleasePageOncePerStart() {

    PluginConfig config = load(Map.of());

    assertTrue(config.updateCheck().enabled());

    assertTrue(config.updateCheck().active());

    assertTrue(config.updateCheck().notifyAdmins());

    assertEquals(PluginConfig.UpdateCheck.DEFAULT_TIMEOUT_SECONDS, config.updateCheck().timeoutSeconds());

    assertEquals(PluginConfig.UpdateCheck.DEFAULT_ENDPOINT, config.updateCheck().endpoint());

    assertTrue(config.updateCheck().endpoint().startsWith("https://"));
  }

  @Test
  void sectionIsReadFromConfig() {

    PluginConfig config =
        load(
            Map.of(
                "update-check",
                Map.of(
                    "enabled", true,
                    "endpoint", "https://example.invalid/latest.json",
                    "timeout-seconds", 9,
                    "notify-admins", false)));

    assertTrue(config.updateCheck().active());

    assertEquals("https://example.invalid/latest.json", config.updateCheck().endpoint());

    assertEquals(9, config.updateCheck().timeoutSeconds());

    assertFalse(config.updateCheck().notifyAdmins());
  }

  @Test
  void switchingItOffMeansNoRequestIsMade() {

    PluginConfig config =
        load(Map.of("update-check", Map.of("enabled", false)));

    assertFalse(config.updateCheck().enabled());

    assertFalse(config.updateCheck().active());
  }

  @Test
  void nonHttpEndpointsDisableTheCheck() {

    for (String endpoint : new String[] {"ftp://example.invalid/x", "not a url", "file:///tmp/x"}) {

      PluginConfig config =
          load(Map.of("update-check", Map.of("enabled", true, "endpoint", endpoint)));

      assertFalse(config.updateCheck().active(), () -> "accepted " + endpoint);
    }
  }

  @Test
  void blankEndpointDisablesTheCheck() {

    PluginConfig config = load(Map.of("update-check", Map.of("endpoint", "   ")));

    assertFalse(config.updateCheck().active());
  }

  @Test
  void timeoutIsClampedToTheSupportedRange() {

    assertEquals(
        1, load(Map.of("update-check", Map.of("timeout-seconds", 0))).updateCheck().timeoutSeconds());

    assertEquals(
        60,
        load(Map.of("update-check", Map.of("timeout-seconds", 600)))
            .updateCheck()
            .timeoutSeconds());
  }

  @Test
  void keysAreEditableInTheAdminConfigEditor() {

    assertTrue(ConfigKeys.find("update-check.enabled").isPresent());

    assertTrue(ConfigKeys.find("update-check.endpoint").isPresent());

    assertTrue(ConfigKeys.find("update-check.timeout-seconds").isPresent());

    assertTrue(ConfigKeys.find("update-check.notify-admins").isPresent());

    assertTrue(
        ConfigKeys.inSection("update-check").stream()
            .anyMatch(key -> key.path().equals("update-check.endpoint")));
  }
}
