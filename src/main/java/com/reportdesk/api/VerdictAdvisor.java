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
import com.reportdesk.core.Verdict;
import java.util.Optional;

/**
 * SPI for advisory verdict suggestions shown to staff in the admin detail view.
 *
 * <p>Advisors never close reports and never trigger punishments: they only suggest. The admin
 * always decides. Called synchronously on the main thread with an immutable report snapshot; a
 * throwing advisor is isolated and ignored.
 */
public interface VerdictAdvisor {

  String id();

  default Optional<Suggestion> suggest(Report report) {
    return Optional.empty();
  }

  /** @param verdict the suggested outcome; {@code null} suggestions are discarded */
  record Suggestion(Verdict verdict, String reason) {

    public Suggestion {
      reason = reason == null ? "" : reason;
    }
  }
}
