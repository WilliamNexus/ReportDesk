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
import com.reportdesk.core.Verdict;
import java.util.List;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired on the main thread after a bulk close finishes. Not cancellable. */
public final class ReportBulkClosedEvent extends Event {

  private static final HandlerList HANDLERS = new HandlerList();

  private final List<Report> closed;
  private final Verdict verdict;
  private final String staffName;
  private final int closedCount;
  private final int skippedCount;
  private final int missingCount;

  public ReportBulkClosedEvent(
      List<Report> closed,
      Verdict verdict,
      String staffName,
      int closedCount,
      int skippedCount,
      int missingCount) {
    this.closed = closed == null ? List.of() : List.copyOf(closed);
    this.verdict = verdict;
    this.staffName = staffName == null ? "" : staffName;
    this.closedCount = closedCount;
    this.skippedCount = skippedCount;
    this.missingCount = missingCount;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }

  /** Immutable snapshots of the reports that were actually closed. */
  public List<Report> getClosed() {
    return closed;
  }

  public Verdict getVerdict() {
    return verdict;
  }

  public String getStaffName() {
    return staffName;
  }

  public int getClosedCount() {
    return closedCount;
  }

  public int getSkippedCount() {
    return skippedCount;
  }

  public int getMissingCount() {
    return missingCount;
  }
}
