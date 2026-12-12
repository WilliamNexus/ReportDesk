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

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * P2#21: the manual post-processing action layer (one-click punish / reward after a RESOLVED
 * close). Enhancement layer, off by default; command lists are structural, the switch hot-reloads.
 */
class PostProcessConfigTest {

  @Test
  void defaultsAreDisabledWithNoTemplates() {

    PluginConfig config =
        new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));

    PluginConfig.PostProcess postProcess = config.postProcess();

    assertFalse(postProcess.enabled());

    assertTrue(postProcess.punishmentCommands().isEmpty());

    assertTrue(postProcess.rewardCommands().isEmpty());

    assertFalse(postProcess.hasAny());

    assertEquals(PluginConfig.PostProcess.MAX_PER_COMMAND_DEFAULT, postProcess.maxPerCommand());
  }

  @Test
  void bundledConfigLoadsPostProcessWithoutWarnings() {

    List<String> warnings = new ArrayList<>();

    PluginConfig config = new ConfigLoader(warnings::add).load(bundledConfig());

    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);

    PluginConfig.PostProcess postProcess = config.postProcess();

    assertFalse(postProcess.enabled());

    assertFalse(postProcess.hasAny());
  }

  @Test
  void enabledAndTemplatesAreReadFromConfig() {

    MapConfigSource source =
        new MapConfigSource(
            Map.of(
                "post-process",
                    Map.of(
                        "enabled",
                        true,
                        "punishment-commands",
                        List.of("ban %player% 10d %reason%", "slowban %player%"),
                        "reward-commands",
                        List.of("reward %reporter% 100"),
                        "max-per-command",
                        128)));

    PluginConfig config = new ConfigLoader(ignored -> {}).load(source);

    PluginConfig.PostProcess postProcess = config.postProcess();

    assertTrue(postProcess.enabled());

    assertEquals(
        List.of("ban %player% 10d %reason%", "slowban %player%"),
        postProcess.punishmentCommands());

    assertEquals(List.of("reward %reporter% 100"), postProcess.rewardCommands());

    assertTrue(postProcess.hasAny());

    assertEquals(128, postProcess.maxPerCommand());
  }

  @Test
  void maxPerCommandIsClampedToTheAllowedRange() {

    // The loader clamps the configured value into [1, 2000] before it reaches the record.
    PluginConfig tooSmall =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of("post-process", Map.of("max-per-command", 0))));

    assertEquals(1, tooSmall.postProcess().maxPerCommand());

    PluginConfig tooLarge =
        new ConfigLoader(ignored -> {})
            .load(
                new MapConfigSource(
                    Map.of("post-process", Map.of("max-per-command", 99_999))));

    assertEquals(2000, tooLarge.postProcess().maxPerCommand());
  }

  @Test
  void postProcessEnabledIsAReloadableConfigKey() {

    var key = ConfigKeys.find("post-process.enabled");

    assertTrue(key.isPresent());

    assertEquals(ConfigKey.Kind.BOOLEAN, key.get().kind());

    assertFalse(key.get().restartRequired());

    // The key appears under the post-process section for the in-game editor.
    assertTrue(
        ConfigKeys.inSection("post-process")
            .stream()
            .anyMatch(k -> k.path().equals("post-process.enabled")));
  }

  @Test
  void postProcessMaxPerCommandAndBedrockFormsAreReloadableConfigKeys() {

    var maxPerCommand = ConfigKeys.find("post-process.max-per-command");

    assertTrue(maxPerCommand.isPresent(), "post-process.max-per-command must be editable in game");

    assertEquals(ConfigKey.Kind.INTEGER, maxPerCommand.get().kind());

    assertFalse(maxPerCommand.get().restartRequired());

    var bedrock = ConfigKeys.find("bedrock-forms.enabled");

    assertTrue(bedrock.isPresent(), "bedrock-forms.enabled must be editable in game");

    assertEquals(ConfigKey.Kind.BOOLEAN, bedrock.get().kind());

    assertFalse(bedrock.get().restartRequired());

    // The new bedrock-forms section is reachable from the in-game editor.
    assertTrue(
        ConfigKeys.inSection("bedrock-forms")
            .stream()
            .anyMatch(k -> k.path().equals("bedrock-forms.enabled")));
  }

  private static MapConfigSource bundledConfig() {

    try (InputStream input = PostProcessConfigTest.class.getResourceAsStream("/config.yml")) {

      Object loaded = new Yaml().load(input);

      return new MapConfigSource((Map<?, ?>) loaded);

    } catch (java.io.IOException exception) {

      throw new AssertionError(exception);
    }
  }
}
