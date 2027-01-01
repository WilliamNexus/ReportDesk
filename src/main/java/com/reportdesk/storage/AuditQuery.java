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

package com.reportdesk.storage;

import com.reportdesk.core.AuditEntry;
import java.util.Locale;

/**
 * Multi-dimensional, read-only audit filter behind {@code GET /api/audit} (roadmap R6).
 *
 * <p>Every dimension is optional; a {@code null} or blank value means "do not filter". Time bounds
 * are inclusive epoch milliseconds. All comparisons are case-insensitive and null-safe so a
 * malformed query parameter can never throw while scanning a log file.
 *
 * @param actorType actor origin ({@code null} means all types)
 * @param actor case-insensitive substring of the actor name or actor UUID
 * @param action case-insensitive exact action name
 * @param keyword case-insensitive substring of actor name, action, detail or report id
 * @param fromMillis inclusive lower timestamp bound, {@code <= 0} means unbounded
 * @param toMillis inclusive upper timestamp bound, {@code <= 0} means unbounded
 */
public record AuditQuery(
    AuditEntry.ActorType actorType,
    String actor,
    String action,
    String keyword,
    long fromMillis,
    long toMillis) {

  public static final AuditQuery NONE =
      new AuditQuery(null, "", "", "", 0L, 0L);

  /** True when no filter dimension is active; the raw log line is accepted as-is. */
  public boolean isUnfiltered() {
    return actorType == null
        && (actor == null || actor.isBlank())
        && (action == null || action.isBlank())
        && (keyword == null || keyword.isBlank())
        && fromMillis <= 0L
        && toMillis <= 0L;
  }

  /** True when the entry satisfies every configured dimension. */
  public boolean matches(AuditEntry entry) {
    if (entry == null) {
      return false;
    }
    if (actorType != null && !entry.matches(actorType)) {
      return false;
    }
    if (!matchesSubstring(actor, entry.actorName(), entry.actorId().toString())) {
      return false;
    }
    if (!matchesExact(action, entry.action())) {
      return false;
    }
    if (fromMillis > 0L && entry.timestamp() < fromMillis) {
      return false;
    }
    if (toMillis > 0L && entry.timestamp() > toMillis) {
      return false;
    }
    if (keyword != null && !keyword.isBlank()) {
      String needle = keyword.trim().toLowerCase(Locale.ROOT);
      boolean hit =
          contains(entry.actorName(), needle)
              || contains(entry.action(), needle)
              || contains(entry.detail(), needle)
              || contains(String.valueOf(entry.reportId()), needle)
              || contains(entry.actorType().name(), needle);
      if (!hit) {
        return false;
      }
    }
    return true;
  }

  private static boolean matchesSubstring(String filter, String... fields) {
    if (filter == null || filter.isBlank()) {
      return true;
    }
    String needle = filter.trim().toLowerCase(Locale.ROOT);
    for (String field : fields) {
      if (contains(field, needle)) {
        return true;
      }
    }
    return false;
  }

  private static boolean matchesExact(String filter, String value) {
    return filter == null || filter.isBlank()
        || value.equalsIgnoreCase(filter.trim());
  }

  private static boolean contains(String value, String lowerNeedle) {
    return value != null && value.toLowerCase(Locale.ROOT).contains(lowerNeedle);
  }
}
