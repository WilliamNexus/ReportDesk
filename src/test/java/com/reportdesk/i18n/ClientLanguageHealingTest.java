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

package com.reportdesk.i18n;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Source guards for the client-language self-healing path. Detection alone is not enough: the
 * per-player message lookup must go through the throttled re-probe, and the join-time recheck must
 * use the region-aware scheduler so it actually runs on Folia. These guards keep both halves of
 * that wiring in place.
 */
class ClientLanguageHealingTest {

  private static final Path PLUGIN =
      Path.of("src", "main", "java", "com", "reportdesk", "ReportDeskPlugin.java");

  private static final Path LISTENER =
      Path.of(
          "src",
          "main",
          "java",
          "com",
          "reportdesk",
          "listener",
          "PlayerSessionListener.java");

  private static String read(Path path) throws IOException {
    return Files.readString(path, StandardCharsets.UTF_8);
  }

  @Test
  void messagesForUsesTheSelfHealingLookup() throws IOException {

    String plugin = read(PLUGIN);

    assertTrue(
        plugin.contains("playerLanguageResolver.resolveIfStale("),
        "messagesFor must re-probe through resolveIfStale so a late/switched locale is picked up");

    // The old pure-cache read must not be used to pick the language any more.
    String messagesFor = plugin.substring(plugin.indexOf("public Messages messagesFor("));
    String body = messagesFor.substring(0, Math.min(messagesFor.indexOf("\n  }"), messagesFor.length()));
    assertFalse(
        body.contains("playerLanguageResolver.cached("),
        "messagesFor must not rely on the stale cache-only lookup");
  }

  @Test
  void joinRecheckUsesRegionAwareScheduler() throws IOException {

    String listener = read(LISTENER);

    assertTrue(
        listener.contains("plugin.taskScheduler()"),
        "the join-time locale recheck must go through the Folia-safe region scheduler");
    assertTrue(
        listener.contains(".forPlayer("),
        "the recheck should be bound to the owning player's region/thread");

    assertFalse(
        listener.contains("Bukkit.getScheduler()"),
        "legacy Bukkit scheduler in the session listener is not Folia-safe");
    assertFalse(
        listener.contains("runTaskLater"),
        "the join recheck must not use the legacy delayed scheduler");
  }
}
