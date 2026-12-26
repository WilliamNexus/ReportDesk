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

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Revision-keyed, immutable aggregation snapshot shared by the web console collections and
 * dashboard. One pass over the in-memory repository yields the status statistics, player directory
 * rows and per-target summaries; repeated reads at the same revision reuse the cached snapshot
 * instead of rescanning on every HTTP request.
 *
 * <p>Pure Java with no Bukkit dependency, so both the aggregation output and the cache behaviour
 * are unit-testable. The live {@code online} flag is deliberately excluded from cached player rows:
 * the caller merges it from the current Bukkit player list on the server thread, keeping that
 * thread's work proportional to online players rather than total reports.
 */
public final class WebAggregates {

  /** Aggregated report counts for a normalised (lower-cased) target name. */
  public record TargetSummary(int total, int open, long lastCreatedAt) {}

  /**
   * Immutable aggregation result bound to one repository revision. {@code nextDueAt} is the earliest
   * future SLA deadline seen during the pass, so overdue counts also refresh automatically when
   * time crosses a deadline even if the repository itself did not change.
   */
  public record Snapshot(
      long revision,
      Map<String, Object> stats,
      List<Map<String, Object>> players,
      Map<String, TargetSummary> targets,
      long nextDueAt) {}

  private volatile Snapshot current;

  /**
   * Returns the cached snapshot while {@code revision} is unchanged and no SLA deadline captured in
   * it has passed, otherwise recomputes and publishes a new immutable snapshot. Callers must pass a
   * consistent revision and report collection; a concurrent mutation between the two only causes
   * one extra recomputation.
   */
  public Snapshot get(long revision, Collection<Report> reports) {
    return get(revision, reports, System.currentTimeMillis());
  }

  /** Revision- and deadline-aware lookup evaluated at an explicit timestamp. */
  public Snapshot get(long revision, Collection<Report> reports, long now) {

    Snapshot cached = current;

    if (isFresh(cached, revision, now)) {

      return cached;
    }

    synchronized (this) {

      cached = current;

      if (isFresh(cached, revision, now)) {

        return cached;
      }

      Snapshot computed = compute(revision, reports, now);

      current = computed;

      return computed;
    }
  }

  private static boolean isFresh(Snapshot cached, long revision, long now) {
    return cached != null
        && cached.revision() == revision
        && (cached.nextDueAt() <= 0L || now < cached.nextDueAt());
  }

  /** Single-pass aggregation over an unsorted report collection. */
  public static Snapshot compute(long revision, Collection<Report> reports) {
    return compute(revision, reports, System.currentTimeMillis());
  }

