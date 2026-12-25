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

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * One unified activity log entry (staff, player, console, web console or system). The format is
 * tab-separated so it stays readable and is easy to parse without a JSON dependency on the read
 * path. The seventh column records the actor type; legacy six-column lines are still readable and
 * mapped to a best-effort actor type.
 */
public record AuditEntry(
    long timestamp,
    UUID actorId,
    String actorName,
    String action,
    long reportId,
    String detail,
    ActorType actorType) {

  /** Origin of an activity log entry. */
  public enum ActorType {
    STAFF,
    PLAYER,
    CONSOLE,
    WEB,
    SYSTEM,
    UNKNOWN
  }

  public AuditEntry {
    actorId = actorId == null ? new UUID(0L, 0L) : actorId;
    actorName = clean(actorName);
    action = clean(action);
    detail = clean(detail);
    actorType = actorType == null ? ActorType.UNKNOWN : actorType;
  }

  /** Legacy six-column constructor used by older callers and historical log lines. */
  public AuditEntry(
      long timestamp, UUID actorId, String actorName, String action, long reportId, String detail) {
    this(timestamp, actorId, actorName, action, reportId, detail, ActorType.UNKNOWN);
  }

  public String toLine() {
    return Instant.ofEpochMilli(timestamp)
        + "\t"
        + actorId
        + "\t"
        + actorName
        + "\t"
        + action
        + "\t"
        + (reportId <= 0 ? "-" : String.valueOf(reportId))
        + "\t"
        + detail
        + "\t"
        + actorType.name();
  }

  public static AuditEntry fromLine(String line) {
    if (line == null || line.isBlank()) {
      return null;
    }
    String[] parts = line.split("\t", -1);
    if (parts.length < 6) {
      return null;
    }
    try {
      long timestamp = Instant.parse(parts[0]).toEpochMilli();
      UUID actor = UUID.fromString(parts[1]);
      long reportId = "-".equals(parts[4]) ? 0L : Long.parseLong(parts[4]);
      ActorType type =
          parts.length >= 7 ? parseType(parts[6]) : inferLegacyType(parts[3]);
      return new AuditEntry(timestamp, actor, parts[2], parts[3], reportId, parts[5], type);
    } catch (RuntimeException exception) {
      return null;
    }
  }

  public static ActorType parseType(String value) {
    if (value == null || value.isBlank()) {
      return ActorType.UNKNOWN;
    }
    try {
      return ActorType.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      return ActorType.UNKNOWN;
    }
  }

  /** Best-effort classification for log lines written before the actor type column existed. */
  private static ActorType inferLegacyType(String action) {
    String upper = action == null ? "" : action.toUpperCase(Locale.ROOT);
    if (upper.startsWith("PLAYER_") || "REPORT_CREATE".equals(upper)) {
      return ActorType.PLAYER;
    }
    if (upper.startsWith("WEB_")) {
      return ActorType.WEB;
    }
    if (upper.startsWith("SYSTEM_")
        || "AUTO_CLOSE".equals(upper)
        || "RETENTION_PURGE".equals(upper)
        || "SLA_ALERT".equals(upper)
        || "MANUAL_PURGE".equals(upper)) {
      return ActorType.SYSTEM;
    }
    return ActorType.STAFF;
  }

  public boolean matches(ActorType filter) {
    return filter == null || actorType == filter;
  }

  private static String clean(String value) {
    if (value == null) {
      return "";
    }
    return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
  }
}
