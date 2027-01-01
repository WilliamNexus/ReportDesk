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

package com.reportdesk.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Tests for optional trajectory extra fields and the safe JSON export document (roadmap R4). */
class MovementExportTest {

  @Test
  void extraFieldsDefaultToOffAndCanBeEnabledExplicitly() {

    PluginConfig defaults = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

    assertFalse(defaults.evidence().movement().extraFieldsEnabled());

    PluginConfig enabled =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of(
                        "evidence",
                        Map.of(
                            "movement",
                            Map.of("extra-fields", Map.of("enabled", true))))));

    assertTrue(enabled.evidence().movement().extraFieldsEnabled());
  }

  @Test
  void parseReturnsEmptyOnMissingOrCorruptInputWithoutThrowing() {

    assertTrue(MovementExport.parse(null).samples().isEmpty());
    assertTrue(MovementExport.parse("").samples().isEmpty());
    assertTrue(MovementExport.parse("   \n").samples().isEmpty());
    assertTrue(MovementExport.parse("{not json").samples().isEmpty());
    assertTrue(MovementExport.parse("[]").samples().isEmpty());
    assertTrue(MovementExport.parse("{\"schema\":\"other\",\"samples\":[]}").samples().isEmpty());
    assertTrue(MovementExport.parse("{\"schema\":\"movement-export-v1\",\"samples\":\"bad\"}").samples().isEmpty());
  }

  @Test
  void jsonRoundTripKeepsOptionalFieldsAndContainsNoSensitiveKeys() {

    MovementExport.Document document =
        new MovementExport.Document(
            MovementExport.SCHEMA,
            1_700_000_000_000L,
            "Steve",
            true,
            List.of(
                new MovementExport.Sample(1_699_999_999_000L, "world", 1.5d, 64.0d, -2.0d, true,
                    90.0f, -10.0f, 0.1d, -0.2d, 0.3d),
                new MovementExport.Sample(1_699_999_999_100L, "world", 1.6d, 64.0d, -2.0d, false,
                    null, null, null, null, null)));

    String json = MovementExport.toJson(document);

    assertFalse(json.toLowerCase(java.util.Locale.ROOT).contains("ip"), "no IP field in export");
    assertFalse(json.contains("ipHash"), "no hashed IP in export");
    assertFalse(json.contains("reporter"), "no reporter identity in export");

    MovementExport.Document parsed = MovementExport.parse(json);

    assertEquals(MovementExport.SCHEMA, parsed.schema());
    assertEquals("Steve", parsed.target());
    assertTrue(parsed.extraFields());
    assertEquals(2, parsed.samples().size());
    assertEquals(90.0f, parsed.samples().get(0).yaw());
    assertEquals(0.3d, parsed.samples().get(0).vz());
    assertEquals(null, parsed.samples().get(1).yaw());
    assertEquals("world", parsed.samples().get(1).world());
  }
}
