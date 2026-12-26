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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe in-memory report index. All GUI/command reads hit this map, never the disk.
 * Persistence is handled by the async storage layer.
 *
 * <p>Two secondary indexes keep the per-target lookups cheap instead of O(N) full scans:
 *
 * <ul>
 *   <li>{@code openByTarget} — the ids of the reports currently open, grouped by the normalised
 *       (lower-cased) target name, so {@link #countOpenForTarget} and {@link
 *       #findOpenDuplicate} only touch one target's handful of open reports;
 *   <li>{@code totalByTarget} — the total number of reports ever recorded per target, so {@link
 *       #countForTarget} is a map lookup;
 *   <li>{@code resolvedByTarget} — the resolved report count per target, so smart-priority scoring
 *       needs no full scan;
 *   <li>{@code byReporter} / {@code resolvedByReporter} — the ids and resolved count per reporter,
 *       so player history views and smart-priority scoring stay proportional to one player's
 *       reports instead of the whole repository.
 * </ul>
 *
 * <p>All are maintained on every {@code put} / {@code remove} / {@code seed}; the target name and
 * reporter id of a report never change for a given report id (all {@code with*} copies in {@link
 * Report} preserve them), so the indexes cannot drift from the primary map. {@code put} still
 * migrates the reporter index defensively if an id is ever replaced with a different reporter.
 *
 * <p>Filtering additionally reuses a small per-id cache of lower-cased query fields (see {@code
 * queryFields}), so a text query over an unchanged repository costs no lower-casing at all; the
 * cache invalidates on every state change and is evicted on removal.
 */
public final class ReportRepository {

  private final ConcurrentHashMap<Long, Report> reports = new ConcurrentHashMap<>();

  private final AtomicLong nextId = new AtomicLong(1L);

  /**
   * Monotonic revision bumped on every repository mutation. Read-heavy consumers (statistics,
   * directory and watchlist aggregations) use it as a cache key so a cached aggregation is valid
   * exactly as long as no report was added, replaced or removed, with no time-based staleness.
   */
  private final AtomicLong revision = new AtomicLong(0L);

  /** Optional per-node ID generator installed by network mode; null keeps sequential IDs. */
  private volatile java.util.function.LongSupplier idSupplier;

  /**
   * Running count of currently open reports, maintained in lock-step with {@link #openByTarget} on
   * every {@link #indexOpenAdd} / {@link #indexOpenRemove} so {@link #openCount()} is O(1) instead
   * of an O(targets) scan on each GUI render / "next open" badge.
   */
  private final AtomicLong openCounter = new AtomicLong(0L);

  private volatile boolean ready;

  /** Open report ids grouped by normalised target name; the inner map acts as a set. */
  private final ConcurrentHashMap<String, ConcurrentHashMap<Long, Boolean>> openByTarget =
      new ConcurrentHashMap<>();

  /** Total report count per normalised target name (open and terminal alike). */
  private final ConcurrentHashMap<String, AtomicInteger> totalByTarget =
      new ConcurrentHashMap<>();

  /** Resolved report count per normalised target name; used by smart-priority scoring. */
  private final ConcurrentHashMap<String, AtomicInteger> resolvedByTarget =
      new ConcurrentHashMap<>();

  /** Report ids grouped by reporter UUID, so player-history filters avoid a full scan. */
  private final ConcurrentHashMap<UUID, ConcurrentHashMap<Long, Boolean>> byReporter =
      new ConcurrentHashMap<>();

  /** Resolved report count per reporter UUID; used by smart-priority scoring. */
  private final ConcurrentHashMap<UUID, AtomicInteger> resolvedByReporter =
      new ConcurrentHashMap<>();

  /**
   * Memoised lower-cased query fields per report id, keyed by the {@code updatedAt} they were
   * built for. Entries are rebuilt lazily whenever a report is replaced with a newer state, so a
   * filter pass over an unchanged repository costs zero lower-casing. Evicted on removal.
   */
  private final ConcurrentHashMap<Long, SearchFieldEntry> searchFields =
      new ConcurrentHashMap<>();

  private static final class SearchFieldEntry {

    final long updatedAt;

    final String[] fields;

    SearchFieldEntry(long updatedAt, String[] fields) {

      this.updatedAt = updatedAt;

      this.fields = fields;
    }
  }

  /**
   * Merges reports loaded from disk. Any report already added before the load
   *
   * <p>finished (for example by an auto-detection task) is kept.
   */
  public void seed(Collection<Report> loaded) {

    long maxId = 0L;

    if (loaded != null) {

      for (Report report : loaded) {

        if (report == null) {

          continue;
        }

        if (reports.putIfAbsent(report.id(), report) == null) {

          indexAdded(report);
          revision.incrementAndGet();
        }

        maxId = Math.max(maxId, report.id());
      }
    }

    long max = maxId;

    nextId.updateAndGet(current -> Math.max(current, max + 1));

    ready = true;
  }

  public boolean isReady() {

    return ready;
  }

  /** Current mutation revision; stable while no report is added, replaced or removed. */
  public long revision() {

    return revision.get();
  }

  public long nextId() {

    java.util.function.LongSupplier supplier = idSupplier;

    return supplier != null ? supplier.getAsLong() : nextId.getAndUpdate(current -> current + 1);
  }

  /** Sets or clears ({@code null}) a custom ID generator; used when network mode toggles. */
  public void setIdSupplier(java.util.function.LongSupplier supplier) {

    this.idSupplier = supplier;
  }

  public void put(Report report) {

    if (report == null) {

      return;
    }

    Report old = reports.put(report.id(), report);

    revision.incrementAndGet();

    if (old == null) {

      indexAdded(report);
    } else {

      if (old.isOpen() != report.isOpen()) {

        // Same report id, same target: only the open state changed.
        //
        if (report.isOpen()) {

          indexOpenAdd(report.id(), report.targetName());
        } else {

          indexOpenRemove(report.id(), report.targetName());
        }
      }

      if (!java.util.Objects.equals(old.reporterId(), report.reporterId())) {

        indexReporterRemove(report.id(), old.reporterId());
        indexReporterAdd(report.id(), report.reporterId());
      }

      boolean wasResolved = old.status() == ReportStatus.RESOLVED;

      boolean isResolved = report.status() == ReportStatus.RESOLVED;

      if (wasResolved != isResolved) {

        if (isResolved) {

          indexResolvedAdd(report);
        } else {

          indexResolvedRemove(report);
        }
      }
    }
  }

  public void add(Report report) {

    put(report);
  }

  public Optional<Report> get(long id) {

    return Optional.ofNullable(reports.get(id));
  }

  public boolean remove(long id) {

    Report old = reports.remove(id);

    if (old != null) {

      revision.incrementAndGet();

      indexRemoved(old);

      searchFields.remove(id);
    }

    return old != null;
  }

  public boolean contains(long id) {

    return reports.containsKey(id);
  }

  public int size() {

    return reports.size();
  }

  public List<Report> all() {

    List<Report> snapshot = new ArrayList<>(reports.values());

    snapshot.sort(ReportFilter.all().comparator());

    return snapshot;
  }

  /**
   * Unsorted copy of every current report. Use this from loops that only need to *visit* the
   * reports (maintenance passes, statistics, player summaries) instead of {@link #all()}, which
   * copies <em>and</em> sorts the whole collection.
   */
  public List<Report> snapshot() {

    return new ArrayList<>(reports.values());
  }

  /** Number of reports that are currently open; a lookup, not a scan. */
  public int openCount() {

    return (int) openCounter.get();
  }

  public List<Report> filter(ReportFilter filter) {

    ReportFilter effective = filter == null ? ReportFilter.all() : filter;

    Collection<Report> source = sourceFor(effective);

    List<Report> matches = new ArrayList<>();

    for (Report report : source) {

      if (effective.matches(report, queryFields(report))) {

        matches.add(report);
      }
    }

    matches.sort(effective.comparator());

    return matches;
  }

  /**
   * The memoised lower-cased query fields for one report. A cached entry is reused while the
   * report's {@code updatedAt} is unchanged, which (by the invariant documented on {@link
   * Report#matchesQuery(String, String[])}) means the searched fields are unchanged too.
   */
  private String[] queryFields(Report report) {

    SearchFieldEntry entry = searchFields.get(report.id());

    if (entry != null && entry.updatedAt == report.updatedAt()) {

      return entry.fields;
    }

    String[] fields = Report.searchFields(report);

    searchFields.put(report.id(), new SearchFieldEntry(report.updatedAt(), fields));

    return fields;
  }

  /**
   * Bounded top-k selection equivalent to {@code Page.of(filter(filter), requestedPage, pageSize)}
   * without building or sorting the whole list of matches. Only entries up to the requested page's
   * end are retained, so paging costs O(N log K) with {@code K = requestedPage * pageSize} instead
   * of O(N log N) and allocates at most K report references.
   */
  public Page<Report> page(ReportFilter filter, int requestedPage, int pageSize) {

    ReportFilter effective = filter == null ? ReportFilter.all() : filter;

    Comparator<Report> comparator = effective.comparator();

    int size = Math.max(1, pageSize);

    int startPage = Math.max(1, requestedPage);

    int limit = (int) Math.min((long) startPage * size, Math.max(1L, reports.size()));

    // Max-heap of the worst selected entry; tie-breaking by iteration index reproduces the
    // stable order of List.sort over the same source collection.
    PriorityQueue<IndexedReport> selected =
        new PriorityQueue<>(
            Math.max(1, Math.min(limit, reports.size())),
            (a, b) -> {
              int cmp = comparator.compare(b.report(), a.report());
              return cmp != 0 ? cmp : Integer.compare(b.index(), a.index());
            });

    int total = 0;

    int index = 0;

    for (Report report : sourceFor(effective)) {

      if (effective.matches(report, queryFields(report))) {

        total++;

        if (selected.size() < limit) {

          selected.add(new IndexedReport(report, index));

        } else if (precedes(report, index, selected.peek(), comparator)) {

          selected.poll();
          selected.add(new IndexedReport(report, index));
        }
      }

      index++;
    }

    int pages = Math.max(1, (int) (((long) total + size - 1) / size));

    int page = Math.max(1, Math.min(startPage, pages));

    int from = (int) Math.min(total, (long) (page - 1) * size);

    int to = (int) Math.min(total, (long) from + size);

    List<IndexedReport> ordered = new ArrayList<>(selected);

    ordered.sort(
        (a, b) -> {
          int cmp = comparator.compare(a.report(), b.report());
          return cmp != 0 ? cmp : Integer.compare(a.index(), b.index());
        });

    List<Report> slice = new ArrayList<>(Math.max(0, to - from));

    for (int i = from; i < to && i < ordered.size(); i++) {

      slice.add(ordered.get(i).report());
    }

    return new Page<>(slice, page, size, total, pages);
  }

  private static boolean precedes(
      Report candidate, int candidateIndex, IndexedReport worst, Comparator<Report> comparator) {

    int cmp = comparator.compare(candidate, worst.report());

    return cmp < 0 || (cmp == 0 && candidateIndex < worst.index());
  }

  private record IndexedReport(Report report, int index) {}

  private Collection<Report> sourceFor(ReportFilter effective) {

    return effective.reporter() == null ? reports.values() : reportsOfReporter(effective.reporter());
  }

  public List<Report> byReporter(UUID reporterId) {

    if (reporterId == null) {

      return List.of();
    }

    List<Report> matches = reportsOfReporter(reporterId);

    if (!matches.isEmpty()) {

      matches.sort(
          Comparator.comparingLong(Report::createdAt)
              .reversed()
              .thenComparing(Comparator.comparingLong(Report::id).reversed()));
    }

    return matches;
  }

  /** Number of reports filed by one reporter; a secondary-index lookup, not a full scan. */
  public int countByReporter(UUID reporterId) {

    if (reporterId == null) {

      return 0;
    }

    ConcurrentHashMap<Long, Boolean> ids = byReporter.get(reporterId);

    return ids == null ? 0 : ids.size();
  }

  /** Number of resolved reports filed by one reporter; a secondary-index lookup. */
  public int countResolvedByReporter(UUID reporterId) {

    if (reporterId == null) {

      return 0;
    }

    AtomicInteger count = resolvedByReporter.get(reporterId);

    return count == null ? 0 : count.get();
  }

  /** Number of resolved reports against a target (case-insensitive); a secondary-index lookup. */
  public int countResolvedForTarget(String targetName) {

    if (targetName == null) {

      return 0;
    }

    AtomicInteger count = resolvedByTarget.get(normalizeTarget(targetName));

    return count == null ? 0 : count.get();
  }

  /** Resolves the reporter index to a weakly-consistent list of current reports. */
  private List<Report> reportsOfReporter(UUID reporterId) {

    ConcurrentHashMap<Long, Boolean> ids = byReporter.get(reporterId);

    if (ids == null || ids.isEmpty()) {

      return List.of();
    }

    List<Report> matches = new ArrayList<>(ids.size());

    for (Long id : ids.keySet()) {

      Report report = reports.get(id);

      if (report != null) {

        matches.add(report);
      }
    }

    return matches;
  }

  public Optional<Report> findOpenDuplicate(UUID reporterId, String targetName, long since) {

    if (reporterId == null || targetName == null) {

      return Optional.empty();
    }

    // Only this target's open reports are considered; the weakly-consistent
    // key-set iteration stays safe while other threads add/remove entries.
    ConcurrentHashMap<Long, Boolean> openIds = openByTarget.get(normalizeTarget(targetName));

    if (openIds == null) {

      return Optional.empty();
    }

    for (Long id : openIds.keySet()) {

      Report report = reports.get(id);

      if (report != null
          && report.isOpen()
          && reporterId.equals(report.reporterId())
          && report.createdAt() >= since) {

        return Optional.of(report);
      }
    }

    return Optional.empty();
  }

  public int countOpenForTarget(String targetName) {

    if (targetName == null) {

      return 0;
    }

    ConcurrentHashMap<Long, Boolean> openIds = openByTarget.get(normalizeTarget(targetName));

    return openIds == null ? 0 : openIds.size();
  }

  /**
   * Total number of reports (open and closed) recorded against a target.
   *
   * <p>Used by the detail view to show repeat-offender history.
   */
  public int countForTarget(String targetName) {

    if (targetName == null) {

      return 0;
    }

    AtomicInteger count = totalByTarget.get(normalizeTarget(targetName));

    return count == null ? 0 : count.get();
  }

  public List<Report> openReports() {

    List<Report> matches = new ArrayList<>();

    for (Report report : reports.values()) {

      if (report.isOpen()) {

        matches.add(report);
      }
    }

    return matches;
  }

  // ---------------------------------------------------------------------

  // Secondary index maintenance

  // ---------------------------------------------------------------------

  private void indexAdded(Report report) {

    indexTotalAdd(report.targetName());

    indexReporterAdd(report.id(), report.reporterId());

    if (report.status() == ReportStatus.RESOLVED) {

      indexResolvedAdd(report);
    }

    if (report.isOpen()) {

      indexOpenAdd(report.id(), report.targetName());
    }
  }

  private void indexRemoved(Report report) {

    indexTotalRemove(report.targetName());

    indexReporterRemove(report.id(), report.reporterId());

    if (report.status() == ReportStatus.RESOLVED) {

      indexResolvedRemove(report);
    }

    if (report.isOpen()) {

      indexOpenRemove(report.id(), report.targetName());
    }
  }

  private void indexOpenAdd(long reportId, String targetName) {

    synchronized (openByTarget) {

      openByTarget
          .computeIfAbsent(normalizeTarget(targetName), ignored -> new ConcurrentHashMap<>())
          .put(reportId, Boolean.TRUE);

      openCounter.incrementAndGet();
    }
  }

  private void indexOpenRemove(long reportId, String targetName) {

    synchronized (openByTarget) {

      String key = normalizeTarget(targetName);

      ConcurrentHashMap<Long, Boolean> set = openByTarget.get(key);

      if (set != null && set.remove(reportId) != null) {

        openCounter.decrementAndGet();

        if (set.isEmpty()) {

          openByTarget.remove(key, set);
        }
      }
    }
  }

  private void indexTotalAdd(String targetName) {

    totalByTarget
        .computeIfAbsent(normalizeTarget(targetName), ignored -> new AtomicInteger(0))
        .incrementAndGet();
  }

  private void indexTotalRemove(String targetName) {

    String key = normalizeTarget(targetName);

    AtomicInteger count = totalByTarget.get(key);

    if (count != null) {

      int remaining = count.updateAndGet(current -> current - 1);

      if (remaining <= 0) {

        totalByTarget.remove(key, count);
      }
    }
  }

  private void indexResolvedAdd(Report report) {

    resolvedByTarget
        .computeIfAbsent(normalizeTarget(report.targetName()), ignored -> new AtomicInteger(0))
        .incrementAndGet();

    if (report.reporterId() != null) {

      resolvedByReporter
          .computeIfAbsent(report.reporterId(), ignored -> new AtomicInteger(0))
          .incrementAndGet();
    }
  }

  private void indexResolvedRemove(Report report) {

    decrementAndEvict(resolvedByTarget, normalizeTarget(report.targetName()));

    if (report.reporterId() != null) {

      decrementAndEvict(resolvedByReporter, report.reporterId());
    }
  }

  private static <K> void decrementAndEvict(ConcurrentHashMap<K, AtomicInteger> map, K key) {

    AtomicInteger count = map.get(key);

    if (count != null) {

      int remaining = count.updateAndGet(current -> current - 1);

      if (remaining <= 0) {

        map.remove(key, count);
      }
    }
  }

  private void indexReporterAdd(long reportId, UUID reporterId) {

    if (reporterId == null) {

      return;
    }

    byReporter
        .computeIfAbsent(reporterId, ignored -> new ConcurrentHashMap<>())
        .put(reportId, Boolean.TRUE);
  }

  private void indexReporterRemove(long reportId, UUID reporterId) {

    if (reporterId == null) {

      return;
    }

    byReporter.computeIfPresent(
        reporterId,
        (ignored, ids) -> {
          ids.remove(reportId);
          return ids.isEmpty() ? null : ids;
        });
  }

  /** Normalises a target name the same way the reports store it (blank-safe, case-folded). */
  private static String normalizeTarget(String targetName) {

    if (targetName == null || targetName.isBlank()) {

      return "";
    }

    return targetName.trim().toLowerCase(Locale.ROOT);
  }
}
