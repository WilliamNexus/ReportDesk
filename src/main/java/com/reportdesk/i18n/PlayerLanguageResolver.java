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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

/**
 * Resolves a player's preferred UI language from their client, so the plugin can render the
 * player-facing parts of the workflow in that player's own language and fall back to the
 * server's default language when the client language is not supported.
 *
 * <p>Detection is layered and safe. The primary source is the stable Bukkit API
 * {@link Player#getLocale()}, which every supported server core implements; older or unusual
 * cores that return nothing are covered by a reflective probe of the player handle (the locale
 * field moved between Minecraft versions, so several candidates are tried). Bedrock clients
 * joining through Floodgate expose a locale too; that path is probed first. Every step is
 * wrapped so a failure simply means "unknown" — which degrades to the default language and never
 * throws.
 *
 * <p>The mapping from a raw client tag to one of the bundled languages is a pure function
 * ({@link #mapToSupportedLanguage(String)}) that is unit-testable without a Bukkit server.
 */
public final class PlayerLanguageResolver {

  /**
   * Minimum time between two client-language probes for the same player during ordinary
   * interaction (2 seconds). This is a performance throttle for the reflective probe, not a
   * business rule: a player who changes their client language is corrected on their next menu or
   * command, at most one throttle window later.
   */
  private static final long PROBE_INTERVAL_NANOS = 2_000_000_000L;

  /** The 12 bundled language files this plugin can render. */
  public static final Set<String> SUPPORTED =
      new LinkedHashSet<>(
          Set.of(
              "zh_CN", "zh_TW", "en_US", "pt_BR", "es_ES", "ru_RU", "de_DE", "fr_FR", "tr_TR",
              "pl_PL", "ja_JP", "ko_KR"));

  /** Maps a raw client language tag to a supported bundled language, or null when unsupported. */
  private static final Map<String, String> TAG_TO_LANGUAGE =
      Map.ofEntries(
          Map.entry("zh", "zh_CN"),
          Map.entry("en", "en_US"),
          Map.entry("pt", "pt_BR"),
          Map.entry("es", "es_ES"),
          Map.entry("ru", "ru_RU"),
          Map.entry("de", "de_DE"),
          Map.entry("fr", "fr_FR"),
          Map.entry("tr", "tr_TR"),
          Map.entry("pl", "pl_PL"),
          Map.entry("ja", "ja_JP"),
          Map.entry("ko", "ko_KR"));

  private final ConcurrentHashMap<UUID, String> cache = new ConcurrentHashMap<>();

  /** Timestamp of the last detection attempt per player, used to throttle re-probes. */
  private final ConcurrentHashMap<UUID, Long> lastProbeNanos = new ConcurrentHashMap<>();

  /** Probe throttle window; injectable in tests via the package-private constructor. */
  private final long probeIntervalNanos;

  public PlayerLanguageResolver() {
    this(PROBE_INTERVAL_NANOS);
  }

  /** Test hook: allows injecting a shorter probe interval. */
  PlayerLanguageResolver(long probeIntervalNanos) {
    this.probeIntervalNanos = probeIntervalNanos;
  }

  /**
   * Pure BCP47 / Java-locale tag to supported-language mapping.
   *
   * <p>A tag like {@code en-US}, {@code en_US}, {@code zh_TW} or plain {@code de} is normalised:
   * the first subtag is the language, the second (if present) the region. Simplified Chinese
   * resolves to {@code zh_CN} while the Traditional variants ({@code zh_TW}/{@code zh_HK}/
   * {@code zh_MO}) resolve to {@code zh_TW}. A tag whose language is not among the bundled set
   * returns {@code null} so the caller can fall back to the server default.
   *
   * @param tag a client language tag, or {@code null}
   * @return a bundled language code, or {@code null} when the tag is unsupported/blank
   */
  public static String mapToSupportedLanguage(String tag) {

    if (tag == null || tag.isBlank()) {

      return null;
    }

    // Java's Locale.toString() yields "en_US" / "zh_TW"; BCP47 yields "en-US".
    String normalised = tag.trim().replace('_', '-');

    String[] parts = normalised.split("-");

    String language = parts[0].toLowerCase(Locale.ROOT);

    if (language.equals("zh")) {

      // BCP47 script tags such as zh-Hant-TW put the script before the region, so scanning only
      // the second subtag would mis-route traditional Chinese to zh_CN. Check every subtag.
      for (int index = 1; index < parts.length; index++) {

        String subtag = parts[index].toUpperCase(Locale.ROOT);

        if (subtag.equals("TW")
            || subtag.equals("HK")
            || subtag.equals("MO")
            || subtag.equals("HANT")) {

          return "zh_TW";
        }
      }

      return "zh_CN";
    }

    return TAG_TO_LANGUAGE.get(language);
  }

