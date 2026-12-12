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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.yaml.snakeyaml.Yaml;

/**
 * Loads messages from lang/*.yml and renders them with the bundled MiniMessage engine.
 *
 * <p>All placeholders are inserted through {@link Placeholder#unparsed}, so a player cannot inject
 * clickable text or formatting through a report detail.
 *
 * <p><b>Multi-core contract:</b> Adventure (MiniMessage + Component) is shaded into the plugin
 * jar, and every rendered message is converted to a <em>legacy-format string</em> (section-sign
 * color codes) at this boundary. Bukkit-level consumers ({@code sendMessage}, item names, item
 * lore, inventory titles) therefore only ever see plain strings, which works identically on
 * Spigot, Paper and Folia. The lang files keep their MiniMessage syntax; tags that have no
 * legacy equivalent (gradients, clickable text) degrade to plain text on non-Paper cores.
 */
public final class Messages {

  private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

  private static final PlainTextComponentSerializer PLAIN_TEXT =
      PlainTextComponentSerializer.plainText();

  /**
   * Converts rendered components to legacy section-sign strings for Bukkit consumers that only
   * accept plain strings (Spigot chat/GUI APIs, and the same APIs on Paper/Folia).
   */
  private static final LegacyComponentSerializer LEGACY_TEXT =
      LegacyComponentSerializer.builder().hexColors().build();

  private static final DateTimeFormatter DEFAULT_DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  private final Map<String, Object> values;

  private final String language;

  /**
   * The parsed date format. {@code values} is immutable for the life of the instance, so the
   * pattern can be parsed exactly once per language file instead of on every timestamp render.
   */
  private final DateTimeFormatter dateFormatter;

  /**
   * The zone-fixed formatter used for absolute timestamps, pre-computed once in the constructor.
   * {@link TimeText#absolute} used to call {@code withZone(ZoneId.systemDefault())} on every
   * render, allocating a fresh formatter per call; the result is identical to a formatter built
   * with the system zone fixed in advance.
   */
  private final DateTimeFormatter absoluteFormatter;

  /**
   * Renders static (placeholder-free) message templates through MiniMessage and caches the parsed
   * {@link Component} by its template text. The GUI re-renders the same fixed item names and lore
   * lines on every open / page turn, so re-deserializing these identical strings each time is
   * pure waste; the parse of a given template is a pure function of the text, so sharing the
   * result is behaviour-identical. Dynamic (placeholder-bearing) renders never use this cache.
   */
  private static final Map<String, Component> STATIC_COMPONENT_CACHE =
      new ConcurrentHashMap<>();

  /**
   * Second stage of the static-render cache: the already-serialized legacy string (and the
   * plain-text variant) keyed by the same template text. The GUI converts hundreds of identical
   * static components to legacy-format strings on every panel open; once the {@link Component}
   * is shared above, the final serialization is the only remaining per-call cost, so it is
   * cached too. Both maps share the lifetime of this class; when the language changes a fresh
   * {@link Messages} instance is created but the static caches are keyed by the raw template
   * text, which is identical across languages for the bundled defaults, so they stay valid and
   * only grow with the number of distinct static templates ever rendered. Dynamic renders never
   * touch these caches.
   */
  private static final Map<String, String> STATIC_LEGACY_CACHE = new ConcurrentHashMap<>();

  private static final Map<String, String> STATIC_PLAIN_CACHE = new ConcurrentHashMap<>();

  private Messages(Map<String, Object> values, String language) {

    this.values = values;

    this.language = language;

    String pattern = raw(MessageKeys.TIME_FORMAT_DATE);

    DateTimeFormatter formatter;

    try {

      formatter = DateTimeFormatter.ofPattern(pattern);

    } catch (IllegalArgumentException | DateTimeParseException exception) {

      formatter = DEFAULT_DATE;
    }

    this.dateFormatter = formatter;

    // Pre-compute the zone-fixed formatter once instead of paying
    // {@code withZone(ZoneId.systemDefault())} (a fresh formatter object) on
    // every timestamp render; the pattern is immutable for this instance.
    this.absoluteFormatter = formatter.withZone(ZoneId.systemDefault());
  }

