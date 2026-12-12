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

package com.reportdesk.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.i18n.PlayerLanguageResolver;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebI18nTest {

  private static WebI18n fromSources(Map<String, String> sources) {
    return new WebI18n(
        code -> {
          String value = sources.get(code);
          return value == null
              ? null
              : new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
        });
  }

  @Test
  void languageListMatchesPluginSupportedSet() {
    WebI18n i18n = WebI18n.bundled();
    assertEquals(PlayerLanguageResolver.SUPPORTED, i18n.supportedCodes());
    assertEquals(12, i18n.languages().size());
  }

  @Test
  void everyBundledLanguageHasTheSameWebKeys() {
    WebI18n i18n = WebI18n.bundled();
    Map<String, String> baseline = i18n.dictionary("zh_CN");
    assertTrue(baseline.size() > 300, "expected the full console dictionary, got " + baseline.size());
    for (WebI18n.Language language : i18n.languages()) {
      assertEquals(
          baseline.keySet(),
          i18n.dictionary(language.code()).keySet(),
          "web keys differ for " + language.code());
    }
  }

  @Test
  void sourceLanguageValuesAreTheKeysAndTranslationsAreNonEmpty() {
    WebI18n i18n = WebI18n.bundled();
    for (String key : i18n.dictionary("zh_CN").keySet()) {
      assertEquals(key, i18n.dictionary("zh_CN").get(key));
      assertEquals(false, i18n.dictionary("en_US").get(key).isBlank());
    }
  }

  @Test
  void unknownLanguageFallsBackToSourceAndNeverReadsArbitraryPaths() {
    WebI18n i18n = WebI18n.bundled();
    assertEquals(i18n.dictionary("zh_CN"), i18n.dictionary("../config"));
    assertEquals(i18n.dictionary("zh_CN"), i18n.dictionary("xx_YY"));
    assertEquals("zh_CN", i18n.normalize(null));
    assertEquals("en_US", i18n.normalize("en-GB"));
    assertEquals("zh_TW", i18n.normalize("zh-Hant-TW"));
  }

  @Test
  void readsWebSectionFromLanguageFile() {
    WebI18n i18n =
        fromSources(
            Map.of(
                "zh_CN", "web:\n  \"举报\": \"举报\"\n  \"待受理\": \"待受理\"\n",
                "en_US", "web:\n  \"举报\": \"Report\"\n  \"待受理\": \"Open\"\n"));
    assertEquals(2, i18n.size("en_US"));
    assertEquals("Report", i18n.dictionary("en_US").get("举报"));
  }
}
