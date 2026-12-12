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

import com.reportdesk.i18n.PlayerLanguageResolver;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;

/**
 * In-memory dictionary for the browser console.
 *
 * <p>The source keys are the Simplified Chinese strings bundled in {@code lang/zh_CN.yml} under
 * {@code web.}; the values are the translations from the other eleven bundled language files.
 * Using the visible source text as the key keeps the single-file front end free of a build step:
 * it looks up the trimmed text of a DOM node directly in this dictionary.
 *
 * <p>All files are read once at construction (plugin start-up), never on a request thread, and the
 * resulting maps are immutable and safe to share across HTTP workers. Unknown language codes are
 * rejected rather than falling through to the file system, which also blocks path traversal.
 */
public final class WebI18n {

  /** A selectable console language: stable code plus its native display name. */
  public record Language(String code, String label) {}

  /** The 12 console languages, in display order; the codes mirror the plugin's bundled set. */
  public static final List<Language> LANGUAGES =
      List.of(
          new Language("zh_CN", "简体中文"),
          new Language("en_US", "English"),
          new Language("zh_TW", "繁體中文"),
          new Language("pt_BR", "Português (Brasil)"),
          new Language("es_ES", "Español"),
          new Language("ru_RU", "Русский"),
          new Language("de_DE", "Deutsch"),
          new Language("fr_FR", "Français"),
          new Language("tr_TR", "Türkçe"),
          new Language("pl_PL", "Polski"),
          new Language("ja_JP", "日本語"),
          new Language("ko_KR", "한국어"));

  private static final Set<String> CODES;

  static {
    java.util.Set<String> codes = new java.util.LinkedHashSet<>();
    for (Language language : LANGUAGES) {
      codes.add(language.code());
    }
    CODES = java.util.Collections.unmodifiableSet(codes);
  }

  private static final String PREFIX = "web.";

  /** Supplies a language file as a stream; returning null means "no override available". */
  @FunctionalInterface
  public interface Source {
    InputStream open(String code) throws IOException;
  }

  private final Map<String, Map<String, String>> dictionaries;

  /** Loads every bundled language file through {@code source}, exactly once. */
  public WebI18n(Source source) {
    Map<String, Map<String, String>> loaded = new LinkedHashMap<>();
    for (Language language : LANGUAGES) {
      Map<String, String> dictionary = new LinkedHashMap<>();
      try (InputStream stream = source.open(language.code())) {
        if (stream != null) {
          Object parsed = new Yaml().load(stream);
          if (parsed instanceof Map<?, ?> root) {
            Map<String, Object> flat = new LinkedHashMap<>();
            flatten("", root, flat);
            for (Map.Entry<String, Object> entry : flat.entrySet()) {
              if (entry.getKey().startsWith(PREFIX) && entry.getValue() != null) {
                dictionary.put(
                    entry.getKey().substring(PREFIX.length()), String.valueOf(entry.getValue()));
              }
            }
          }
        }
      } catch (IOException | RuntimeException exception) {
        // A broken or missing translation degrades to the source text in the browser; it never
        // prevents the console from loading.
        dictionary.clear();
      }
      loaded.put(language.code(), Map.copyOf(dictionary));
    }
    this.dictionaries = Map.copyOf(loaded);
  }

  /** Loads the dictionaries bundled inside the plugin jar. */
  public static WebI18n bundled() {
    return new WebI18n(code -> WebI18n.class.getResourceAsStream("/lang/" + code + ".yml"));
  }

  /** Returns the immutable dictionary for a supported code, or an empty map for any other input. */
  public Map<String, String> dictionary(String code) {
    if (code == null) {
      return Map.of();
    }
    return dictionaries.getOrDefault(normalize(code), Map.of());
  }

  /** Normalises a raw tag (browser locale or URL segment) to a supported code. */
  public String normalize(String tag) {
    if (tag == null || tag.isBlank()) {
      return "zh_CN";
    }
    String trimmed = tag.trim();
    if (CODES.contains(trimmed)) {
      return trimmed;
    }
    String mapped = PlayerLanguageResolver.mapToSupportedLanguage(trimmed);
    if (mapped != null && CODES.contains(mapped)) {
      return mapped;
    }
    // A bare code such as "en-GB" maps through the resolver; anything else is not a supported
    // code and must not be used as a dictionary key.
    return "zh_CN";
  }

  /** Immutable language list for the selector. */
  public List<Language> languages() {
    return LANGUAGES;
  }

  /** Number of translated strings in a language; exposed for tests and diagnostics. */
  public int size(String code) {
    return dictionary(code).size();
  }

  /** All supported codes, used by tests to assert parity with the plugin language set. */
  public Set<String> supportedCodes() {
    return CODES;
  }

  private static void flatten(String prefix, Map<?, ?> map, Map<String, Object> output) {
    for (Map.Entry<?, ?> entry : map.entrySet()) {
      String key = prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();
      Object value = entry.getValue();
      if (value instanceof Map<?, ?> nested) {
        flatten(key, nested, output);
      } else if (value != null) {
        output.put(key, value);
      }
    }
  }

  /** Serialisable payload for {@code /api/i18n/languages}. */
  public Map<String, Object> languagePayload(String defaultCode) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (Language language : LANGUAGES) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("code", language.code());
      item.put("label", language.label());
      items.add(item);
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("languages", items);
    payload.put("default", normalize(defaultCode));
    return payload;
  }

  /** Serialisable payload for {@code /api/i18n/{code}}. */
  public Map<String, Object> dictionaryPayload(String code) {
    String resolved = normalize(code);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("language", resolved);
    payload.put("strings", dictionary(resolved));
    return payload;
  }

  /** Lower-case helper used when comparing browser locale tags. */
  static String lower(String value) {
    return value == null ? "" : value.toLowerCase(Locale.ROOT);
  }
}
