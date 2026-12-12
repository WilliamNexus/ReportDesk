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

import com.reportdesk.core.ReportSubmissionService.SubmitReason;

/** Stable, machine-readable outcome codes for {@link ReportActions}. */
public enum ActionStatus {
  SUCCESS,
  NOT_READY,
  INVALID_INPUT,
  INVALID_TARGET,
  INVALID_CATEGORY,
  CATEGORY_DISABLED,
  SELF_REPORT,
  TARGET_OFFLINE,
  DETAIL_PROBLEM,
  RATE_LIMITED,
  DUPLICATE,
  NOT_FOUND,
  CONFLICT,
  DISABLED,
  CANCELLED,
  ERROR;

  /** Maps the internal submission reason onto this stable API code. */
  public static ActionStatus from(SubmitReason reason) {
    if (reason == null) {
      return ERROR;
    }
    return switch (reason) {
      case SUCCESS -> SUCCESS;
      case NOT_READY -> NOT_READY;
      case INVALID_TARGET -> INVALID_TARGET;
      case CATEGORY_UNKNOWN -> INVALID_CATEGORY;
      case CATEGORY_DISABLED -> CATEGORY_DISABLED;
      case SELF_REPORT -> SELF_REPORT;
      case REQUIRES_ONLINE, OFFLINE_DISABLED -> TARGET_OFFLINE;
      case DETAIL_EMPTY, DETAIL_TOO_SHORT, DETAIL_TOO_LONG, DETAIL_ILLEGAL, DETAIL_BLOCKED ->
          DETAIL_PROBLEM;
      case COOLDOWN, DAILY_LIMIT, MAX_OPEN, ACCOUNT_TOO_YOUNG -> RATE_LIMITED;
      case SAME_TARGET, DUPLICATE -> DUPLICATE;
      case CANCELLED -> CANCELLED;
    };
  }
}
