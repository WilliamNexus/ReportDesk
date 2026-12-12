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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * Pure-function tests for the client-language to bundled-language mapping that
 * {@link PlayerLanguageResolver} exposes for per-player UI language selection.
 */
class PlayerLanguageResolverTest {

  @Test
  void mapsEachSupportedLanguageFromCommonTags() {

    assertEquals("en_US", PlayerLanguageResolver.mapToSupportedLanguage("en"));

    assertEquals("en_US", PlayerLanguageResolver.mapToSupportedLanguage("en-US"));

    assertEquals("en_US", PlayerLanguageResolver.mapToSupportedLanguage("en_GB"));

    assertEquals("zh_CN", PlayerLanguageResolver.mapToSupportedLanguage("zh"));

    assertEquals("zh_CN", PlayerLanguageResolver.mapToSupportedLanguage("zh-CN"));

    assertEquals("de_DE", PlayerLanguageResolver.mapToSupportedLanguage("de-DE"));

    assertEquals("fr_FR", PlayerLanguageResolver.mapToSupportedLanguage("fr"));

    assertEquals("ru_RU", PlayerLanguageResolver.mapToSupportedLanguage("ru-RU"));

    assertEquals("pt_BR", PlayerLanguageResolver.mapToSupportedLanguage("pt-BR"));

    assertEquals("es_ES", PlayerLanguageResolver.mapToSupportedLanguage("es"));

    assertEquals("tr_TR", PlayerLanguageResolver.mapToSupportedLanguage("tr"));

    assertEquals("pl_PL", PlayerLanguageResolver.mapToSupportedLanguage("pl"));

    assertEquals("ja_JP", PlayerLanguageResolver.mapToSupportedLanguage("ja"));

    assertEquals("ko_KR", PlayerLanguageResolver.mapToSupportedLanguage("ko-KR"));
  }

  @Test
  void traditionalChineseRegionsMapToZhTw() {

    assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage("zh-TW"));

    assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage("zh_TW"));
    assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage("zh-Hant"));
    assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage("zh-Hant-TW"));

    assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage("zh-HK"));

    assertEquals("zh_CN", PlayerLanguageResolver.mapToSupportedLanguage("zh-SG"));
  }

  @Test
  void unsupportedAndBlankTagsReturnNull() {

    assertNull(PlayerLanguageResolver.mapToSupportedLanguage(""));

    assertNull(PlayerLanguageResolver.mapToSupportedLanguage("   "));

    assertNull(PlayerLanguageResolver.mapToSupportedLanguage(null));

    // A language the plugin does not ship a file for.
    assertNull(PlayerLanguageResolver.mapToSupportedLanguage("it"));

    assertNull(PlayerLanguageResolver.mapToSupportedLanguage("th-TH"));

    assertNull(PlayerLanguageResolver.mapToSupportedLanguage("xx"));
  }

  @Test
  void resolveIfStaleReprobesAfterIntervalAndRefreshesStaleLanguage() throws Exception {

    // A short interval keeps the test fast while still exercising the throttle boundary.
    PlayerLanguageResolver resolver = new PlayerLanguageResolver(1_000_000L); // 1 ms

    UUID id = UUID.randomUUID();
    AtomicReference<String> locale = new AtomicReference<>("en-US");
    Player player = fakePlayer(id, locale);

    // First render has no probe yet: detect and cache.
    assertEquals("en_US", resolver.resolveIfStale(player, true));

    // Client switched to German. Within the throttle window the cached value is returned; no
    // re-probe happens, so a busy GUI cannot trigger a stream of reflective lookups.
    locale.set("de-DE");
    assertEquals("en_US", resolver.resolveIfStale(player, true));

    // Once the window elapses the next render re-probes and overwrites the stale language.
    Thread.sleep(5L);
    assertEquals("de_DE", resolver.resolveIfStale(player, true));
    assertEquals("de_DE", resolver.cached(id).orElse(null));
  }

  @Test
  void resolveIfStaleThrottlesMissingLanguageWithoutStoringIt() {

    PlayerLanguageResolver resolver = new PlayerLanguageResolver(60_000_000_000L); // 60 s

    UUID id = UUID.randomUUID();
    AtomicReference<String> locale = new AtomicReference<>("it-IT"); // unsupported
    Player player = fakePlayer(id, locale);

    // Unsupported language resolves to null and is not cached; the probe timestamp prevents the
    // very next render from probing again.
    assertNull(resolver.resolveIfStale(player, true));
    assertEquals(1, resolver.probeCountForTest(id));

    assertNull(resolver.resolveIfStale(player, true));
    assertEquals(1, resolver.probeCountForTest(id));
  }

  @Test
  void clearDropsBothLanguageAndProbeState() {

    PlayerLanguageResolver resolver = new PlayerLanguageResolver(60_000_000_000L);

    UUID id = UUID.randomUUID();
    AtomicReference<String> locale = new AtomicReference<>("ja-JP");
    Player player = fakePlayer(id, locale);

    assertEquals("ja_JP", resolver.resolveIfStale(player, true));

    resolver.clear(id);

    assertTrue(resolver.cached(id).isEmpty());
    assertEquals(0, resolver.probeCountForTest(id));
  }

  /** Minimal dynamic proxy: only getLocale/getUniqueId/isOnline are needed by the resolver. */
  private static Player fakePlayer(UUID id, AtomicReference<String> locale) {

    return (Player)
        Proxy.newProxyInstance(
            Player.class.getClassLoader(),
            new Class<?>[] {Player.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getUniqueId":
                  return id;
                case "getLocale":
                  return locale.get();
                case "isOnline":
                  return true;
                default:
                  return null;
              }
            });
  }

  @Test
  void supportedSetCoversAllBundledLanguages() {

    assertTrue(
        PlayerLanguageResolver.SUPPORTED.containsAll(
            java.util.Set.of(
                "zh_CN", "zh_TW", "en_US", "pt_BR", "es_ES", "ru_RU", "de_DE", "fr_FR", "tr_TR",
                "pl_PL", "ja_JP", "ko_KR")));

    assertEquals(12, PlayerLanguageResolver.SUPPORTED.size());
  }
}
