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

package com.reportdesk.service;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.core.Report;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.bukkit.command.CommandSender;

/**
 * Read-only operational health aggregation behind {@code /reports metrics} (roadmap R1).
 *
 * <p>Everything heavy runs off the main thread: the report-side numbers are a single in-memory
 * pass over a repository snapshot copied on an async worker, and the storage sizes plus the audit
 * line count are pure file reads on that same worker. The result is cached for
 * {@code metrics.health-cache-ttl-seconds} (from {@code config.yml}; zero disables caching), so
 * repeated invocations never trigger a second aggregation.
 *
 * <p>Only {@code snapshot()} and the copy-on-write watchlist index are touched, so no Bukkit
 * state is mutated and the service is safe to call from any thread.
 */
public final class HealthMetricsService {

  /** Immutable aggregated health view. Zero storage/audit numbers mean "not collected yet". */
  public record Snapshot(
      long createdLast24h,
      long closedLast24h,
      int open,
      int overdue,
      int watchedTargets,
      long storageBytes,
      long backupBytes,
      long auditBytes,
      long auditLines,
      long computedAt) {}

  /** Rolling window covered by {@link Snapshot#createdLast24h()} and {@code closedLast24h}. */
  private static final long WINDOW_MILLIS = 24L * 60L * 60L * 1000L;

  private final ReportDeskPlugin plugin;

  private final Object computationLock = new Object();

  private volatile CompletableFuture<Snapshot> inFlight;

  private volatile Snapshot cache;

  public HealthMetricsService(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  /**
   * Pure in-memory aggregation over a report snapshot. The overdue semantics intentionally mirror
   * {@code SlaStats.compute}: non-terminal reports with a passed {@code slaDueAt} only, so the
   * metrics output can never drift from {@code /reports sla}.
   *
   * @param reports unsorted report snapshot; may contain nothing
   * @param now current epoch milliseconds
   * @param watchedTargets distinct watched-target count from the watchlist index
   * @return the aggregated report-side numbers (storage fields left at zero)
   */
  public static Snapshot aggregateReports(
      Collection<Report> reports, long now, int watchedTargets) {

    long windowStart = now - WINDOW_MILLIS;

    long created = 0L;

    long closed = 0L;

    int open = 0;

    int overdue = 0;

    if (reports != null) {

      for (Report report : reports) {

        if (report == null) {

          continue;
        }

        if (report.createdAt() >= windowStart) {

          created++;
        }

        if (report.closedAt() > 0L && report.closedAt() >= windowStart) {

          closed++;
        }

        if (!report.isTerminal()) {

          open++;

          if (report.slaDueAt() > 0L && now > report.slaDueAt()) {

            overdue++;
          }
        }
      }
    }

    return new Snapshot(created, closed, open, overdue, Math.max(0, watchedTargets), 0L, 0L, 0L, 0L, now);
  }

  /**
   * True when the cached snapshot is still within the configured TTL. A missing cache or a
   * non-positive TTL (caching disabled) always returns {@code false}.
   */
  public boolean cacheFresh(long nowMillis) {

    Snapshot snapshot = cache;

    if (snapshot == null) {

      return false;
    }

    long ttlSeconds = plugin.config().metrics().healthCacheTtlSeconds();

    if (ttlSeconds <= 0) {

      return false;
    }

    return nowMillis - snapshot.computedAt() < ttlSeconds * 1000L;
  }

  /** The most recently computed snapshot, or {@code null} before the first aggregation. */
  public Snapshot cached() {

    return cache;
  }

  /** True while an async aggregation is in flight; used to fold duplicate requests. */
  public boolean isComputing() {

    CompletableFuture<Snapshot> pending = inFlight;

    return pending != null && !pending.isDone();
  }

  /**
   * Returns the cached snapshot when fresh, otherwise starts (or joins) one async aggregation.
   * Used by the Web console's health view so it reuses the exact {@code /reports metrics} numbers
   * and TTL cache without ever touching files on the HTTP worker or the server main thread.
   */
  public CompletableFuture<Snapshot> snapshot() {

    Snapshot cached = cache;

    if (cached != null && cacheFresh(System.currentTimeMillis())) {

      return CompletableFuture.completedFuture(cached);
    }

    CompletableFuture<Snapshot> pending = inFlight;

    if (pending != null && !pending.isDone()) {

      return pending;
    }

    synchronized (computationLock) {

      pending = inFlight;

      if (pending != null && !pending.isDone()) {

        return pending;
      }

      CompletableFuture<Snapshot> next = CompletableFuture.supplyAsync(this::compute);

      inFlight = next;

      next.whenComplete(
          (result, throwable) -> {
            if (throwable == null) {

              cache = result;

            } else {

              plugin.getLogger()
                  .warning("Metrics aggregation failed: " + throwable.getMessage());
            }

            synchronized (computationLock) {

              if (inFlight == next) {

                inFlight = null;
              }
            }
          });

      return next;
    }
  }

  /**
   * Renders the metrics for the sender: straight from the cache when fresh, otherwise after one
   * async aggregation. Duplicate in-flight requests are folded into a single "computing" notice
   * instead of stacking parallel scans.
   *
   * @param sender the admin sender; never {@code null}
   */
  public void send(CommandSender sender) {

    Snapshot cached = cache;

    boolean fresh = cached != null && cacheFresh(System.currentTimeMillis());

    if (fresh) {

      render(sender, cached, true);

      return;
    }

    boolean joined = isComputing();

    CompletableFuture<Snapshot> pending = snapshot();

    if (joined) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_METRICS_COMPUTING, Map.of()));

