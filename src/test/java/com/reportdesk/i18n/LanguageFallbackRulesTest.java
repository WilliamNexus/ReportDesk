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

import com.reportdesk.web.WebI18n;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Locks the Traditional/Simplified Chinese fallback rules and main-thread IO boundary (R7). */
class LanguageFallbackRulesTest {

  private static final java.util.Set<String> TRADITIONAL =
      java.util.Set.of(
          "zh_TW", "zh-TW", "zh_HK", "zh-HK", "zh_MO", "zh-MO", "zh-Hant", "zh-Hant-TW",
          "zh-TW-Hant", "zh_Hant_HK");

  private static final java.util.Set<String> SIMPLIFIED =
      java.util.Set.of("zh", "zh_CN", "zh-CN", "zh_Hans", "zh-Hans-CN", "zh_SG");

  @Test
  void traditionalVariantsAllResolveToZhTw() {
    WebI18n web = WebI18n.bundled();
    for (String tag : TRADITIONAL) {
      assertEquals("zh_TW", PlayerLanguageResolver.mapToSupportedLanguage(tag),
          () -> tag + " must resolve to Traditional Chinese");
      assertEquals("zh_TW", web.normalize(tag),
          () -> "web console must agree with the player resolver for " + tag);
    }
  }

  @Test
  void simplifiedVariantsAllResolveToZhCn() {
    WebI18n web = WebI18n.bundled();
    for (String tag : SIMPLIFIED) {
      assertEquals("zh_CN", PlayerLanguageResolver.mapToSupportedLanguage(tag),
          () -> tag + " must resolve to Simplified Chinese");
      assertEquals("zh_CN", web.normalize(tag),
          () -> "web console must agree with the player resolver for " + tag);
    }
  }

  @Test
  void unsupportedAndMalformedTagsFallBackSafely() {
    for (String tag : new String[] {null, "", "  ", "xx_YY", "zz-ZZ", "../config", "en-US-x-fake"}) {
      if ("en-US-x-fake".equals(tag)) {
        assertEquals("en_US", PlayerLanguageResolver.mapToSupportedLanguage(tag));
        continue;
      }
      assertNull(PlayerLanguageResolver.mapToSupportedLanguage(tag));
    }
    WebI18n web = WebI18n.bundled();
    assertEquals("zh_CN", web.normalize(null));
    assertEquals("zh_CN", web.normalize("../config"));
    assertEquals("zh_CN", web.normalize("xx_YY"));
    assertEquals("en_US", web.normalize("en-GB"));
    assertEquals(web.dictionary("zh_CN"), web.dictionary("../config"));
  }

  @Test
  void languageDetectionNeverReadsFilesOnTheMainThread() throws IOException {
    String resolver =
        Files.readString(
            Path.of("src", "main", "java", "com", "reportdesk", "i18n", "PlayerLanguageResolver.java"),
            StandardCharsets.UTF_8);
    assertTrue(
        !resolver.contains("java.nio.file")
            && !resolver.contains("Files.")
            && !resolver.contains("getResourceAsStream"),
        "PlayerLanguageResolver must be pure in-memory + client-locale detection");

    String plugin =
        Files.readString(
            Path.of("src", "main", "java", "com", "reportdesk", "ReportDeskPlugin.java"),
            StandardCharsets.UTF_8);
    int warm = plugin.indexOf("private void warmLanguageCache()");
    assertTrue(warm > 0, "warmLanguageCache must exist");
    String warmBody = plugin.substring(warm, plugin.indexOf("private CompletableFuture<Void> loadData()"));
    assertTrue(
        warmBody.contains("runTaskAsynchronously"),
        "language files must be pre-loaded on an async task");

    int messagesFor = plugin.indexOf("public Messages messagesFor(CommandSender sender)");
    assertTrue(messagesFor > 0, "messagesFor must exist");
    String messagesBody = plugin.substring(messagesFor, messagesFor + 900);
    assertTrue(
        messagesBody.contains("languageCache.get(language)"),
        "messagesFor must read only the pre-warmed in-memory cache");
    assertTrue(
        !messagesBody.contains("Messages.load") && !messagesBody.contains("Files."),
        "player language lookup must never touch disk on the server thread");
  }
}
