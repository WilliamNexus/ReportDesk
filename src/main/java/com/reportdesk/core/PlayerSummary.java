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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Aggregated view of one player for the admin player directory. Pure data so the sorting and
 * counting rules can be unit tested without a server.
 *
 * <p>Names are matched case-insensitively because reports store the name that was typed at
 * submission time, which may differ in case from the current account name.
 */
public record PlayerSummary(
    String name,
    int reportsAsTarget,
    int reportsAsReporter,
    int openAsTarget,
    int resolvedAsTarget,
    long lastActivityAt,
    boolean online) {

  /** Directory ordering: open targets first, then total targets, then name. */
  public static final Comparator<PlayerSummary> ORDER =
      Comparator.comparingInt(PlayerSummary::openAsTarget)
          .reversed()
          .thenComparing(Comparator.comparingInt(PlayerSummary::reportsAsTarget).reversed())
          .thenComparing(PlayerSummary::name, String.CASE_INSENSITIVE_ORDER);

  /** Report-only aggregation bound to one repository revision; online flags are merged later. */
  record Aggregate(Map<String, PlayerSummary> byKey, List<PlayerSummary> sorted) {}

  private static final class Mutable {

    private String name;

    private int asTarget;

    private int asReporter;

    private int open;

    private int resolved;

    private long lastActivity;
  }

  /**
   * Builds one summary per known name from report history plus the currently
   *
   * <p>online players, so staff can look up a player who has no reports yet.
   */
  public static List<PlayerSummary> build(
      Collection<Report> reports, Collection<String> onlineNames) {

    return mergeOnline(aggregate(reports).sorted(), onlineNames);
  }

  public static List<PlayerSummary> build(
      Collection<Report> reports, Collection<String> onlineNames, String query) {

    return filterQuery(build(reports, onlineNames), query);
  }

  public PlayerSummary withOnline(boolean newOnline) {

    return new PlayerSummary(
        name,
        reportsAsTarget,
        reportsAsReporter,
        openAsTarget,
        resolvedAsTarget,
        lastActivityAt,
        newOnline);
  }

  /**
   * Single report pass producing an immutable, offline directory keyed by normalised name. The
   * result depends only on the report collection, so a revision-keyed cache can reuse it while the
   * live online set is merged cheaply per render.
   */
  static Aggregate aggregate(Collection<Report> reports) {

    Map<String, Mutable> index = new LinkedHashMap<>();

    if (reports != null) {

      for (Report report : reports) {

        if (report == null) {

          continue;
        }

        accumulate(index, report.targetName(), report, true);

        accumulate(index, report.reporterName(), report, false);
      }
    }

    Map<String, PlayerSummary> byKey = new LinkedHashMap<>();

    for (Map.Entry<String, Mutable> entry : index.entrySet()) {

      Mutable value = entry.getValue();

      if (value.name == null || value.name.isBlank()) {

        continue;
      }

      byKey.put(
          entry.getKey(),
          new PlayerSummary(
              value.name,
              value.asTarget,
              value.asReporter,
              value.open,
              value.resolved,
              value.lastActivity,
              false));
    }

    List<PlayerSummary> sorted = new ArrayList<>(byKey.values());

    sorted.sort(ORDER);

    return new Aggregate(Map.copyOf(byKey), List.copyOf(sorted));
  }

  /** Merges the current online set into a report-only directory with the same ordering as build. */
  static List<PlayerSummary> mergeOnline(
      List<PlayerSummary> offline, Collection<String> onlineNames) {

    Set<String> online = normaliseOnline(onlineNames);

    if (online.isEmpty()) {

      return offline;
    }

    Map<String, PlayerSummary> merged = new LinkedHashMap<>();

    for (PlayerSummary summary : offline) {

      merged.put(key(summary.name()), summary);
    }

    for (String name : online) {

      String key = key(name);

      PlayerSummary existing = merged.get(key);

      if (existing != null) {

        if (!existing.online()) {

          merged.put(key, existing.withOnline(true));
        }

      } else {

        merged.put(key, new PlayerSummary(name.trim(), 0, 0, 0, 0, 0L, true));
      }
    }

    List<PlayerSummary> result = new ArrayList<>(merged.values());

    result.sort(ORDER);

    return List.copyOf(result);
  }

  static List<PlayerSummary> filterQuery(List<PlayerSummary> summaries, String query) {

    String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);

    if (needle.isEmpty()) {

      return summaries;
    }

    List<PlayerSummary> matches = new ArrayList<>();

    for (PlayerSummary summary : summaries) {

      if (summary.name().toLowerCase(Locale.ROOT).contains(needle)) {

        matches.add(summary);
      }
    }

    return List.copyOf(matches);
  }

  public int totalReports() {

    return reportsAsTarget + reportsAsReporter;
  }

  private static void accumulate(
      Map<String, Mutable> index, String rawName, Report report, boolean asTarget) {

    if (rawName == null || rawName.isBlank()) {

      return;
    }

    Mutable entry = index.computeIfAbsent(key(rawName), ignored -> new Mutable());

    if (entry.name == null) {

      entry.name = rawName.trim();
    }

    entry.lastActivity = Math.max(entry.lastActivity, report.createdAt());

    if (asTarget) {

      entry.asTarget++;

      if (report.isOpen()) {

        entry.open++;
      }

      if (report.status() == ReportStatus.RESOLVED) {

        entry.resolved++;
      }

    } else {

      entry.asReporter++;
    }
  }

  private static Set<String> normaliseOnline(Collection<String> onlineNames) {

    if (onlineNames == null || onlineNames.isEmpty()) {

      return Set.of();
    }

    Set<String> names = new java.util.LinkedHashSet<>();

    for (String name : onlineNames) {

      if (name != null && !name.isBlank()) {

        names.add(name.trim());
      }
    }

    return names;
  }

  static String key(String name) {

    return name.trim().toLowerCase(Locale.ROOT);
  }
}