  public static Messages empty() {

    return new Messages(Map.of(), "zh_CN");
  }

  public static Messages load(Path primary, Path fallback, Consumer<String> warning) {

    Map<String, Object> merged = new LinkedHashMap<>();

    // Bundled defaults come first so a lang file copied by an older plugin

    // version still renders every message after an upgrade. Server owners can

    // override any entry by editing their own file.

    merged.putAll(readBundled(primary, warning));

    merged.putAll(read(fallback, warning));

    merged.putAll(read(primary, warning));

    String language =
        primary == null ? "zh_CN" : primary.getFileName().toString().replace(".yml", "");

    return new Messages(Map.copyOf(merged), language);
  }

  public static Messages fromMap(Map<String, Object> map, String language) {

    Map<String, Object> flattened = new LinkedHashMap<>();

    flatten("", map, flattened);

    return new Messages(Map.copyOf(flattened), language == null ? "zh_CN" : language);
  }

  public static Messages fromStream(InputStream stream, String language) {

    Map<String, Object> flattened = new LinkedHashMap<>();

    try (InputStream input = stream) {

      Object loaded = new Yaml().load(input);

      if (loaded instanceof Map<?, ?> map) {

        Map<String, Object> stringMap = new LinkedHashMap<>();

        map.forEach((key, value) -> stringMap.put(String.valueOf(key), value));

        flatten("", stringMap, flattened);
      }

    } catch (IOException | RuntimeException exception) {

      // Caller gets an empty map; the plugin logs the failure separately.

    }

    return new Messages(Map.copyOf(flattened), language == null ? "zh_CN" : language);
  }

  public String language() {

    return language;
  }

  public boolean has(String key) {

    return values.containsKey(key);
  }

  public String raw(String key) {

    Object value = values.get(key);

    if (value instanceof String string) {

      return string;
    }

    if (value instanceof List<?> list && !list.isEmpty()) {

      return String.valueOf(list.get(0));
    }

    return key;
  }

  public List<String> rawList(String key) {

    Object value = values.get(key);

    if (value instanceof List<?> list) {

      List<String> result = new ArrayList<>();

      for (Object element : list) {

        if (element != null) {

          result.add(String.valueOf(element));
        }
      }

      return result;
    }

    if (value instanceof String string) {

      return List.of(string);
    }

    return List.of();
  }

  /** Renders a message as a legacy-format string (section-sign color codes). */
  public String component(String key) {

    return component(key, Map.of());
  }

  /** Renders a message with placeholders as a legacy-format string. */
  public String component(String key, Map<String, String> placeholders) {

    return render(raw(key), placeholders);
  }

  /** Renders the message prefix and the body, concatenated as one legacy-format string. */
  public String prefixed(String key, Map<String, String> placeholders) {

    String prefix = component(MessageKeys.PREFIX);

    String body = component(key, placeholders);

    return prefix + body;
  }

  /**
   * Renders a message and strips all styling. Useful when the result is inserted
   *
   * <p>as a placeholder inside another message or a webhook payload.
   */
  public String plain(String key) {

    return plain(key, Map.of());
  }

  public String plain(String key, Map<String, String> placeholders) {

    return plainTemplate(raw(key), placeholders);
  }

