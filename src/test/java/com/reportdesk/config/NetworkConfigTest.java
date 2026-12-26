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

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.reportdesk.core.EvidenceMeta;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.test.TestFixtures;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NetworkConfigTest {

  private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

  private static PluginConfig load(Map<String, Object> networkValues, List<String> warnings) {
    Map<String, Object> root = new HashMap<>();
    if (networkValues != null) {
      root.put("network", new HashMap<>(networkValues));
    }
    return new ConfigLoader(warnings::add).load(new MapConfigSource(root));
  }

  @Test
  void disabledByDefaultWithSafeDefaults() {
    List<String> warnings = new ArrayList<>();
    PluginConfig config = load(null, warnings);

    PluginConfig.Network network = config.network();
    assertFalse(network.enabled());
    assertEquals("", network.secret());
    assertEquals("local", network.punishRouting());
    assertEquals("network-sync", network.sharedDirectory());
    assertTrue(network.maintenanceAllowedOnThisNode());
    assertEquals(PluginConfig.Network.defaults().syncIntervalSeconds(), network.syncIntervalSeconds());
    assertTrue(warnings.stream().noneMatch(w -> w.startsWith("network.")));
  }

  @Test
  void enabledWithoutValidSecretFailsClosed() {
    for (String badSecret : List.of("", "short", "a".repeat(15), "a".repeat(257))) {
      List<String> warnings = new ArrayList<>();
      Map<String, Object> values = new HashMap<>();
      values.put("enabled", true);
      values.put("secret", badSecret);

      PluginConfig config = load(values, warnings);
      assertFalse(config.network().enabled(), "invalid secret length must disable network mode");
      assertTrue(warnings.stream().anyMatch(w -> w.contains("network.secret")));
    }

    PluginConfig valid = load(Map.of("enabled", true, "secret", VALID_SECRET), new ArrayList<>());
    assertTrue(valid.network().enabled());
  }

  @Test
  void invalidStringsFallBackAndInvalidNumbersAreClampedWithWarnings() {
    List<String> warnings = new ArrayList<>();
    Map<String, Object> values = new HashMap<>();
    values.put("enabled", true);
    values.put("secret", VALID_SECRET);
    values.put("node-id", "bad node/id");
    values.put("proxy-server-name", "bad name/with slash");
    values.put("shared-directory", "../outside");
    values.put("punish-routing", "everything");
    values.put("maintenance-node", "bad node!");
    values.put("sync-interval-seconds", 0);
    values.put("heartbeat-interval-seconds", 999999);
    values.put("node-offline-seconds", 1);
    values.put("clock-skew-seconds", 2);
    values.put("teleport-timeout-seconds", 1);
    values.put("punish-retention-seconds", 1);
    values.put("compact-after-events", 1);
    values.put("max-journal-size-mb", 1);
    values.put("tombstone-retention-hours", 0);
    values.put("notice-retention-hours", 0);
    values.put("max-dedup-entries", 10);

    PluginConfig.Network network = load(values, warnings).network();

    assertTrue(network.enabled());
    assertEquals("a-minecraft-server", network.nodeId());
    assertEquals("A_Minecraft_Server", network.proxyServerName());
    assertEquals("network-sync", network.sharedDirectory());
    assertEquals("local", network.punishRouting());
    assertEquals("", network.maintenanceNode());
    assertEquals(1, network.syncIntervalSeconds());
    assertEquals(600, network.heartbeatIntervalSeconds());
    assertEquals(15, network.nodeOfflineSeconds());
    assertEquals(10, network.clockSkewSeconds());
    assertEquals(5, network.teleportTimeoutSeconds());
    assertEquals(10, network.punishRetentionSeconds());
    assertEquals(50, network.compactAfterEvents());
    assertEquals(2, network.maxJournalSizeMb());
    assertEquals(1L, network.tombstoneRetentionHours());
    assertEquals(1L, network.noticeRetentionHours());
    assertEquals(1000, network.maxDedupEntries());
    assertTrue(warnings.size() >= 15);
  }

  @Test
  void casePreservingNodeIdAndMaintenanceDelegation() {
    Map<String, Object> values = new HashMap<>();
    values.put("node-id", "Surv1");
    values.put("maintenance-node", "surv1");

    PluginConfig.Network network = load(values, new ArrayList<>()).network();
    assertEquals("Surv1", network.nodeId());
    assertTrue(network.maintenanceAllowedOnThisNode());

    Map<String, Object> other = new HashMap<>();
    other.put("node-id", "Surv2");
    other.put("maintenance-node", "Surv1");
    assertFalse(load(other, new ArrayList<>()).network().maintenanceAllowedOnThisNode());
  }

  @Test
  void reportTargetServerSurvivesGsonAndWitherCopies() {
    Report original = new Report(
        1L, TestFixtures.ALICE, "Alice", TestFixtures.BOB, "Bob", "chat", "detail",
        ReportStatus.OPEN, 100L, 100L, null, "", 0L, null, "", 0L, "", "",
        List.of(), EvidenceMeta.none(), false, "lobby", ReportPriority.NORMAL, 0L, 0L,
        List.of(), 0L, List.of(), 0, "", "", "survival");

    Report claimed = original.withClaim(TestFixtures.STAFF, "Admin", 200L);
    assertEquals("survival", claimed.targetServer());
    assertEquals("lobby", claimed.server());

    Report parsed = new Gson().fromJson(new Gson().toJson(original), Report.class);
    assertEquals("survival", parsed.targetServer());

    // Legacy JSON saved before 1.2.0 has no targetServer field; compact constructor normalizes to "".
    var jsonObject = JsonParser.parseString(new Gson().toJson(original)).getAsJsonObject();
    jsonObject.remove("targetServer");
    Report legacy = new Gson().fromJson(jsonObject, Report.class);
    assertEquals("", legacy.targetServer());
  }

  @Test
  void networkSectionRegisteredInConfigKeysWithLabels() {
    assertEquals("network", ConfigKeys.sections().get(ConfigKeys.sections().size() - 1));
    assertEquals(23, ConfigKeys.inSection("network").size());
    assertTrue(ConfigKeys.find("network.enabled").isPresent());
    assertTrue(ConfigKeys.find("network.secret").isEmpty(), "secret is never exposed in GUI/chat editor");
  }
}
