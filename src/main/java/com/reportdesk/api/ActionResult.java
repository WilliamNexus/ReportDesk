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
import java.util.Map;
import java.util.Optional;

/**
 * Outcome of an API action. Always carries a stable {@link ActionStatus}, an already-localized
 * human-readable message and, on success, the resulting report.
 *
 * @param status stable machine-readable outcome
 * @param report the affected report on success, or {@code null} on failure
 * @param message server-default-language message, safe to show to the actor
 * @param messageKey original i18n key, for integrations that render it themselves
 * @param placeholders placeholders for {@code messageKey}
 */
public record ActionResult(
    ActionStatus status,
    Report reportValue,
    String message,
    String messageKey,
    Map<String, String> placeholders) {

  public ActionResult {
    placeholders = placeholders == null ? Map.of() : Map.copyOf(placeholders);
    message = message == null ? "" : message;
    messageKey = messageKey == null ? "" : messageKey;
  }

  public boolean success() {
    return status == ActionStatus.SUCCESS;
  }

  public long reportId() {
    return reportValue == null ? 0L : reportValue.id();
  }

  /** The affected report on success, as an optional. */
  public Optional<Report> report() {
    return Optional.ofNullable(reportValue);
  }

  public static ActionResult ok(Report report, String message, String messageKey) {
    return new ActionResult(ActionStatus.SUCCESS, report, message, messageKey, Map.of());
  }

  public static ActionResult failure(
      ActionStatus status, String message, String messageKey, Map<String, String> placeholders) {
    return new ActionResult(status, null, message, messageKey, placeholders);
  }

  /** Generic failure with no report-specific message. */
  public static ActionResult failure(ActionStatus status, String message) {
    return failure(status, message, "", Map.of());
  }
}