  /**
   * Strips legacy color codes ({@code &sect;x} and {@code &amp;x} sequences, including
   * {@code &sect;x} hex runs) from an already rendered string, so plain-text consumers
   * (evidence snapshots, audit detail, webhook payloads) see the words without color.
   */
  public static String stripColors(String text) {

    if (text == null || text.isEmpty()) {

      return text;
    }

    StringBuilder out = new StringBuilder(text.length());

    int index = 0;

    while (index < text.length()) {

      char c = text.charAt(index);

      if ((c == '§' || c == '&') && index + 1 < text.length()) {

        char next = Character.toLowerCase(text.charAt(index + 1));

        if (next == 'x' || next == '#') {

          // Hex colour run. The marker depends on the shaded Adventure version:
          // legacy outputs "§x RRGGBB" while newer ones emit "§# RRGGBB". In either
          // case the marker plus up to six hex digits must be dropped so plain-text
          // consumers (webhook, evidence snapshots, punishment commands, category
          // labels) never see a stray hex code.
          int end = index + 2;

          while (end < text.length()
              && end - (index + 2) < 6
              && "0123456789abcdefABCDEF".indexOf(text.charAt(end)) >= 0) {

            end++;
          }

          index = end;

          continue;
        }

        boolean code =
            (next >= '0' && next <= '9')
                || (next >= 'a' && next <= 'f')
                || next == 'k'
                || next == 'l'
                || next == 'm'
                || next == 'n'
                || next == 'o'
                || next == 'r';

        if (code) {

          index += 2;

          continue;
        }
      }

      out.append(c);

      index++;
    }

    return out.toString();
  }

  public List<String> components(String key) {

    return components(key, Map.of());
  }

  public List<String> components(String key, Map<String, String> placeholders) {

    List<String> lines = rawList(key);

    if (lines.isEmpty()) {

      return List.of(component(key, placeholders));
    }

    List<String> result = new ArrayList<>(lines.size());

    for (String line : lines) {

      result.add(render(line, placeholders));
    }

    return result;
  }

  /**
   * Renders a trusted MiniMessage template with user values inserted unparsed,
   *
   * <p>and converts the result to a legacy-format string.
   */
  public String render(String template, Map<String, String> placeholders) {

    if (template == null) {

      return "";
    }

    if (placeholders == null || placeholders.isEmpty()) {

      // Second stage of the static cache: the legacy-format serialization of the
      // shared component. Identical templates render to identical strings, so the
      // per-call LEGACY_TEXT.serialize is collapsed into one per template text.
      return STATIC_LEGACY_CACHE.computeIfAbsent(
          template, text -> legacy(renderComponent(text, Map.of())));
    }

    return legacy(renderComponent(template, placeholders));
  }

  /** Renders the template to a plain string with all styling stripped. */
  private String plainTemplate(String template, Map<String, String> placeholders) {

    if (template == null) {

      return "";
    }

    if (placeholders == null || placeholders.isEmpty()) {

      return STATIC_PLAIN_CACHE.computeIfAbsent(
          template, text -> PLAIN_TEXT.serialize(renderComponent(text, Map.of())));
    }

    return PLAIN_TEXT.serialize(renderComponent(template, placeholders));
  }

  /**
   * Core MiniMessage render. Messages use the familiar %name% token syntax, while
   *
   * <p>MiniMessage resolvers are tag based. Rewriting the trusted template tokens to tags keeps
   * the user-supplied values unparsed and injection safe.
   */
  private Component renderComponent(String template, Map<String, String> placeholders) {

    if (template == null) {

      return Component.empty();
    }

    // Legacy-format strings (the only thing Bukkit-level consumers on any core receive) cannot
    // represent smooth gradients: the legacy serializer would expand a gradient into a per-char
    // §x-hex run that clients display as garbage. Downgrade gradient tags to a solid colour of
    // the first gradient stop before rendering, and key the static caches on the downgraded text
    // so the rewrite happens exactly once per distinct template.
    final String usable = normalizeColorAliases(downgradeGradients(template));

    try {

      if (placeholders == null || placeholders.isEmpty()) {

        // Static (placeholder-free) render: cache the parsed component by its template text.
        // The GUI re-renders the same fixed item names and lore lines on every open / page
        // turn, so this collapses hundreds of identical MiniMessage parses per panel into one.
        return STATIC_COMPONENT_CACHE.computeIfAbsent(
            usable,
            text -> {
              try {

                return MINI_MESSAGE.deserialize(text);

              } catch (RuntimeException exception) {

                // Mirror the outer fallback: a bad template degrades to plain text, and the
                // fallback is cached too so a malformed line is only parsed once.
                return Component.text(text);
              }
            });
      }

      String prepared = usable;

      for (String key : placeholders.keySet()) {

        if (key == null || key.isBlank()) {

          continue;
        }

        prepared = prepared.replace("%" + key + "%", "<" + key + ">");
      }

      TagResolver[] resolvers =
          placeholders.entrySet().stream()
              .map(
                  entry ->
                      Placeholder.unparsed(
                          entry.getKey(), entry.getValue() == null ? "" : entry.getValue()))
              .toArray(TagResolver[]::new);

      return MINI_MESSAGE.deserialize(prepared, resolvers);

    } catch (RuntimeException exception) {

      // Mirror the inner fallback: a bad template degrades to plain text. Use the
      // gradient-downgraded form so the fallback itself never reintroduces a gradient
      // that the legacy serializer would mangle.
      return Component.text(usable);
    }
  }

