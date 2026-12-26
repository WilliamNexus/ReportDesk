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
package com.reportdesk.core;

import java.util.Collection;
import java.util.List;

/**
 * Revision-keyed cache of the admin player directory. The report-derived aggregation is computed
 * once per repository revision; the live online set is merged per read in O(online players) rather
 * than rescanning every report. Single-player lookups hit the normalised-name map directly.
 *
 * <p>Pure Java with no Bukkit dependency so the cache and online merge are unit-testable.
 */
public final class PlayerDirectoryCache {

  private record CacheEntry(long revision, PlayerSummary.Aggregate aggregate) {}

  private volatile CacheEntry current;

  /** Directory page rows, equivalent to {@link PlayerSummary#build(reports, onlineNames, query)}. */
  public List<PlayerSummary> list(
      long revision,
      Collection<Report> reports,
      Collection<String> onlineNames,
      String query) {

    PlayerSummary.Aggregate snapshot = snapshot(revision, reports);

    return PlayerSummary.filterQuery(
        PlayerSummary.mergeOnline(snapshot.sorted(), onlineNames), query);
  }

  /**
   * Single-player lookup equivalent to finding the name in {@link
   * PlayerSummary#build(reports, onlineNames)}. Returns {@code null} for unknown offline names.
   */
  public PlayerSummary find(
      long revision,
      Collection<Report> reports,
      Collection<String> onlineNames,
      String name) {

    if (name == null || name.isBlank()) {

      return null;
    }

    PlayerSummary.Aggregate snapshot = snapshot(revision, reports);

    String key = PlayerSummary.key(name);

    PlayerSummary base = snapshot.byKey().get(key);

    String onlineName = onlineName(onlineNames, key);

    if (base != null) {

      return onlineName != null ? base.withOnline(true) : base;
    }

    // Unknown but online: display the name from the online list, exactly as PlayerSummary.build.
    return onlineName != null ? new PlayerSummary(onlineName, 0, 0, 0, 0, 0L, true) : null;
  }

  private PlayerSummary.Aggregate snapshot(long revision, Collection<Report> reports) {

    CacheEntry cached = current;

    if (cached != null && cached.revision() == revision) {

      return cached.aggregate();
    }

    synchronized (this) {

      cached = current;

      if (cached != null && cached.revision() == revision) {

        return cached.aggregate();
      }

      PlayerSummary.Aggregate computed = PlayerSummary.aggregate(reports);

      current = new CacheEntry(revision, computed);

      return computed;
    }
  }

  /** First online name matching the normalised key, or {@code null} when offline. */
  private static String onlineName(Collection<String> onlineNames, String key) {

    if (onlineNames == null || onlineNames.isEmpty()) {

      return null;
    }

    for (String name : onlineNames) {

      if (name != null && !name.isBlank() && PlayerSummary.key(name).equals(key)) {

        return name.trim();
      }
    }

    return null;
  }
}
