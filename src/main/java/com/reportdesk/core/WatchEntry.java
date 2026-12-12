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

import java.util.Locale;
import java.util.UUID;

/**
 * One staff watch entry. A watch follows a player name (case-insensitive) so it keeps working when
 * the target is offline or changes UUID between servers.
 */
public record WatchEntry(UUID staffId, String targetName, long createdAt) {

  public WatchEntry {

    staffId = staffId == null ? new UUID(0L, 0L) : staffId;

    targetName = targetName == null ? "" : targetName.trim();

    createdAt = Math.max(0L, createdAt);
  }

  public boolean valid() {

    return !staffId.equals(new UUID(0L, 0L)) && !targetName.isBlank();
  }

  public String targetKey() {

    return targetName.toLowerCase(Locale.ROOT);
  }
}