  /**
   * Matches a MiniMessage gradient opening tag and captures its <em>end</em> colour:
   * {@code <gradient:#0072ff>} (one stop) captures that stop, and
   * {@code <gradient:#00c6ff:#0072ff>} (two stops) captures the second one.
   */
  private static final java.util.regex.Pattern GRADIENT_OPEN =
      java.util.regex.Pattern.compile("<gradient:(?:#(?:[0-9a-fA-F]{6}):)?#([0-9a-fA-F]{6})>");

  /**
   * Rewrites gradient tags to a solid colour so the result survives the legacy string boundary.
   *
   * <p>A gradient component serialized to a legacy {@code §x}-string expands to a per-character
   * hex run that clients display as garbage (e.g. the "QOc6ffFOOObdfe..." prefix the user saw).
   * Replacing the open tag with a solid {@code <color:#RRGGBB>} of the gradient's end colour
   * degrades gracefully: on cores that understand legacy hex it still shows the end colour of
   * the gradient; on Spigot it degrades to the nearest legacy 16-colour entry instead of a
   * multi-hex run. Templates without gradient tags are returned unchanged, and the rewrite is
   * idempotent, so it is safe to run before the static component caches.
   */
  static String downgradeGradients(String template) {

    if (template == null || template.indexOf("<gradient") < 0) {

      return template;
    }

    String opened = GRADIENT_OPEN.matcher(template).replaceAll("<color:#$1>");

    return opened.replace("</gradient>", "</color>");
  }

  /**
   * Rewrites MiniMessage colour tags that look valid but are not part of Adventure's supported
   * tag vocabulary. {@code light_blue} is the notable one: an earlier release of the bundled lang
   * files used {@code <light_blue>} for the message prefix, but MiniMessage does not define that
   * tag (the correct name is {@code aqua}, i.e. {@code §b}). Unknown tags are emitted verbatim by
   * MiniMessage, so on a Java client the prefix rendered as the literal text
   * {@code <light_blue>ReportDesk</light_blue>}. With this rewrite in place a server that still
   * has an old on-disk lang file (which the jar deliberately does not overwrite) also renders the
   * intended colour instead of leaking tags. The rewrite is idempotent and only touches exact
   * tag tokens, so ordinary message text and user placeholders are unaffected.
   */
  static String normalizeColorAliases(String template) {

    if (template == null || template.indexOf("light_blue") < 0) {
      return template;
    }

    return template.replace("<light_blue>", "<aqua>").replace("</light_blue>", "</aqua>");
  }

  /** Converts a rendered component to the legacy string the Bukkit boundary consumes. */
  private static String legacy(Component component) {

    return component == null ? "" : LEGACY_TEXT.serialize(component);
  }

  public DateTimeFormatter dateFormatter() {

    return dateFormatter;
  }

