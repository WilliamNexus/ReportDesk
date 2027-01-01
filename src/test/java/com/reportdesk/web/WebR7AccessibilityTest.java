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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Contract guards for R7 (localisation completeness and console accessibility). */
class WebR7AccessibilityTest {

  private static final Path PANEL = Path.of("src", "main", "resources", "web", "index.html");

  private static final String DOCS = "docs/10-internationalization.md";

  @Test
  void contrastTokensMeetAaInBothThemes() throws IOException {
    String html = Files.readString(PANEL, StandardCharsets.UTF_8);
    int dark = html.indexOf(":root{");
    int light = html.indexOf(":root[data-theme=\"light\"]{");
    assertTrue(dark > 0 && light > dark, "both dark and light theme variable blocks must exist");

    String darkBlock = html.substring(dark, html.indexOf('}', dark));
    String lightBlock = html.substring(light, html.indexOf('}', light));
    assertTrue(darkBlock.contains("--text-2:#b6c5d8") && darkBlock.contains("--text-3:#8b9db5"));
    assertTrue(lightBlock.contains("--text-2:#3b4f68") && lightBlock.contains("--text-3:#52657d"));
    assertTrue(
        contrastRatio("#8b9db5", "#0d141e") >= 4.5,
        "dark muted text must reach WCAG AA against the dark surface");
    assertTrue(
        contrastRatio("#52657d", "#ffffff") >= 4.5,
        "light muted text must reach WCAG AA against the light surface");
  }

  @Test
  void keyboardFocusAndDialogSemanticsArePresent() throws IOException {
    String html = Files.readString(PANEL, StandardCharsets.UTF_8);
    for (String marker :
        List.of(
            ":where(button,input,select,textarea,a,[tabindex]):focus-visible",
            ":where(.nav-item,.page-btn,.icon-btn,.cfg-filter,.dp-tab,.btn,.select,.tool-input,.i18n-select,.search-wrap input):focus-visible",
            "outline:2px solid var(--accent)",
            "@media (prefers-reduced-motion:reduce)",
            "aria-current=\"page\"",
            "role=\"navigation\" aria-label=\"控制台主导航\"",
            "aria-live=\"polite\"",
            "function rememberFocus()",
            "function restoreFocus()",
            "function focusFirstIn(sel)",
            "function trapDialogFocus(event, root)",
            "if (e.key === 'Tab')",
            "if (e.key === 'Escape')",
            "if (e.key === '/')")) {
      assertTrue(html.contains(marker), () -> "missing accessibility feature: " + marker);
    }
  }

  @Test
  void noPrivateWebLanguageKeysAreIntroduced() throws IOException {
    WebI18n i18n = WebI18n.bundled();
    String html = Files.readString(PANEL, StandardCharsets.UTF_8);
    for (String key : i18n.dictionary("zh_CN").keySet()) {
      assertFalse(
          key.startsWith("web.") || key.matches("[a-z0-9_.-]+"),
          () -> "web dictionary keys must be literal source strings, not private keys: " + key);
      assertTrue(html.contains(key), () -> "dictionary key missing from console source: " + key);
    }
    // Every newly added console string in R6/R7 has a dictionary entry in all 12 languages.
    for (String label :
        List.of(
            "运行健康度", "任务状态", "活动会话", "当前会话", "吊销",
            "24h 提交", "逾期", "审计行数", "暂无导出或维护任务记录")) {
      for (WebI18n.Language language : i18n.languages()) {
        String value = i18n.dictionary(language.code()).get(label);
        assertTrue(value != null && !value.isBlank(),
            () -> language.code() + " is missing translation for " + label);
      }
    }
  }

  @Test
  void contributionAndFallbackWorkflowIsDocumented() throws IOException {
    String doc = Files.readString(Path.of(DOCS), StandardCharsets.UTF_8);
    for (String marker :
        List.of(
            "繁简与回退规则",
            "语言包贡献与校验流程",
            "不新增私有语言键",
            "runTaskAsynchronously",
            "MessagesTest",
            "WebPanelI18nTest",
            "WebR7AccessibilityTest",
            "WCAG AA",
            "prefers-reduced-motion")) {
      assertTrue(doc.contains(marker), () -> "docs/10 must document " + marker);
    }
  }

  private static double contrastRatio(String foreground, String background) {
    double a = relativeLuminance(foreground);
    double b = relativeLuminance(background);
    return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
  }

  private static double relativeLuminance(String hex) {
    double[] rgb = new double[3];
    for (int i = 0; i < 3; i++) {
      double v = Integer.parseInt(hex.substring(1 + i * 2, 3 + i * 2), 16) / 255.0;
      rgb[i] = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
    return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
  }
}