  /** Single-pass aggregation evaluated at an explicit timestamp. */
  public static Snapshot compute(long revision, Collection<Report> reports, long now) {

    int open = 0;
    int claimed = 0;
    int resolved = 0;
    int rejected = 0;
    int duplicate = 0;
    int autoClosed = 0;
    int overdue = 0;
    long sum = 0L;
    int handled = 0;
    long nextDueAt = 0L;

    Map<String, Integer> byCat = new LinkedHashMap<>();
    Map<String, Integer> byTarget = new LinkedHashMap<>();
    Map<String, Integer> byStaff = new LinkedHashMap<>();
    Map<String, Map<String, Object>> playerRows = new LinkedHashMap<>();
    // total, open, lastCreatedAt
    Map<String, long[]> targetCounters = new HashMap<>();

    if (reports != null) {

      for (Report report : reports) {

        if (report == null) {

          continue;
        }

        switch (report.status()) {
          case OPEN -> open++;
          case CLAIMED -> claimed++;
          case RESOLVED -> resolved++;
          case REJECTED -> rejected++;
          case DUPLICATE -> duplicate++;
          case AUTO_CLOSED -> autoClosed++;
        }

        if (!report.isTerminal() && report.slaDueAt() > 0L) {

          long dueAt = report.slaDueAt();

          if (now > dueAt) {

            overdue++;
          } else if (nextDueAt <= 0L || dueAt < nextDueAt) {

            nextDueAt = dueAt;
          }
        }

        if (report.closedAt() > 0) {

          sum += report.closedAt() - report.createdAt();
          handled++;
        }

        byCat.merge(report.category(), 1, Integer::sum);
        byTarget.merge(report.targetName(), 1, Integer::sum);

        if (!report.claimedByName().isBlank()) {

          byStaff.merge(report.claimedByName(), 1, Integer::sum);
        }

        Map<String, Object> target =
            playerRows.computeIfAbsent(report.targetName(), WebAggregates::playerRow);

        target.put("asTarget", (Integer) target.get("asTarget") + 1);
        target.put("last", Math.max((Long) target.get("last"), report.createdAt()));

        if (report.isOpen()) {

          target.put("open", (Integer) target.get("open") + 1);
        }

        if (report.status() == ReportStatus.RESOLVED) {

          target.put("resolved", (Integer) target.get("resolved") + 1);
        }

        Map<String, Object> reporter =
            playerRows.computeIfAbsent(report.reporterName(), WebAggregates::playerRow);

        reporter.put("asReporter", (Integer) reporter.get("asReporter") + 1);
        reporter.put("last", Math.max((Long) reporter.get("last"), report.createdAt()));

        long[] counters =
            targetCounters.computeIfAbsent(
                report.targetName().toLowerCase(Locale.ROOT), ignored -> new long[3]);

        counters[0]++;
        if (report.isOpen()) {

          counters[1]++;
        }
        counters[2] = Math.max(counters[2], report.createdAt());
      }
    }

    int total = open + claimed + resolved + rejected + duplicate + autoClosed;

    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("total", total);
    stats.put("open", open);
    stats.put("claimed", claimed);
    stats.put("resolved", resolved);
    stats.put("rejected", rejected);
    stats.put("duplicate", duplicate);
    stats.put("autoClosed", autoClosed);
    stats.put("closed", resolved + rejected + duplicate + autoClosed);
    stats.put("overdue", overdue);
    stats.put("avg", handled == 0 ? 0L : sum / handled);
    stats.put("byCat", Collections.unmodifiableMap(byCat));
    stats.put("byTarget", Collections.unmodifiableMap(byTarget));
    stats.put("byStaff", Collections.unmodifiableMap(byStaff));

    List<Map<String, Object>> players = new ArrayList<>(playerRows.size());

    for (Map<String, Object> row : playerRows.values()) {

      int asTarget = (Integer) row.get("asTarget");
      int rowOpen = (Integer) row.get("open");
      int asReporter = (Integer) row.get("asReporter");

      row.put(
          "trust",
          Math.max(0, Math.min(100, 100 - asTarget * 8 - rowOpen * 6 + asReporter * 2)));

      players.add(Collections.unmodifiableMap(new LinkedHashMap<>(row)));
    }

    players.sort(Comparator.comparingInt(row -> -((Integer) row.get("asTarget"))));

    Map<String, TargetSummary> targets = new HashMap<>(targetCounters.size());

    for (Map.Entry<String, long[]> entry : targetCounters.entrySet()) {

      long[] counters = entry.getValue();

      targets.put(
          entry.getKey(),
          new TargetSummary((int) counters[0], (int) counters[1], counters[2]));
    }

    return new Snapshot(
        revision,
        Collections.unmodifiableMap(stats),
        List.copyOf(players),
        Collections.unmodifiableMap(targets),
        nextDueAt);
  }

  private static Map<String, Object> playerRow(String name) {

    Map<String, Object> row = new LinkedHashMap<>();
    row.put("name", name);
    row.put("asTarget", 0);
    row.put("asReporter", 0);
    row.put("open", 0);
    row.put("resolved", 0);
    row.put("last", 0L);
    row.put("online", false);
    row.put("trust", 100);
    return row;
  }
}
