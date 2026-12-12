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

package com.reportdesk.event;

import com.reportdesk.core.Report;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired on the main thread after a closed report is reopened. Not cancellable. */
public final class ReportReopenedEvent extends Event {

  private static final HandlerList HANDLERS = new HandlerList();

  private final Report report;
  private final UUID staffId;
  private final String staffName;

  public ReportReopenedEvent(Report report, UUID staffId, String staffName) {
    this.report = report;
    this.staffId = staffId == null ? new UUID(0L, 0L) : staffId;
    this.staffName = staffName == null ? "" : staffName;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }

  /** The report in its reopened (open) state. */
  public Report getReport() {
    return report;
  }

  public UUID getStaffId() {
    return staffId;
  }

  public String getStaffName() {
    return staffName;
  }
}
