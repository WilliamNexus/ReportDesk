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

package com.reportdesk.api;

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportStats;
import com.reportdesk.core.ReportStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only report queries backed by the in-memory index. No file or database IO happens here, so
 * these methods are safe to call from any thread (main, scheduler worker, HTTP worker).
 *
 * <p>All collections are immutable snapshots: they will not change when a report is later updated,
 * and mutating them throws. To see newer state, call the query again.
 */
public interface ReportQueries {

  Optional<Report> findById(long id);

  /** All reports naming the given target, case-insensitively, newest first. */
  List<Report> findByTarget(String targetName);

  /** All reports filed by the given reporter, newest first. */
  List<Report> findByReporter(UUID reporterId);

  /** Reports still actionable by staff (open or claimed), newest first. */
  List<Report> openReports();

  /** Reports in one status, newest first. */
  List<Report> byStatus(ReportStatus status);

  /** Arbitrary filter over the in-memory snapshot, e.g. {@code ReportFilter.unclosed()}. */
  List<Report> filter(ReportFilter filter);

  /** Immutable snapshot of every report, newest first. */
  List<Report> all();

  /** Aggregated counts over a fresh snapshot; no caching, no IO. */
  ReportStats stats();

  /** Enabled categories in display order. */
  List<ReportCategory> categories();

  /** Whether the report index has finished loading from disk. */
  boolean isReady();
}
