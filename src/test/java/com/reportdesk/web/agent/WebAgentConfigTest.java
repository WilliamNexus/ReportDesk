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

package com.reportdesk.web.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.MapConfigSource;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.web.WebAgentConfig;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebAgentConfigTest {

  @Test
  void defaultsAreDisabledAndAllThresholdsComeFromConfig() {
    PluginConfig defaults = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of()));
    WebAgentConfig agent = defaults.webApi().agent();

    assertFalse(agent.enabled());
    assertFalse(agent.configured());
    assertEquals("", agent.apiKey());
    assertEquals(WebAgentConfig.DEFAULT_TIMEOUT_SECONDS, agent.timeoutSeconds());
    assertEquals(WebAgentConfig.DEFAULT_MAX_TOOL_ROUNDS, agent.maxToolRounds());
    assertEquals(WebAgentConfig.DEFAULT_MAX_PROMPT_CHARS, agent.maxPromptChars());
    assertEquals(WebAgentConfig.DEFAULT_TEMPERATURE, agent.temperature(), 0.0001);
    assertTrue(agent.requireConfirmDestructive());
    assertTrue(ConfigKeys.find("web-api.agent.api-key").orElseThrow().secret());
    assertTrue(ConfigKeys.isWebApiKey("web-api.agent.enabled"));
  }

  @Test
  void endpointNormalisesBaseAndFullCompletionsUrls() {
    WebAgentConfig base = agent("https://api.openai.com/v1", "gpt-4o-mini");
    assertEquals("https://api.openai.com/v1/chat/completions", base.endpoint());
    assertTrue(base.configured());

    WebAgentConfig trailing = agent("https://api.deepseek.com/v1///", "deepseek-chat");
    assertEquals("https://api.deepseek.com/v1/chat/completions", trailing.endpoint());

    WebAgentConfig full =
        agent("https://api.openai.com/v1/chat/completions", "gpt-4o-mini");
    assertEquals("https://api.openai.com/v1/chat/completions", full.endpoint());
  }

  @Test
  void endpointGuardAllowsHttpsAndLoopbackHttpOnly() {
    assertTrue(agent("https://api.openai.com/v1", "m").endpointAllowed());
    assertTrue(agent("http://127.0.0.1:11434/v1", "llama3.1").endpointAllowed());
    assertTrue(agent("http://localhost:11434/v1", "llama3.1").endpointAllowed());
    assertTrue(agent("http://[::1]:11434/v1", "llama3.1").endpointAllowed());

    assertFalse(agent("http://192.168.1.8:11434/v1", "m").endpointAllowed());
    assertFalse(agent("http://169.254.169.254/latest/meta-data", "m").endpointAllowed());
    assertFalse(agent("https://169.254.169.254/v1", "m").endpointAllowed());
    assertFalse(agent("file:///etc/passwd", "m").endpointAllowed());
    assertFalse(agent("https://user:pass@example.com/v1", "m").endpointAllowed());
    assertFalse(agent("https://example.com/v1\nX-Injected: 1", "m").endpointAllowed());
    assertFalse(agent("https://example.com/v1", "").configured());
  }

  @Test
  void invalidThresholdsAreClampedAndTemperatureIsBounded() {
    WebAgentConfig clamped =
        new WebAgentConfig(
            true,
            "https://example.com/v1",
            "sk-test",
            "m",
            "",
            -5,
            99,
            1,
            0,
            0,
            1,
            1,
            1,
            1,
            true,
            9.0);
    assertEquals(WebAgentConfig.DEFAULT_TIMEOUT_SECONDS, clamped.timeoutSeconds());
    assertEquals(8, clamped.maxToolRounds());
    assertEquals(2, clamped.maxContextMessages());
    assertEquals(WebAgentConfig.DEFAULT_HISTORY_LIMIT, clamped.historyLimit());
    assertEquals(WebAgentConfig.DEFAULT_RATE_LIMIT_PER_MINUTE, clamped.rateLimitPerMinute());
    assertEquals(20, clamped.maxPromptChars());
    assertEquals(4_096, clamped.maxResponseBytes());
    assertEquals(10, clamped.confirmationTtlSeconds());
    assertEquals(WebAgentConfig.DEFAULT_TEMPERATURE, clamped.temperature(), 0.0001);
  }

  @Test
  void configLoaderReadsAgentSectionAndWarnsOnIncompleteSetup() {
    java.util.List<String> warnings = new java.util.ArrayList<>();
    PluginConfig config =
        new ConfigLoader(warnings::add)
            .load(
                new MapConfigSource(
                    Map.of(
                        "web-api",
                        Map.of(
                            "agent",
                            Map.of(
                                "enabled", true,
                                "base-url", "https://api.deepseek.com/v1",
                                "model", "deepseek-chat",
                                "api-key", "sk-123",
                                "max-tool-rounds", 6,
                                "temperature", "0.4")))));
    WebAgentConfig agent = config.webApi().agent();
    assertTrue(agent.enabled());
    assertEquals("sk-123", agent.apiKey());
    assertEquals("deepseek-chat", agent.model());
    assertEquals(6, agent.maxToolRounds());
    assertEquals(0.4, agent.temperature(), 0.0001);
    assertTrue(agent.configured());
    // A partial MapConfigSource omits other integer settings and triggers generic default
    // warnings; none of them may come from the agent section itself.
    assertTrue(
        warnings.stream().noneMatch(w -> w.contains("web-api.agent")),
        () -> "unexpected agent config warnings: " + warnings);

    ConfigKey key = ConfigKeys.find("web-api.agent.api-key").orElseThrow();
    assertEquals(ConfigKey.MASK, key.display("sk-123"));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> key.parse(ConfigKey.MASK));
  }

  private static WebAgentConfig agent(String baseUrl, String model) {
    return new WebAgentConfig(
        true, baseUrl, "", model, "", 30, 4, 20, 40, 10, 2000, 262144, 120, 300, true, 0.2);
  }
}