  /** Best-effort detection of a player's client language tag; returns null when unknown. */
  public String detect(Player player) {

    return detect(player, true);
  }

  /**
   * Same as {@link #detect(Player)} but the Java-client reflective probe is only attempted when
   * {@code allowJavaDetect} is true. The Bedrock (Floodgate) probe is always safe to run.
   */
  public String detect(Player player, boolean allowJavaDetect) {

    if (player == null) {

      return null;
    }

    String bedrock = detectBedrockLocale(player);

    if (bedrock != null) {

      return bedrock;
    }

    if (!allowJavaDetect) {

      return null;
    }

    return detectJavaLocale(player);
  }

  /**
   * Detects and caches the player's supported language. An unsupported or undetectable client
   * language stores nothing, so lookups fall back to the server default.
   *
   * <p>A previously cached entry is dropped when the new detection result is unsupported (for
   * example the player switched their client to a language this plugin does not ship), so the
   * player never keeps seeing a language they no longer use.
   *
   * @return the resolved bundled language, or {@code null} when unknown/unsupported
   */
  public String resolve(Player player, boolean allowJavaDetect) {

    if (player == null) {

      return null;
    }

    String language = mapToSupportedLanguage(detect(player, allowJavaDetect));

    UUID playerId = player.getUniqueId();

    lastProbeNanos.put(playerId, System.nanoTime());

    if (language != null) {

      cache.put(playerId, language);

    } else {

      // Drop only the stale language. Keep lastProbeNanos so an unsupported client cannot turn
      // every render into a fresh reflective probe — the timestamp above is the throttle.
      cache.remove(playerId);
    }

    return language;
  }

  /**
   * Self-healing lookup used on every player-facing render. Within the throttle window it returns
   * the cached language (which may be {@code null}); once the window has elapsed it re-probes the
   * client and overwrites the cache.
   *
   * <p>The re-probe on window expiry is what fixes both real-world failure modes: a locale packet
   * that arrives after join, and a client language switched later on a core that does not fire a
   * locale-change event. In either case the next command or GUI open after the window refreshes the
   * language, instead of pinning the player to a stale value for the whole session. Throttling to
   * one probe per {@link #probeIntervalNanos} keeps a busy GUI (dozens of renders per open) from
   * turning into a stream of reflective probes.
   *
   * @return the resolved bundled language, or {@code null} when unknown/unsupported
   */
  public String resolveIfStale(Player player, boolean allowJavaDetect) {

    if (player == null) {

      return null;
    }

    UUID playerId = player.getUniqueId();

    Long last = lastProbeNanos.get(playerId);

    long now = System.nanoTime();

    if (last != null && now - last < probeIntervalNanos) {

      return cache.get(playerId);
    }

    return resolve(player, allowJavaDetect);
  }

  /** Stores a resolved language for a player so later lookups are pure in-memory. */
  public void cache(UUID playerId, String language) {

    if (playerId != null && language != null && !language.isBlank()) {

      cache.put(playerId, language);
    }
  }

  public void clear(UUID playerId) {

    if (playerId == null) {
      return;
    }

    cache.remove(playerId);

    lastProbeNanos.remove(playerId);
  }

  public Optional<String> cached(UUID playerId) {

    String value = cache.get(playerId);

    return value == null ? Optional.empty() : Optional.of(value);
  }

  public int size() {

    return cache.size();
  }

  /** Test-only probe of the throttle timestamp; package-private so tests can assert throttling. */
  int probeCountForTest(UUID playerId) {

    return lastProbeNanos.containsKey(playerId) ? 1 : 0;
  }

  /**
   * Floodgate (Bedrock) clients carry their locale on the proxied player object. Probed through
   * the Floodgate API ({@code getInstance().getPlayer(uuid).getLocale()}) so a server without
   * Floodgate simply skips this path.
   */
  private String detectBedrockLocale(Player player) {

    try {

      Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");

      Method getInstance = apiClass.getMethod("getInstance");

      Object api = getInstance.invoke(null);

      if (api == null) {

        return null;
      }

      Method getPlayer = apiClass.getMethod("getPlayer", UUID.class);

      Object floodgatePlayer = getPlayer.invoke(api, player.getUniqueId());

      if (floodgatePlayer == null) {

        return null;
      }

      Method getLocale = floodgatePlayer.getClass().getMethod("getLocale");

      Object locale = getLocale.invoke(floodgatePlayer);

      if (locale instanceof java.util.Locale javaLocale) {

        return javaLocale.toString();
      }

      return locale == null ? null : String.valueOf(locale);

    } catch (Exception exception) {

      return null;
    }
  }

