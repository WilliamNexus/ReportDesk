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
import java.util.UUID;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired on the main thread immediately before a report is closed. Cancellable: a listener may veto
 * the closure (for example until a required external audit record exists). When cancelled the
 * report stays in its current state and no status/closed event, audit entry or notification is
 * produced.
 *
 * <p>Listeners must be fast and must not perform IO on the calling thread.
 */
public final class ReportPreCloseEvent extends Event implements Cancellable {

  private static final HandlerList HANDLERS = new HandlerList();

  private final Report report;
  private final Verdict verdict;
  private final UUID staffId;
  private final String staffName;
  private final String note;
  private boolean cancelled = false;

  public ReportPreCloseEvent(
      Report report, Verdict verdict, UUID staffId, String staffName, String note) {
    this.report = report;
    this.verdict = verdict;
    this.staffId = staffId == null ? new UUID(0L, 0L) : staffId;
    this.staffName = staffName == null ? "" : staffName;
    this.note = note == null ? "" : note;
  }

  @Override
  public HandlerList getHandlers() {
    return HANDLERS;
  }

  public static HandlerList getHandlerList() {
    return HANDLERS;
  }

  /** The report in its pre-close state. */
  public Report getReport() {
    return report;
  }

  public Verdict getVerdict() {
    return verdict;
  }

  public UUID getStaffId() {
    return staffId;
  }

  public String getStaffName() {
    return staffName;
  }

  public String getNote() {
    return note;
  }

  @Override
  public boolean isCancelled() {
    return cancelled;
  }

  @Override
  public void setCancelled(boolean cancelled) {
    this.cancelled = cancelled;
  }
}
