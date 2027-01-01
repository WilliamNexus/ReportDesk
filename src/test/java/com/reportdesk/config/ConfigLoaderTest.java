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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class ConfigLoaderTest {

  @Test
  void bundledConfigLoadsWithoutWarnings() {

    List<String> warnings = new ArrayList<>();

    PluginConfig config = new ConfigLoader(warnings::add).load(bundledConfig());

    assertTrue(warnings.isEmpty(), () -> "unexpected warnings: " + warnings);

    // Default server name matches the vanilla default ("A Minecraft Server").
    assertEquals("A Minecraft Server", config.serverName());

    assertEquals("zh_CN", config.language());

    // Per-player language detection is enabled by default (safe to turn off; unsupported
    // client languages fall back to the default language).
    assertTrue(config.languageSettings().perPlayerEnabled());

    assertTrue(config.languageSettings().detectJava());

    assertEquals("data", config.storage().directory());

    assertEquals(50, config.storage().compactAfterEntries());

    assertEquals(360L, config.storage().compactIntervalMinutes());

    assertEquals(PluginConfig.WalFsyncMode.ALWAYS, config.storage().walFsyncMode());

    assertEquals(1000, config.storage().walFsyncIntervalMillis());

    assertEquals(60, config.limits().cooldownSeconds());

    assertEquals(10, config.limits().dailyLimit());

    assertEquals(10, config.reports().textPageSize());

    assertEquals(28, config.reports().guiPageSize());

    assertEquals(3, config.reports().statsTopTargets());

    assertEquals("ui.button.click", config.gui().soundClick());

    assertEquals("block.note_block.pling", config.notifications().staffSound());

    assertTrue(config.notifications().reporterQueueOffline());

    assertEquals(20, config.notifications().reporterMaxQueued());

    assertEquals(30, config.notifications().reporterQueueRetentionDays());

    assertTrue(config.notifications().watchlistEnabled());

    assertEquals(20, config.notifications().watchlistMaxTargets());

    assertTrue(config.notifications().watchlistNotifyOnReport());

    // Assign/transfer dedicated ping (roadmap P1#4) is on by default.
    assertTrue(config.notifications().assignNotifyEnabled());

    // Bulk-operation cap (roadmap P2#12) defaults to 50.
    assertEquals(50, config.reports().bulkMax());

    assertTrue(config.configEditor().enabled());

    assertTrue(config.configEditor().backupOnSave());

    assertEquals(5, config.configEditor().maxBackups());

    assertEquals(256, config.configEditor().maxValueLength());

    assertTrue(config.gui().admin().enabled());

    assertTrue(config.gui().admin().confirmDestructive());

    assertEquals(20, config.evidence().chatLogSize());

    assertEquals(256, config.evidence().chatMaxLength());

    assertEquals(80, config.evidence().displayNameMaxLength());

    assertEquals(7, config.categories().size());

    assertEquals("cheating", config.category("hack").orElseThrow().id());

    assertEquals("high", config.category("cheating").orElseThrow().severity().id());

    assertEquals("other", config.defaultCategory());

    assertEquals(5, config.reports().staffStatsTop());

    assertTrue(config.reports().priority().enabled());

    assertEquals(3, config.reports().priority().repeatOffenderThreshold());

    assertEquals("high", config.reports().priority().repeatOffenderLevel().id());

    assertEquals(15, config.reports().priority().overdueCheckMinutes());

    assertEquals(
        2, config.reports().priority().slaHours(com.reportdesk.core.ReportPriority.URGENT));

    assertEquals(72, config.reports().priority().slaHours(com.reportdesk.core.ReportPriority.LOW));

    assertTrue(config.replies().enabled());

    assertTrue(config.replies().allowPlayerReplies());

    assertEquals(300, config.replies().maxLength());

    assertEquals(50, config.replies().maxPerReport());

    assertTrue(config.replies().notifyOnReply());

    assertFalse(config.reports().chatReport().enabled());

    assertEquals("chat", config.reports().chatReport().category());

    assertEquals(5, config.reports().chatReport().maxSelected());

    assertFalse(config.chatReportAvailable());

    assertEquals(2, config.priorityPolicy().slaHours(com.reportdesk.core.ReportPriority.URGENT));

    assertFalse(config.evidence().enabled());

    assertFalse(config.evidence().blockBreak().enabled());

    assertFalse(config.evidence().movement().enabled());

    assertFalse(config.evidence().autoDetect().enabled());

    // Chat-spam detection (roadmap P2 #16): enhancement layer, off by default.
    assertFalse(config.evidence().autoDetect().chatSpamEnabled());

    assertEquals(60, config.evidence().autoDetect().chatSpamThreshold());

    assertFalse(config.punishments().enabled());
  }

  @Test
  void emptyConfigUsesSafeDefaults() {

    List<String> warnings = new ArrayList<>();

    PluginConfig config = new ConfigLoader(warnings::add).load(new MapConfigSource(Map.of()));

    assertEquals(50, config.storage().compactAfterEntries());

    assertEquals(360L, config.storage().compactIntervalMinutes());

    assertEquals(PluginConfig.WalFsyncMode.ALWAYS, config.storage().walFsyncMode());

    assertEquals(1000, config.storage().walFsyncIntervalMillis());

    assertEquals(60, config.limits().cooldownSeconds());

    assertEquals(10, config.limits().dailyLimit());

    assertEquals(10, config.reports().textPageSize());

    assertEquals(28, config.reports().guiPageSize());

    assertEquals(3, config.reports().statsTopTargets());

    assertEquals(2, config.security().detailMinLength());

    assertEquals(200, config.security().detailMaxLength());

    assertTrue(config.gui().admin().enabled());

    assertTrue(config.gui().admin().confirmDestructive());

    assertNotNull(config.categories());

    assertEquals(1, config.categories().size());

    assertEquals("other", config.defaultCategory());

    // New webhook / SLA / audit defaults (roadmap P1 #5, P1 #7, P2 #10).
    assertEquals("", config.notifications().webhook().secondaryUrl());

    assertTrue(config.notifications().webhook().slaEventsEnabled());

    // Assign/transfer dedicated ping defaults on (roadmap P1#4).
    assertTrue(config.notifications().assignNotifyEnabled());

    // Bulk-operation cap defaults to 50 (roadmap P2#12).
    assertEquals(50, config.reports().bulkMax());

    assertFalse(config.notifications().sla().weeklyEnabled());

    assertEquals(168, config.notifications().sla().weeklyIntervalHours());

    assertEquals(0, config.audit().maxFileSizeMb());

    // Default server name matches the vanilla default ("A Minecraft Server").
    assertEquals("A Minecraft Server", config.serverName());

    // Per-player language detection defaults: enabled, with Java-client probing on.
    assertTrue(config.languageSettings().perPlayerEnabled());

    assertTrue(config.languageSettings().detectJava());

    assertFalse(warnings.isEmpty());
  }

  @Test
  void invalidValuesAreClampedOrReplaced() {

    Map<String, Object> root =
        Map.of(
            "storage", Map.of("directory", "../outside"),
            "limits", Map.of("cooldown-seconds", -5, "daily-limit", 999_999),
            "security",
                Map.of(
                    "detail-min-length", 50,
                    "detail-max-length", 10,
                    "player-name-pattern", "["),
            "notifications",
                Map.of(
                    "webhook", Map.of("enabled", true, "url", "ftp://example.com/hook"),
                    "reporter", Map.of("max-queued", 0, "queue-retention-days", -1),
                    "watchlist", Map.of("max-targets", 999)),
            "reports",
                Map.of(
                    "categories",
                    Map.of("broken", "not-a-section"),
                    "default-category",
                    "does-not-exist",
                    "stats-top-targets",
                    99),
            "config-editor", Map.of("max-backups", -5, "max-value-length", 0));

    List<String> warnings = new ArrayList<>();

    PluginConfig config = new ConfigLoader(warnings::add).load(new MapConfigSource(root));

    assertEquals("data", config.storage().directory());

    assertEquals(0, config.limits().cooldownSeconds());

    assertEquals(10_000, config.limits().dailyLimit());

    assertEquals(50, config.security().detailMaxLength());

    assertEquals(20, config.reports().statsTopTargets());

    assertEquals(ConfigLoader.DEFAULT_PLAYER_PATTERN, config.security().playerNamePattern());

    assertFalse(config.notifications().webhook().enabled());

    assertEquals(1, config.notifications().reporterMaxQueued());

    assertEquals(0, config.notifications().reporterQueueRetentionDays());

    assertEquals(200, config.notifications().watchlistMaxTargets());

    assertEquals(0, config.configEditor().maxBackups());

    assertEquals(1, config.configEditor().maxValueLength());

    assertEquals(1, config.categories().size());

    assertEquals("other", config.defaultCategory());

    assertFalse(warnings.isEmpty());
  }

  @Test
  void chatReportRequiresEvidenceChatCaptureAndAValidCategory() {

    List<String> warnings = new ArrayList<>();

    PluginConfig aliasResolution =
        new ConfigLoader(warnings::add).load(chatConfig(true, "insult", 3, true, true));

    assertTrue(aliasResolution.reports().chatReport().enabled());

    assertEquals("chat", aliasResolution.reports().chatReport().category());

    assertEquals(3, aliasResolution.reports().chatReport().maxSelected());

    assertTrue(aliasResolution.chatReportAvailable());

    assertFalse(
        new ConfigLoader(warnings::add)
            .load(chatConfig(true, "chat", 5, false, true))
            .chatReportAvailable());

    assertFalse(
        new ConfigLoader(warnings::add)
            .load(chatConfig(true, "chat", 5, true, false))
            .chatReportAvailable());
  }

  @Test
  void unknownOrDisabledChatCategoryDisablesThePicker() {

    List<String> unknownWarnings = new ArrayList<>();

    PluginConfig unknown =
        new ConfigLoader(unknownWarnings::add)
            .load(chatConfig(true, "missing-category", 5, true, true));

    assertFalse(unknown.reports().chatReport().enabled());

    assertFalse(unknown.chatReportAvailable());

    assertTrue(
        unknownWarnings.stream().anyMatch(warning -> warning.contains("chat-report.category")),
        () -> "expected a chat-report warning, got " + unknownWarnings);

    List<String> disabledWarnings = new ArrayList<>();

    PluginConfig disabled =
        new ConfigLoader(disabledWarnings::add).load(chatConfig(true, "disabled", 5, true, true));

    assertFalse(disabled.reports().chatReport().enabled());

    assertFalse(disabled.chatReportAvailable());

    assertTrue(
        disabledWarnings.stream().anyMatch(warning -> warning.contains("chat-report.category")),
        () -> "expected a chat-report warning, got " + disabledWarnings);
  }

  @Test
  void chatReportMaxSelectedIsClamped() {

    List<String> warnings = new ArrayList<>();

    PluginConfig tooSmall =
        new ConfigLoader(warnings::add).load(chatConfig(true, "chat", 0, true, true));

    assertEquals(1, tooSmall.reports().chatReport().maxSelected());

    PluginConfig tooLarge =
        new ConfigLoader(warnings::add).load(chatConfig(true, "chat", 500, true, true));

    assertEquals(100, tooLarge.reports().chatReport().maxSelected());
  }

  private static MapConfigSource chatConfig(
      boolean enabled, String category, int maxSelected, boolean evidenceEnabled, boolean chatLog) {

    return new MapConfigSource(
        Map.of(
            "reports",
                Map.of(
                    "categories",
                        Map.of(
                            "chat",
                                Map.of(
                                    "display",
                                    "Chat",
                                    "icon",
                                    "PAPER",
                                    "aliases",
                                    List.of("insult"),
                                    "enabled",
                                    true),
                            "disabled",
                                Map.of(
                                    "display", "Disabled",
                                    "icon", "BARRIER",
                                    "enabled", false)),
                    "default-category", "chat",
                    "chat-report",
                        Map.of(
                            "enabled", enabled,
                            "category", category,
                            "max-selected", maxSelected)),
            "evidence",
                Map.of(
                    "enabled",
                    evidenceEnabled,
                    "capture-on-report",
                    true,
                    "capture",
                    Map.of("chat-log", chatLog))));
  }

  @Test
  void smartPriorityDefaultsAreDisabledAndSafe() {

    List<String> warnings = new ArrayList<>();

    PluginConfig config = new ConfigLoader(warnings::add).load(bundledConfig());

    assertTrue(warnings.isEmpty(), "unexpected warnings: " + warnings);

    assertFalse(config.smartPriority().enabled());

    assertEquals(30, config.smartPriority().reporterCredibilityWeight());

    assertEquals(20, config.smartPriority().targetHistoryWeight());

    assertEquals(25, config.smartPriority().detailQualityWeight());

    assertEquals(10, config.smartPriority().chatEvidenceWeight());

    assertEquals(15, config.smartPriority().categorySeverityWeight());

    assertEquals(90, config.smartPriority().urgentScore());

    assertEquals(70, config.smartPriority().highScore());

    assertEquals(30, config.smartPriority().garbageScore());

    assertEquals(
        PluginConfig.SmartPriority.GarbageAction.FLAG, config.smartPriority().garbageAction());
  }

  @Test
  void smartPriorityThresholdsAreClampedIntoOrder() {

    MapConfigSource source =
        new MapConfigSource(
            Map.of(
                "smart-priority",
                    Map.of(
                        "enabled",
                        true,
                        "thresholds",
                        Map.of(
                            "urgent-score", 40,
                            "high-score", 80,
                            "garbage-score", 90),
                        "garbage-action", "auto-close")));

    List<String> ignored = new ArrayList<>();

    PluginConfig config = new ConfigLoader(ignored::add).load(source);

    PluginConfig.SmartPriority smart = config.smartPriority();

    assertEquals(40, smart.urgentScore());

    assertEquals(40, smart.highScore()); // clamped below urgent

    assertEquals(40, smart.garbageScore()); // clamped below high

    assertEquals(PluginConfig.SmartPriority.GarbageAction.AUTO_CLOSE, smart.garbageAction());
  }

  @Test
  void walFsyncModeAndIntervalAreValidated() {

    List<String> warnings = new ArrayList<>();

    PluginConfig interval =
        new ConfigLoader(warnings::add)
            .load(
                new MapConfigSource(
                    Map.of(
                        "storage",
                        Map.of(
                            "wal-fsync-mode", "INTERVAL",
                            "wal-fsync-interval-millis", 250))));

    assertEquals(PluginConfig.WalFsyncMode.INTERVAL, interval.storage().walFsyncMode());
    assertEquals(250, interval.storage().walFsyncIntervalMillis());

    PluginConfig off =
        new ConfigLoader(warnings::add)
            .load(
                new MapConfigSource(
                    Map.of("storage", Map.of("wal-fsync-mode", "off"))));

    assertEquals(PluginConfig.WalFsyncMode.OFF, off.storage().walFsyncMode());

    PluginConfig invalid =
        new ConfigLoader(warnings::add)
            .load(
                new MapConfigSource(
                    Map.of(
                        "storage",
                        Map.of(
                            "wal-fsync-mode", "sometimes",
                            "wal-fsync-interval-millis", -5))));

    assertEquals(PluginConfig.WalFsyncMode.ALWAYS, invalid.storage().walFsyncMode());
    assertEquals(0, invalid.storage().walFsyncIntervalMillis());
    assertTrue(
        warnings.stream().anyMatch(w -> w.contains("storage.wal-fsync-mode 'sometimes' is invalid")),
        () -> "expected invalid mode warning: " + warnings);
  }

  private static MapConfigSource bundledConfig() {

    try (InputStream input = ConfigLoaderTest.class.getResourceAsStream("/config.yml")) {

      assertNotNull(input, "bundled config.yml");

      Object loaded = new Yaml().load(input);

      assertTrue(loaded instanceof Map<?, ?>, "config.yml must be a mapping");

      return new MapConfigSource((Map<?, ?>) loaded);

    } catch (java.io.IOException exception) {

      throw new AssertionError(exception);
    }
  }
}
