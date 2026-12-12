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
package com.reportdesk.web;

/**
 * Pure mapping from a web-console action token to the report-service operation it must invoke.
 *
 * <p>Extracted so the assign/transfer decision and the "mine" predicate can be unit tested
 * without an HTTP server or a running Bukkit instance.
 */
public final class WebReportActions {

  /** The two staff-assignment operations exposed by the browser console. */
  public enum Assignment {
    ASSIGN,
    TRANSFER;

    /**
     * Maps an API action token to the operation to run. Any token other than {@code transfer}
     * (including {@code assign}) means a plain assign, matching the console's two buttons.
     */
    public static Assignment fromAction(String action) {
      return "transfer".equalsIgnoreCase(action) ? TRANSFER : ASSIGN;
    }

    public boolean isTransfer() {
      return this == TRANSFER;
    }
  }

  /** A web operator owns a report when the claim was recorded under their username. */
  public static boolean isMine(String username, String claimedByName) {
    if (username == null || username.isBlank() || claimedByName == null) {
      return false;
    }
    return username.trim().equalsIgnoreCase(claimedByName.trim());
  }

  private WebReportActions() {}
}
