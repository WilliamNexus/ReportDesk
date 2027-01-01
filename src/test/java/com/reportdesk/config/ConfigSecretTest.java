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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Verifies the secret-key semantics that keep credentials out of display and write paths. */
class ConfigSecretTest {

  private static final Set<String> SECRET_PATHS =
      Set.of(
          "notifications.webhook.url",
          "notifications.webhook.secondary-url",
          "security.ip-hash-salt",
          "network.shared-directory",
          "web-api.agent.api-key");

  @Test
  void sensitiveKeysAreMarkedSecretAndOthersAreNot() {

    Set<String> marked = new java.util.HashSet<>();
    for (ConfigKey key : ConfigKeys.all()) {

      if (key.secret()) {
        marked.add(key.path());
        assertEquals(ConfigKey.Kind.STRING, key.kind(), () -> "secret key must be STRING: " + key.path());
      }
    }

    assertEquals(SECRET_PATHS, marked);
  }

  @Test
  void displayMasksNonEmptySecretValuesAndLeavesEmptyValuesEmpty() {

    for (String path : SECRET_PATHS) {
      ConfigKey key = ConfigKeys.find(path).orElseThrow();

      assertEquals(ConfigKey.MASK, key.display("super-secret-value"), () -> "mask missing for " + path);
      assertEquals("", key.display(""), () -> "empty value must stay empty for " + path);
      assertEquals("", key.display(null), () -> "null value must stay empty for " + path);
      assertTrue(ConfigKey.isMask(ConfigKey.MASK));
      assertFalse(ConfigKey.isMask("super-secret-value"));

      assertThrows(
          IllegalArgumentException.class,
          () -> key.parse(ConfigKey.MASK),
          () -> "mask must not be accepted as a new value for " + path);
      assertEquals("new-secret", key.parse("new-secret"));
    }
  }

  @Test
  void publicUiKeysExistAndContainNoSecretKeys() {

    for (String path : ConfigKeys.PUBLIC_UI_KEYS) {
      ConfigKey key = ConfigKeys.find(path).orElseThrow(() -> new AssertionError("missing public key " + path));
      assertFalse(key.secret(), () -> "public UI key must not be secret: " + path);
    }

    for (String path : SECRET_PATHS) {
      assertFalse(ConfigKeys.PUBLIC_UI_KEYS.contains(path), () -> "secret key in public UI set: " + path);
    }
  }

  @Test
  void nonSecretKeysKeepClearTextDisplay() {

    ConfigKey serverName = ConfigKeys.find("server-name").orElseThrow();
    assertFalse(serverName.secret());
    assertEquals("My Server", serverName.display("My Server"));
    assertEquals("My Server", serverName.parse("My Server"));

    ConfigKey legacy = new ConfigKey(
        "legacy.key", ConfigKey.Kind.STRING, List.of(), config -> "plain", false);
    assertFalse(legacy.secret());
    assertEquals("plain", legacy.display("plain"));
  }

  @Test
  void configLoaderRetainsValuesForSecretKeys() {

    PluginConfig config = new ConfigLoader(ignored -> {}).load(new MapConfigSource(Map.of(
        "notifications", Map.of("webhook", Map.of("url", "https://discord.com/api/webhooks/1/SECRET")),
        "security", Map.of("ip-hash-salt", "SALT-VALUE"))));

    assertEquals("https://discord.com/api/webhooks/1/SECRET", ConfigKeys.find("notifications.webhook.url").orElseThrow().current(config));
    assertEquals("SALT-VALUE", ConfigKeys.find("security.ip-hash-salt").orElseThrow().current(config));
    assertEquals(ConfigKey.MASK, ConfigKeys.find("notifications.webhook.url").orElseThrow().display(ConfigKeys.find("notifications.webhook.url").orElseThrow().current(config)));
  }
}
