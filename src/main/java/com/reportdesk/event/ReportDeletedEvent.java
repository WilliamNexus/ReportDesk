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
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired on the main thread after a report and its evidence are deleted. Not cancellable. */
public final class ReportDeletedEvent extends Event {

  private static final HandlerList HANDLERS = new HandlerList();

  private final Report report;
  private final String staffName;

  public ReportDeletedEvent(Report report, String staffName) {
    this.report = report;
    this.staffName = staffName == null ? "" : staffName;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }

  /** Snapshot of the report as it was just before deletion. */
  public Report getReport() {
    return report;
  }

  public String getStaffName() {
    return staffName;
  }
}
