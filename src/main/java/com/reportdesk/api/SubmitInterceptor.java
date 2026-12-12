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

import java.util.UUID;

/**
 * SPI for vetoing or annotating a player report before it enters the submission pipeline.
 *
 * <p>Called on the server main thread. Implementations must be fast and must not perform IO;
 * return a decision instead. Any thrown exception is isolated and treated as "allow".
 *
 * <pre>{@code
 * public class MyGuard implements SubmitInterceptor {
 *   public String id() { return "my-guard"; }
 *   public Decision beforeSubmit(Context ctx) {
 *     if (isKnownSpammer(ctx.reporterId())) return Decision.deny("Please wait before reporting");
 *     return Decision.allow("");   // optional note appended to the report detail
 *   }
 * }
 * }</pre>
 */
public interface SubmitInterceptor {

  String id();

  default Decision beforeSubmit(Context context) {
    return Decision.allow("");
  }

  /** Immutable view of an in-flight submission. */
  record Context(
      UUID reporterId,
      String reporterName,
      String targetName,
      String category,
      String detail,
      String source) {}

  /**
   * @param allow whether the report may proceed
   * @param note optional annotation appended to the detail (ignored when denied)
   * @param denyMessage short reason shown to the reporter when denied
   */
  record Decision(boolean allow, String note, String denyMessage) {

    public static Decision allow(String note) {
      return new Decision(true, note == null ? "" : note, "");
    }

    public static Decision deny(String message) {
      return new Decision(false, "", message == null || message.isBlank() ? "Submission blocked" : message);
    }
  }
}