  /**
   * Java client locale. The stable source is {@link Player#getLocale()}: it returns the tag the
   * client sent in its client-information packet (for example {@code en_us} or {@code zh_cn}),
   * and it is maintained by every supported core.
   *
   * <p>Some cores return an empty string until that packet has been processed, and a few forks
   * override the method to return {@code null}; both cases fall through to the reflective probe,
   * which reads the same value straight from the player handle. The probe is also what keeps
   * detection working on a core that changes the locale field name between Minecraft versions.
   */
  private String detectJavaLocale(Player player) {

    String viaApi = detectViaBukkitApi(player);

    if (viaApi != null) {

      return viaApi;
    }

    return detectViaHandle(player);
  }

  /**
   * Reads the locale through the Bukkit API. This is the primary path: unlike the reflective
   * probe it survives server updates, because the API contract is stable even when the internal
   * field is renamed or moved to another class.
   */
  private String detectViaBukkitApi(Player player) {

    try {

      String locale = player.getLocale();

      return locale == null || locale.isBlank() ? null : locale;

    } catch (RuntimeException | LinkageError exception) {

      // A core that does not implement the method (or throws) is not fatal: try the handle.
      return null;
    }
  }

  /**
   * Reflective fallback over the CraftPlayer handle. The locale lives on the client-information
   * record in modern versions ({@code player.clientInformation.language()}) and on the connection
   * in older ones ({@code connection.locale}); both shapes are probed.
   */
  private String detectViaHandle(Player player) {

    try {

      Method handleMethod = findMethod(player.getClass(), "getHandle");

      if (handleMethod == null) {

        return null;

      }

      Object handle = handleMethod.invoke(player);

      if (handle == null) {

        return null;
      }

      // Modern Mojang mappings (1.20.5+): ServerPlayer#clientInformation, a record whose
      // accessor is language(). Older builds keep the plain field name on the player itself.
      Object clientInformation = findField(handle, "clientInformation");

      String fromClientInformation = readLocaleValue(clientInformation);

      if (fromClientInformation != null) {

        return fromClientInformation;
      }

      String fromPlayer = readLocaleValue(findFirstField(handle, new String[] {"locale", "language"}));

      if (fromPlayer != null) {

        return fromPlayer;
      }

      Object connection = findField(handle, "connection");

      if (connection == null) {

        return null;
      }

      return readLocaleValue(findFirstField(connection, new String[] {"locale", "language"}));

    } catch (RuntimeException | ReflectiveOperationException exception) {

      return null;
    }
  }

  /**
   * Normalises one reflective locale candidate: a {@link java.util.Locale}, a {@code String}, or
   * an object exposing a no-arg {@code language()} accessor (the client-information record).
   */
  private static String readLocaleValue(Object candidate) {

    if (candidate == null) {

      return null;
    }

    if (candidate instanceof java.util.Locale javaLocale) {

      String tag = javaLocale.toString();

      return tag.isBlank() ? null : tag;
    }

    if (candidate instanceof String string) {

      return string.isBlank() ? null : string;
    }

    try {

      Method language = candidate.getClass().getMethod("language");

      Object value = language.invoke(candidate);

      if (value instanceof String string && !string.isBlank()) {

        return string;
      }

    } catch (ReflectiveOperationException | RuntimeException ignored) {

      // Not a client-information record; nothing to read here.
    }

    return null;
  }

  private static Method findMethod(Class<?> type, String name) {

    for (Class<?> current = type; current != null && current != Object.class;
        current = current.getSuperclass()) {

      try {

        Method method = current.getDeclaredMethod(name);

        method.setAccessible(true);

        return method;

      } catch (Exception ignored) {

        // getDeclaredMethod throws NoSuchMethodException (checked); treat any reflective
        // miss as "not found" and keep walking the superclass chain.
      }
    }

    return null;
  }

  private static Object findField(Object target, String name) {

    for (Class<?> current = target.getClass(); current != null && current != Object.class;
        current = current.getSuperclass()) {

      try {

        Field field = current.getDeclaredField(name);

        field.setAccessible(true);

        return field.get(target);

      } catch (Exception ignored) {

        // getDeclaredField (NoSuchFieldException) and get (IllegalAccessException) are checked;
        // treat any reflective miss as "not found" and keep walking the superclass chain.
      }
    }

    return null;
  }

  private static Object findFirstField(Object target, String[] candidateNames) {

    for (String name : candidateNames) {

      Object value = findField(target, name);

      if (value != null) {

        return value;
      }
    }

    return null;
  }
}
