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
 * Pins the bStats telemetry settings: the switch is on by default (bStats convention) but the
 * client must stay completely idle until a real plugin id is configured, because bStats issues
 * that id only after the plugin is registered on its website.
 */
class MetricsConfigTest {

  @Test
  void defaultsKeepTelemetryIdleUntilAnIdIsConfigured() {

    PluginConfig config = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

    assertTrue(config.metrics().enabled());

    assertEquals(0, config.metrics().serviceId());

    assertFalse(config.metrics().active());
  }

  @Test
  void activeRequiresBothTheSwitchAndAPositiveId() {

    assertTrue(new PluginConfig.Metrics(true, 12_345, 60).active());

    assertFalse(new PluginConfig.Metrics(false, 12_345, 60).active());

    assertFalse(new PluginConfig.Metrics(true, 0, 60).active());
  }

  @Test
  void negativeIdsAreClampedToZero() {

    assertEquals(0, new PluginConfig.Metrics(true, -7, 60).serviceId());

    assertFalse(new PluginConfig.Metrics(true, -7, 60).active());
  }

  @Test
  void sectionIsReadFromConfig() {

    PluginConfig config =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of("metrics", Map.of("enabled", false, "service-id", 4321))));

    assertFalse(config.metrics().enabled());

    assertEquals(4321, config.metrics().serviceId());

    assertFalse(config.metrics().active());
  }

  @Test
  void outOfRangeServiceIdFallsBackToTheSafeBoundary() {

    PluginConfig negative =
        new ConfigLoader(ignored -> {})
            .load(new MapConfigSource(Map.of("metrics", Map.of("service-id", -5))));

    assertEquals(0, negative.metrics().serviceId());

    assertFalse(negative.metrics().active());
  }

  @Test
  void keysAreEditableInTheAdminConfigEditor() {

    assertTrue(ConfigKeys.find("metrics.enabled").isPresent());

    assertTrue(ConfigKeys.find("metrics.service-id").isPresent());

    assertTrue(
        ConfigKeys.inSection("metrics").stream()
            .anyMatch(key -> key.path().equals("metrics.enabled")));

    assertTrue(
        ConfigKeys.inSection("metrics").stream()
            .anyMatch(key -> key.path().equals("metrics.service-id")));
  }
}
