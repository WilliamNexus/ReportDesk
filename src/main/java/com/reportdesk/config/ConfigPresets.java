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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * One-click configuration presets (recommended sets of values the admin applies together).
 *
 * <p>A preset is an ordered list of {@link Update path -> raw value} pairs, every one of which
 * points at a key already registered in {@link ConfigKeys}. Applying a preset runs the exact same
 * validation pipeline as a single-key edit (type parse, {@link ConfigLoader} baseline/introduced
 * warning check, {@link ConfigKey#matches} effective-value check, atomic write with backup and
 * rollback) — only the values arrive as a batch. Keeping the preset data here, free of any
 * Bukkit dependency, makes it trivially unit-testable.
 *
 * <p>The preset values are all inside the ranges {@link ConfigLoader} already clamps, so applying
 * a preset can never push the live config outside its validated bounds.
 */
public final class ConfigPresets {

  public static final String DEFAULTS_ID = "defaults";

  public static final String RELAXED_ID = "relaxed";

  public static final String STRICT_ID = "strict";

  public static final String MINIMAL_ID = "minimal";

  public static final String BIG_SERVER_ID = "big-server";

  /** One path plus the raw string value a single edit would write for it. */
  public record Update(String path, String value) {

    public Update {

      path = path == null ? "" : path.trim();

      value = value == null ? "" : value;
    }
  }

  /** A named batch of updates. */
  public record Preset(String id, List<Update> updates) {

    public Preset {

      id = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);

      updates = updates == null ? List.of() : List.copyOf(updates);
    }

    public int size() {

      return updates.size();
    }

    /**
     * How many of this preset's keys need a server restart to take effect (for example the
     * {@code storage.*} settings). The GUI shows a restart warning when this is non-zero.
     */
    public int restartKeyCount() {

      int count = 0;

      for (Update update : updates) {

        ConfigKey key = ConfigKeys.find(update.path()).orElse(null);

        if (key != null && key.restartRequired()) {

          count++;
        }
      }

      return count;
    }
  }

  private ConfigPresets() {}

  /**
   * Every static preset, in display order. The dynamic {@link #defaultsPreset} is added separately
   * by {@link #all} because it is derived from the running defaults rather than hard-coded.
   */
  private static final List<Preset> STATIC =
      List.of(relaxed(), strict(), minimal(), bigServer());

  /** All presets an admin can apply, with the dynamic defaults preset first. */
  public static List<Preset> all(PluginConfig defaults) {

    List<Preset> result = new ArrayList<>(STATIC.size() + 1);

    result.add(defaultsPreset(defaults));

    result.addAll(STATIC);

    return List.copyOf(result);
  }

  /**
   * Finds a preset by id among the presets that are fully static (not the dynamic defaults
   * preset, which depends on the running defaults config and is built by the caller).
   */
  public static Optional<Preset> find(String id) {

    if (id == null) {

      return Optional.empty();
    }

    String normalized = id.trim().toLowerCase(Locale.ROOT);

    for (Preset preset : STATIC) {

      if (preset.id().equals(normalized)) {

        return Optional.of(preset);
      }
    }

    return Optional.empty();
  }

  /** True when the id names any known preset (static or the dynamic defaults). */
  public static boolean isKnown(String id) {

    if (id == null) {

      return false;
    }

    return DEFAULTS_ID.equals(id.trim().toLowerCase(Locale.ROOT)) || find(id).isPresent();
  }

  /**
   * The "restore bundled defaults" preset, derived from the live defaults config so it always
   * covers every non-restart scalar key. Restart-required storage keys are intentionally excluded:
   * rewriting the data directory / compaction cadence requires a restart and can affect the
   * running storage, so a one-click restore stays limited to hot-reloadable business thresholds.
   */
  public static Preset defaultsPreset(PluginConfig defaults) {

    List<Update> updates = new ArrayList<>();

    for (ConfigKey key : ConfigKeys.all()) {

      if (key.restartRequired()) {

        continue;
      }

      Object value = key.current(defaults);

      if (value == null) {

        continue;
      }

      updates.add(new Update(key.path(), rawFor(key, value)));
    }

    return new Preset(DEFAULTS_ID, updates);
  }

  private static Preset relaxed() {

    return new Preset(
        RELAXED_ID,
        List.of(
            update("limits.cooldown-seconds", "600"),
            update("limits.daily-limit", "30"),
            update("limits.same-target-interval-seconds", "3600"),
            update("limits.duplicate-window-seconds", "1800"),
            update("limits.max-open-per-target", "5"),
            update("limits.block-self-report", "false"),
            update("limits.min-account-age-minutes", "0"),
            update("security.detail-min-length", "0"),
            update("security.detail-required", "false"),
            update("reports.auto-close-enabled", "false"),
            update("reports.auto-close-days", "30"),
            update("reports.retention-days", "180"),
            update("reports.bulk-max", "100")));
  }

  private static Preset strict() {

    return new Preset(
        STRICT_ID,
        List.of(
            update("limits.cooldown-seconds", "30"),
            update("limits.daily-limit", "3"),
            update("limits.same-target-interval-seconds", "60"),
            update("limits.duplicate-window-seconds", "120"),
            update("limits.max-open-per-target", "3"),
            update("limits.min-account-age-minutes", "1440"),
            update("limits.block-self-report", "true"),
            update("limits.require-target-online", "true"),
            update("security.detail-min-length", "10"),
            update("security.detail-required", "true"),
            update("reports.auto-close-enabled", "true"),
            update("reports.auto-close-days", "7"),
            update("reports.retention-days", "30"),
            update("reports.priority.enabled", "true"),
            update("reports.priority.sla-hours.urgent", "1"),
            update("reports.priority.sla-hours.high", "3"),
            update("notifications.broadcast.enabled", "false")));
  }

  private static Preset minimal() {

    return new Preset(
        MINIMAL_ID,
        List.of(
            update("evidence.enabled", "false"),
            update("evidence.auto-detect.enabled", "false"),
            update("evidence.block-break.enabled", "false"),
            update("evidence.movement.enabled", "false"),
            update("smart-priority.enabled", "false"),
            update("punishments.enabled", "false"),
            update("post-process.enabled", "false"),
            update("bedrock-forms.enabled", "false"),
            update("notifications.webhook.enabled", "false"),
            update("notifications.sla.weekly-enabled", "false"),
            update("language-detection.per-player-enabled", "false"),
            update("gui.sounds.enabled", "false")));
  }

  private static Preset bigServer() {

    return new Preset(
        BIG_SERVER_ID,
        List.of(
            update("reports.gui-page-size", "28"),
            update("reports.text-page-size", "50"),
            update("reports.retention-days", "180"),
            update("audit.retention-days", "365"),
            update("audit.player-retention-days", "60"),
            update("audit.page-size", "50"),
            update("notifications.reporter.max-queued", "100"),
            update("notifications.watchlist.max-targets", "100"),
            update("limits.daily-limit", "30"),
            update("limits.max-open-per-target", "10"),
            update("storage.compact-after-entries", "500")));
  }

  private static Update update(String path, String value) {

    return new Update(path, value);
  }

  /** Formats a live default value into the raw string its key parser accepts. */
  static String rawFor(ConfigKey key, Object value) {

    if (value == null) {

      return "";
    }

    if (value instanceof Boolean bool) {

      return bool ? "true" : "false";
    }

    if (value instanceof Number number) {

      return number.toString();
    }

    return String.valueOf(value);
  }
}