  /**
   * The zone-fixed formatter for absolute timestamps, pre-computed once. Prefer this over
   * {@link #dateFormatter()} {@code .withZone(...)} so the common "format this epoch-millis"
   * path does not allocate a new formatter on every call.
   */
  public DateTimeFormatter absoluteFormatter() {

    return absoluteFormatter;
  }

  /**
   * Localized display name for a report category. The language files may define
   *
   * <p>{@code categories.<id>.name}; when they do, it wins over the config value so the GUI and
   * command output follow the selected language. Returns null when the current language has no
   * entry, so callers can fall back to the config display name.
   */
  public String categoryName(String categoryId) {

    if (categoryId == null || categoryId.isBlank()) {

      return null;
    }

    String id = categoryId.trim().toLowerCase(Locale.ROOT);

    if (!values.containsKey("categories." + id + ".name")) {

      return null;
    }

    String rendered = plain("categories." + id + ".name", Map.of());

    return rendered == null || rendered.isBlank() ? null : rendered;
  }

  /**
   * Localized description lines for a report category. The language files may define
   *
   * <p>{@code categories.<id>.description} as a list; when present it wins over the config value.
   * Returns an empty list when the current language has no entry so callers can fall back to the
   * config description.
   */
  public List<String> categoryDescription(String categoryId) {

    if (categoryId == null || categoryId.isBlank()) {

      return List.of();
    }

    String id = categoryId.trim().toLowerCase(Locale.ROOT);

    List<String> lines = rawList("categories." + id + ".description");

    if (lines.isEmpty()) {

      return List.of();
    }

    return lines.stream().map(this::renderPlain).filter(s -> !s.isBlank()).toList();
  }

  /**
   * Renders a MiniMessage template and strips styling, so plain-text consumers
   *
   * <p>(webhooks, punishment commands) see the localized words without tags.
   */
  private String renderPlain(String template) {

    return plainTemplate(template, Map.of());
  }

  private static Map<String, Object> read(Path path, Consumer<String> warning) {

    if (path == null || !Files.isRegularFile(path)) {

      return Map.of();
    }

    try (InputStream input = Files.newInputStream(path)) {

      return read(input);

    } catch (IOException | RuntimeException exception) {

      if (warning != null) {

        warning.accept("Failed to read messages from " + path + ": " + exception.getMessage());
      }

      return Map.of();
    }
  }

  /**
   * Reads the bundled copy of the selected language so newly added keys are
   *
   * <p>available even when the server still has an older lang file on disk.
   */
  private static Map<String, Object> readBundled(Path path, Consumer<String> warning) {

    if (path == null) {

      return Map.of();
    }

    String name = path.getFileName().toString();

    try (InputStream input = Messages.class.getResourceAsStream("/lang/" + name)) {

      if (input == null) {

        return Map.of();
      }

      return read(input);

    } catch (IOException | RuntimeException exception) {

      if (warning != null) {

        warning.accept("Failed to read bundled messages " + name + ": " + exception.getMessage());
      }

      return Map.of();
    }
  }

  private static Map<String, Object> read(InputStream input) {

    Object loaded = new Yaml().load(input);

    if (!(loaded instanceof Map<?, ?> map)) {

      return Map.of();
    }

    Map<String, Object> flattened = new LinkedHashMap<>();

    Map<String, Object> stringMap = new LinkedHashMap<>();

    map.forEach((key, value) -> stringMap.put(String.valueOf(key), value));

    flatten("", stringMap, flattened);

    return flattened;
  }

  private static void flatten(String prefix, Map<?, ?> map, Map<String, Object> output) {

    for (Map.Entry<?, ?> entry : map.entrySet()) {

      String key =
          prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();

      Object value = entry.getValue();

      if (value instanceof Map<?, ?> nested) {

        flatten(key, nested, output);

      } else if (value != null) {

        output.put(key, value);
      }
    }
  }
}
