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

/**
 * Revision-keyed, immutable cache for the statistics, overdue count and daily trend shown by the
 * admin GUI and {@code /reports stats}. Unlike a wall-clock TTL, a cached result stays valid
 * exactly as long as the repository revision is unchanged and neither an SLA deadline nor a UTC
 * day boundary has been crossed; main-thread renders therefore pay for one scan only when the data
 * or the calendar actually changed.
 *
 * <p>Pure Java with no Bukkit dependency so cache validity and invalidation are unit-testable.
 */
public final class ReportAggregateCache {

  /** Cached statistics plus the time-relative overdue count bound to one revision. */
  public record StatsSnapshot(long revision, ReportStats stats, int overdue, long nextDueAt) {}

  private record TrendSnapshot(long revision, int days, long dayIndex, TrendStats.Trend trend) {}

  private volatile StatsSnapshot statsSnapshot;

  private volatile TrendSnapshot trendSnapshot;

  /**
   * Returns the cached statistics while {@code revision} is unchanged and no captured SLA deadline
   * has passed; otherwise recomputes statistics and overdue count in a single pass.
   */
  public StatsSnapshot stats(long revision, Collection<Report> reports, long now) {

    StatsSnapshot cached = statsSnapshot;

    if (isStatsFresh(cached, revision, now)) {

      return cached;
    }

    synchronized (this) {

      cached = statsSnapshot;

      if (isStatsFresh(cached, revision, now)) {

        return cached;
      }

      ReportStats.Computed computed = ReportStats.computeWithOverdue(reports, now);

      StatsSnapshot next =
          new StatsSnapshot(revision, computed.stats(), computed.overdue(), computed.nextDueAt());

      statsSnapshot = next;

      return next;
    }
  }

  /** Convenience overload using the current wall clock. */
  public StatsSnapshot stats(long revision, Collection<Report> reports) {

    return stats(revision, reports, System.currentTimeMillis());
  }

  /**
   * Returns the cached daily trend while the revision, window size and UTC day are unchanged.
   * {@link TrendStats#compute} depends on the wall clock only through the current epoch day, so a
   * day boundary is the exact invalidation point (no opaque time-based TTL).
   */
  public TrendStats.Trend trend(
      long revision, Collection<Report> reports, int days, long now) {

    long dayIndex = now / TrendStats.MILLISECONDS_PER_DAY;

    TrendSnapshot cached = trendSnapshot;

    if (isTrendFresh(cached, revision, days, dayIndex)) {

      return cached.trend();
    }

    synchronized (this) {

      cached = trendSnapshot;

      if (isTrendFresh(cached, revision, days, dayIndex)) {

        return cached.trend();
      }

      TrendStats.Trend computed = TrendStats.compute(reports, days, now);

      trendSnapshot = new TrendSnapshot(revision, days, dayIndex, computed);

      return computed;
    }
  }

  private static boolean isStatsFresh(StatsSnapshot cached, long revision, long now) {

    return cached != null
        && cached.revision() == revision
        && (cached.nextDueAt() <= 0L || now < cached.nextDueAt());
  }

  private static boolean isTrendFresh(
      TrendSnapshot cached, long revision, int days, long dayIndex) {

    return cached != null
        && cached.revision() == revision
        && cached.days() == days
        && cached.dayIndex() == dayIndex;
  }
}
