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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MessagesTest {

  @Test
  void nestedMapsAreFlattenedAndReadable() {

    Messages messages =
        Messages.fromMap(
            Map.of(
                "general",
                    Map.of(
                        "none",
                        "<gray>none</gray>",
                        "invalid-input",
                        "<red>Invalid: %reason%</red>"),
                "lines", List.of("<red>one</red>", "<green>two</green>")),
            "en_US");

    assertEquals("en_US", messages.language());

    assertTrue(messages.has("general.none"));

    assertEquals("<gray>none</gray>", messages.raw("general.none"));

    assertEquals("missing.key", messages.raw("missing.key"));

    assertEquals(2, messages.rawList("lines").size());

    assertEquals(List.of("<gray>none</gray>"), messages.rawList("general.none"));

    assertTrue(messages.rawList("missing").isEmpty());
  }

  @Test
  void placeholdersAreInsertedUnparsed() {

    Messages messages =
        Messages.fromMap(
            Map.of(
                "greet", "<red>Hello %name%!</red>",
                "reason", "<red>Invalid: %reason%</red>"),
            "en_US");

    String greet = messages.plain("greet", Map.of("name", "<bold>Bob</bold>"));

    assertEquals("Hello <bold>Bob</bold>!", greet);

    String reason =
        messages.plain("reason", Map.of("reason", "<click:run_command:/op>click</click>"));

    assertEquals("Invalid: <click:run_command:/op>click</click>", reason);
  }

  @Test
  void prefixedOutputCombinesPrefixAndBody() {

    Messages messages =
        Messages.fromMap(
            Map.of(
                "prefix", "<gray>[RD]</gray> ",
                "body", "<white>ok</white>"),
            "en_US");

    assertEquals("[RD] ok", Messages.stripColors(messages.prefixed("body", Map.of())));
  }

  @Test
  void componentListsRenderEachLine() {

    Messages messages =
        Messages.fromMap(
            Map.of("lore", List.of("<red>first</red>", "<green>second</green>")), "en_US");

    assertEquals(2, messages.components("lore").size());

    assertEquals("first", Messages.stripColors(messages.components("lore").get(0)));

    assertEquals(1, messages.components("missing").size());

    assertEquals("missing", Messages.stripColors(messages.components("missing").get(0)));
  }

  @Test
  void dateFormatterFallsBackWhenPatternIsInvalid() {

    Messages invalid =
        Messages.fromMap(Map.of("time-format", Map.of("date", "not-a-pattern-%%%")), "en_US");

    assertEquals(
        "2026-01-02 03:04",
        invalid
            .dateFormatter()
            .format(Instant.parse("2026-01-02T03:04:05Z").atZone(ZoneOffset.UTC)));

    Messages custom =
        Messages.fromMap(Map.of("time-format", Map.of("date", "yyyy/MM/dd")), "en_US");

    assertEquals(
        "2026/01/02",
        custom
            .dateFormatter()
            .format(Instant.parse("2026-01-02T03:04:05Z").atZone(ZoneOffset.UTC)));
  }

  @Test
  void emptyMessagesReturnKeys() {

    Messages messages = Messages.empty();

    assertEquals("some.key", messages.raw("some.key"));

    assertEquals("some.key", messages.plain("some.key"));

    assertFalse(messages.has("some.key"));
  }

  @Test
  void oldLanguageFilesAreFilledFromBundledDefaults(
      @org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {

    java.nio.file.Path disk = temp.resolve("zh_CN.yml");

    java.nio.file.Files.writeString(
        disk,
        """
prefix: '<gray>[custom]</gray> '
config:
  applied: '<green>custom applied</green>'
""",
        java.nio.charset.StandardCharsets.UTF_8);

    Messages messages = Messages.load(disk, null, ignored -> {});

    assertTrue(messages.plain("prefix").contains("[custom]"));

    assertEquals("custom applied", messages.plain("config.applied"));

    assertTrue(messages.has("config.rejected"));

    assertFalse("config.rejected".equals(messages.plain("config.rejected")));
  }

  @Test
  void gradientPrefixSurvivesTheLegacyBoundaryWithoutHexRuns() {

    // This is exactly the bundled prefix shape: a MiniMessage gradient that, when serialized
    // to a legacy §-string, would otherwise expand into a per-character §x-hex run that clients
    // display as garbage ("QOc6ffFOOObdfe..."). The downgrade must collapse it to a solid colour.
    Messages messages =
        Messages.fromMap(
            Map.of(
                "prefix",
                "<gradient:#00c6ff:#0072ff><bold>ReportDesk</bold></gradient> <dark_gray>»</dark_gray> ",
                "body", "<white>hello</white>"),
            "en_US");

    String prefixed = messages.prefixed("body", Map.of());

    // A gradient used to expand into a per-character §-hex run
    // ("§#00c6ff§#00b8f6§#0072ff..." or legacy "§x00c6ff..."). After the
    // downgrade, at most one hex colour code (the gradient's end stop) may remain.
    // The modern Adventure legacy format uses "§#" not "§x".
    int hexRuns = 0;
    for (int from = 0; ; ) {
      int p1 = prefixed.indexOf("§#", from);
      int p2 = prefixed.indexOf("§x", from);
      int next = p1 >= 0 ? p1 : p2;
      if (p2 >= 0 && p2 < next) next = p2;
      if (next < 0) break;
      hexRuns++;
      from = next + 2;
    }
    assertEquals(
        1,
        hexRuns,
        "expected exactly one solid colour, got " + hexRuns + " hex runs: " + prefixed);
    assertTrue(
        prefixed.contains("0072ff"), "expected the gradient end colour, got: " + prefixed);
    // The message body text is intact.
    assertTrue(Messages.stripColors(prefixed).contains("ReportDesk"));
    assertTrue(Messages.stripColors(prefixed).contains("hello"));
  }

  @Test
  void stripColorsRemovesBothModernAndLegacyHexMarkers() {

    // The shaded Adventure 4.x legacy serializer emits the modern "§#RRGGBB" hex marker, while
    // older cores (and the legacy "§x RRGGBB" form) also appear in the wild; both must be
    // stripped so plain-text consumers (webhook payloads, evidence snapshots, punishment
    // commands, category labels) never see a stray hex code.
    assertEquals(
        "ReportDesk » hello",
        Messages.stripColors("§#0072ff§lReportDesk§r §8» §fhello"));

    assertEquals(
        "legacy hex also stripped",
        Messages.stripColors("§x0072fflegacy hex also stripped"));

    // Plain 16-colour codes are still stripped too.
    assertEquals("plain", Messages.stripColors("§9plain"));
  }

  @Test
  void gradientDowngradeIsIdempotentAndPreservesNonGradientText() {

    assertEquals(
        "<color:#0072ff><bold>ReportDesk</bold></color>",
        Messages.downgradeGradients(
            "<gradient:#00c6ff:#0072ff><bold>ReportDesk</bold></gradient>"));

    assertEquals(
        "<gray>plain</gray>",
        Messages.downgradeGradients("<gray>plain</gray>"));

    assertEquals(null, Messages.downgradeGradients(null));
  }

  @Test
  void bundledLanguageFilesContainEveryMessageKey() throws Exception {

    List<String> keys = messageKeys();

    assertFalse(keys.isEmpty());

    for (String language : List.of(
        "zh_CN",
        "en_US",
        "pt_BR",
        "es_ES",
        "ru_RU",
        "de_DE",
        "fr_FR",
        "tr_TR",
        "pl_PL",
        "ja_JP",
        "ko_KR",
        "zh_TW")) {

      Messages messages = loadBundled(language);

      List<String> missing = new ArrayList<>();

      for (String key : keys) {

        if (!messages.has(key)) {

          missing.add(key);
        }
      }

      assertTrue(missing.isEmpty(), () -> language + " is missing keys: " + missing);
    }
  }

  @Test
  void categoryNameIsLocalised() {

    Messages en =
        Messages.fromMap(
            Map.of(
                "categories",
                Map.of(
                    "cheating",
                    Map.of("name", "<gold>Cheating / Hacking", "description", "line-1"))),
            "en_US");

    Messages zh =
        Messages.fromMap(
            Map.of(
                "categories",
                Map.of("cheating", Map.of("name", "作弊 / 外挂"))),
            "zh_CN");

    assertEquals("Cheating / Hacking", en.categoryName("cheating"));

    assertEquals("Cheating / Hacking", en.categoryName("CHEATING"));

    assertEquals("作弊 / 外挂", zh.categoryName("cheating"));

    assertEquals(List.of("line-1"), en.categoryDescription("cheating"));

    assertEquals(List.of(), en.categoryDescription("grief"));

    assertEquals(List.of(), zh.categoryDescription("cheating"));

    // Unknown language falls back to the config display value (null from the lang side).

    Messages empty = Messages.fromMap(Map.of(), "en_US");

    assertNull(empty.categoryName("cheating"));

    assertEquals(List.of(), empty.categoryDescription("cheating"));
  }

  @Test
  void legacyLightBlueTagIsNormalizedToAValidColour() {

    // MiniMessage has no <light_blue> tag (the aqua tag is §b). Unknown tags are emitted
    // verbatim, which is why a Java client once showed "<light_blue>ReportDesk</light_blue>"
    // in chat. The renderer must rewrite the alias before deserialization.
    assertEquals("<aqua>Hi</aqua>", Messages.normalizeColorAliases("<light_blue>Hi</light_blue>"));
    assertEquals(
        "<aqua><bold>RD</bold></aqua>",
        Messages.normalizeColorAliases("<light_blue><bold>RD</bold></light_blue>"));
    // Idempotent, and leaves ordinary text / unknown non-colour tags untouched.
    assertEquals("<aqua>Hi</aqua>", Messages.normalizeColorAliases("<aqua>Hi</aqua>"));
    assertEquals("<gray>Hi</gray>", Messages.normalizeColorAliases("<gray>Hi</gray>"));
    assertEquals(null, Messages.normalizeColorAliases(null));
  }

  @Test
  void staleLangFileWithLightBluePrefixRendersColourInsteadOfLeakingTags() {

    // Simulates an on-disk lang file left over from the old release: the jar no longer
    // overwrites it, so the render layer itself must keep the prefix from leaking tags.
    Messages messages =
        Messages.fromMap(
            Map.of(
                "prefix",
                "<light_blue><bold>ReportDesk</bold></light_blue> <dark_gray>»</dark_gray> ",
                "body", "<white>hello</white>"),
            "en_US");

    String prefixed = messages.prefixed("body", Map.of());

    assertFalse(prefixed.contains("light_blue"), "must not leak the raw tag: " + prefixed);
    assertTrue(prefixed.contains("§b"), "prefix must render as aqua/§b: " + prefixed);
    assertEquals("ReportDesk » hello", Messages.stripColors(prefixed));
  }

  @Test
  void everyBundledLanguageHasALeakFreePrefix() {

    for (String language :
        List.of(
            "zh_CN", "zh_TW", "en_US", "de_DE", "es_ES", "fr_FR", "ja_JP", "ko_KR", "pl_PL",
            "pt_BR", "ru_RU", "tr_TR")) {

      Messages messages = loadBundled(language);
      String prefix = messages.component(MessageKeys.PREFIX);

      assertFalse(
          prefix.contains("<"),
          language + " prefix leaked a MiniMessage tag: " + prefix);
      assertTrue(prefix.contains("§b"), language + " prefix lost its aqua colour: " + prefix);
      assertTrue(prefix.contains("ReportDesk"), language + " prefix lost its text: " + prefix);
    }
  }

  private static Messages loadBundled(String language) {

    try (InputStream input = MessagesTest.class.getResourceAsStream("/lang/" + language + ".yml")) {

      assertTrue(input != null, "missing bundled language file " + language);

      return Messages.fromStream(input, language);

    } catch (java.io.IOException exception) {

      throw new AssertionError(exception);
    }
  }

  private static List<String> messageKeys() throws IllegalAccessException {

    List<String> keys = new ArrayList<>();

    for (Field field : MessageKeys.class.getDeclaredFields()) {

      if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {

        keys.add((String) field.get(null));
      }
    }

    return keys;
  }
}
