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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NativeFormsConfigTest {

  private static Map<String, Object> fullDefaultsMap() {
    PluginConfig.NativeForms d = PluginConfig.NativeForms.defaults();
    Map<String, Object> map = new HashMap<>();
    map.put("enabled", d.enabled());
    map.put("callback-lifetime-minutes", d.callbackLifetimeMinutes());
    map.put("callback-max-uses", d.callbackMaxUses());
    map.put("submit-cooldown-millis", d.submitCooldownMillis());
    map.put("min-client-protocol", d.minClientProtocol());
    map.put("text-input-width", d.textInputWidth());
    map.put("input-max-chars", d.inputMaxChars());
    map.put("multiline-detail", d.multilineDetail());
    map.put("detail-max-lines", d.detailMaxLines());
    map.put("detail-height", d.detailHeight());
    map.put("body-max-chars", d.bodyMaxChars());
    map.put("menu-columns", d.menuColumns());
    map.put("list-page-size", d.listPageSize());
    return map;
  }

  private static PluginConfig load(Map<String, Object> values, List<String> warnings) {
    Map<String, Object> root = new HashMap<>();
    if (values != null) {
      root.put("native-forms", values);
    }
    return new ConfigLoader(warnings::add).load(new MapConfigSource(root));
  }

  @Test
  void disabledByDefaultAndMatchesRecordDefaults() {
    List<String> warnings = new ArrayList<>();
    PluginConfig config = load(null, warnings);

    PluginConfig.NativeForms forms = config.nativeForms();
    assertFalse(forms.enabled(), "native forms must default to disabled (AGENTS.md §5)");
    assertEquals(PluginConfig.NativeForms.defaults(), forms);
    assertEquals(771, forms.minClientProtocol(), "Minecraft 1.21.6 protocol default");
    assertEquals(13, ConfigKeys.inSection("native-forms").size());
  }

  @Test
  void validCustomValuesLoadWithoutSectionWarnings() {
    List<String> warnings = new ArrayList<>();
    Map<String, Object> values = fullDefaultsMap();
    values.put("enabled", true);
    values.put("callback-lifetime-minutes", 30);
    values.put("callback-max-uses", 16);
    values.put("submit-cooldown-millis", 2000);
    values.put("min-client-protocol", 772);
    values.put("text-input-width", 400);
    values.put("input-max-chars", 512);
    values.put("multiline-detail", false);
    values.put("detail-max-lines", 8);
    values.put("detail-height", 120);
    values.put("body-max-chars", 900);
    values.put("menu-columns", 3);
    values.put("list-page-size", 12);

    PluginConfig.NativeForms forms = load(values, warnings).nativeForms();
    assertTrue(forms.enabled());
    assertEquals(30, forms.callbackLifetimeMinutes());
    assertEquals(16, forms.callbackMaxUses());
    assertEquals(2000, forms.submitCooldownMillis());
    assertEquals(772, forms.minClientProtocol());
    assertEquals(400, forms.textInputWidth());
    assertEquals(512, forms.inputMaxChars());
    assertFalse(forms.multilineDetail());
    assertEquals(8, forms.detailMaxLines());
    assertEquals(120, forms.detailHeight());
    assertEquals(900, forms.bodyMaxChars());
    assertEquals(3, forms.menuColumns());
    assertEquals(12, forms.listPageSize());
    assertTrue(warnings.stream().noneMatch(w -> w.contains("native-forms") || w.contains("callback-")
        || w.contains("submit-cooldown") || w.contains("detail-height") || w.contains("menu-columns")
        || w.contains("list-page-size") || w.contains("body-max-chars") || w.contains("input-max-chars")
        || w.contains("min-client-protocol") || w.contains("text-input-width")));
  }

  @Test
  void outOfRangeNumbersAreClampedWithWarnings() {
    Map<String, Object> values = fullDefaultsMap();
    values.put("enabled", true);
    values.put("callback-lifetime-minutes", 0);
    values.put("callback-max-uses", 999);
    values.put("submit-cooldown-millis", 1);
    values.put("min-client-protocol", 0);
    values.put("text-input-width", 10);
    values.put("input-max-chars", 99999);
    values.put("detail-max-lines", 0);
    values.put("detail-height", 1);
    values.put("body-max-chars", 1);
    values.put("menu-columns", 0);
    values.put("list-page-size", 500);

    List<String> warnings = new ArrayList<>();
    PluginConfig.NativeForms forms = load(values, warnings).nativeForms();

    assertTrue(forms.enabled());
    assertEquals(1, forms.callbackLifetimeMinutes());
    assertEquals(64, forms.callbackMaxUses());
    assertEquals(200, forms.submitCooldownMillis());
    assertEquals(1, forms.minClientProtocol());
    assertEquals(100, forms.textInputWidth());
    assertEquals(1_024, forms.inputMaxChars());
    assertEquals(1, forms.detailMaxLines());
    assertEquals(32, forms.detailHeight());
    assertEquals(100, forms.bodyMaxChars());
    assertEquals(1, forms.menuColumns());
    assertEquals(24, forms.listPageSize());

    assertTrue(warnings.stream().anyMatch(w -> w.contains("callback-lifetime-minutes")));
    assertTrue(warnings.stream().anyMatch(w -> w.contains("submit-cooldown-millis")));
    assertTrue(warnings.stream().anyMatch(w -> w.contains("list-page-size")));
  }

  @Test
  void recordCompactConstructorClampsProgrammaticValues() {
    PluginConfig.NativeForms forms =
        new PluginConfig.NativeForms(
            true, -5, 0, 10, -1, 1, 1, true, 0, 0, 1, 0, 0);
    assertEquals(1, forms.callbackLifetimeMinutes());
    assertEquals(1, forms.callbackMaxUses());
    assertEquals(200, forms.submitCooldownMillis());
    assertEquals(1, forms.minClientProtocol());
    assertEquals(100, forms.textInputWidth());
    assertEquals(16, forms.inputMaxChars());
    assertEquals(1, forms.detailMaxLines());
    assertEquals(32, forms.detailHeight());
    assertEquals(100, forms.bodyMaxChars());
    assertEquals(1, forms.menuColumns());
    assertEquals(1, forms.listPageSize());
  }

  @Test
  void configKeysRegisteredWithHotReloadAndGettersMatch() {
    List<ConfigKey> keys = ConfigKeys.inSection("native-forms");
    assertEquals(13, keys.size());
    for (ConfigKey key : keys) {
      assertFalse(key.restartRequired(), key.path() + " should support hot reload");
      assertTrue(key.path().startsWith("native-forms."));
    }
    assertTrue(ConfigKeys.find("native-forms.enabled").isPresent());
    assertEquals(ConfigKey.Kind.BOOLEAN, ConfigKeys.find("native-forms.enabled").get().kind());
    assertEquals(ConfigKey.Kind.INTEGER, ConfigKeys.find("native-forms.menu-columns").get().kind());

    Map<String, Object> values = fullDefaultsMap();
    values.put("enabled", true);
    values.put("menu-columns", 4);
    PluginConfig config = load(values, new ArrayList<>());
    Object enabledVal = ConfigKeys.find("native-forms.enabled").get().getter().apply(config);
    Object columnsVal = ConfigKeys.find("native-forms.menu-columns").get().getter().apply(config);
    assertEquals(Boolean.TRUE, enabledVal);
    assertEquals(4, columnsVal);
  }
}
