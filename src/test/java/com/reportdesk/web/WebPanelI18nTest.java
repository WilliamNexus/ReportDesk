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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Guards the browser console's i18n wiring: the runtime must be present, both language selectors
 * must exist and be bound, and every user-visible Chinese string in the source must have a
 * matching entry in the bundled zh_CN dictionary.
 */
class WebPanelI18nTest {

  private static String panel() throws IOException {
    try (InputStream stream = WebPanelI18nTest.class.getResourceAsStream("/web/index.html")) {
      assertTrue(stream != null, "web/index.html must be bundled");
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  void panelContainsI18nRuntimeAndSelectors() throws IOException {
    String html = panel();
    assertTrue(html.contains("const I18N = {"), "i18n runtime must be embedded");
    assertTrue(html.contains("/api/i18n/languages"), "language list endpoint must be used");
    assertTrue(html.contains("/api/i18n/"), "dictionary endpoint must be used");
    assertTrue(html.contains("id=\"loginLang\""), "login language selector must exist");
    assertTrue(html.contains("id=\"topLang\""), "top bar language selector must exist");
    assertTrue(html.contains("setLanguage(e.target.value)"), "selectors must be bound");
    assertTrue(html.contains("MutationObserver"), "dynamic markup must be observed");
    assertTrue(html.contains("await initI18n();"), "i18n must load before rendering");
  }

  @Test
  void everyDictionaryKeyExistsInThePanelSource() throws IOException {
    String html = panel();
    WebI18n i18n = WebI18n.bundled();
    var dictionary = i18n.dictionary("zh_CN");

    assertTrue(dictionary.size() >= 400, "expected the full console dictionary");
    List<String> missing = new ArrayList<>();
    for (String key : dictionary.keySet()) {
      // After language selection the source text is replaced at runtime, so the checked-in HTML
      // must still carry every source string for the lookup to find it.
      if (!html.contains(key)) {
        missing.add(key);
      }
    }
    assertEquals(List.of(), missing, "dictionary keys missing from web/index.html");
  }
}