      return;
    }

    pending.whenComplete(
        (result, throwable) -> {
          if (throwable != null) {

            sender.sendMessage(
                plugin
                    .messagesFor(sender)
                    .prefixed(MessageKeys.ADMIN_METRICS_FAILED, Map.of()));

            return;
          }

          plugin.runOnMain(() -> render(sender, result, false));
        });
  }

  /** Assembles one full snapshot; must never run on the main thread (file IO). */
  private Snapshot compute() {

    long now = System.currentTimeMillis();

    // A defensive copy of the repository map; iterating it off-thread is safe.
    List<Report> reports = plugin.repository().snapshot();

    int watched = plugin.watchlist().watchedTargetCount();

    Snapshot base = aggregateReports(reports, now, watched);

    long storage = directorySize(plugin.storage().dataDirectory(), false);

    long backup = directorySize(plugin.storage().backupDirectory(), true);

    long auditBytes = directorySize(plugin.auditStorage().directory(), true);

    long auditLines = plugin.auditStorage().countLines().join();

    return new Snapshot(
        base.createdLast24h(),
        base.closedLast24h(),
        base.open(),
        base.overdue(),
        base.watchedTargets(),
        storage,
        backup,
        auditBytes,
        auditLines,
        now);
  }

  private void render(CommandSender sender, Snapshot snapshot, boolean fromCache) {

    Messages messages = plugin.messagesFor(sender);

    sender.sendMessage(messages.prefixed(MessageKeys.ADMIN_METRICS_HEADER, Map.of()));

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_METRICS_ACTIVITY,
            Map.of(
                "created", String.valueOf(snapshot.createdLast24h()),
                "closed", String.valueOf(snapshot.closedLast24h()))));

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_METRICS_OPEN,
            Map.of(
                "open", String.valueOf(snapshot.open()),
                "overdue", String.valueOf(snapshot.overdue()))));

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_METRICS_STORAGE,
            Map.of(
                "storage", formatBytes(snapshot.storageBytes()),
                "backup", formatBytes(snapshot.backupBytes()))));

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_METRICS_AUDIT,
            Map.of(
                "lines", String.valueOf(snapshot.auditLines()),
                "size", formatBytes(snapshot.auditBytes()))));

    sender.sendMessage(
        messages.prefixed(
            MessageKeys.ADMIN_METRICS_WATCH,
            Map.of("count", String.valueOf(snapshot.watchedTargets()))));

    if (fromCache) {

      long ageSeconds =
          Math.max(0L, (System.currentTimeMillis() - snapshot.computedAt()) / 1000L);

      sender.sendMessage(
          messages
              .prefixed(
                  MessageKeys.ADMIN_METRICS_CACHED, Map.of("age", String.valueOf(ageSeconds))));
    }
  }

  /** Total size of the regular files inside {@code directory}; recursive when asked. */
  private static long directorySize(java.nio.file.Path directory, boolean recursive) {

    if (directory == null || !java.nio.file.Files.isDirectory(directory)) {

      return 0L;
    }

    long total = 0L;

    try (var stream =
        java.nio.file.Files.walk(directory, recursive ? Integer.MAX_VALUE : 1)) {

      for (java.nio.file.Path path : stream.filter(java.nio.file.Files::isRegularFile).toList()) {

        try {

          total += java.nio.file.Files.size(path);

        } catch (java.io.IOException ignored) {

          // A file vanishing between listing and sizing is not a metrics failure.
        }
      }

    } catch (java.io.IOException ignored) {

      // Directory unreadable: report zero rather than failing the whole aggregation.
    }

    return total;
  }

  /** Human-readable byte count; keeps the metrics output stable across locales. */
  static String formatBytes(long bytes) {

    if (bytes < 0L) {

      return "0 B";
    }

    if (bytes < 1024L) {

      return bytes + " B";
    }

    double value = bytes;

    String[] units = {"KiB", "MiB", "GiB", "TiB"};

    for (String unit : units) {

      value /= 1024.0d;

      if (value < 1024.0d) {

        return String.format(java.util.Locale.ROOT, "%.1f %s", value, unit);
      }
    }

    return String.format(java.util.Locale.ROOT, "%.1f PiB", value / 1024.0d);
  }
}
