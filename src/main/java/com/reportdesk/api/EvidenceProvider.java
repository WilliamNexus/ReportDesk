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
import java.util.List;
import java.util.Map;

/**
 * SPI for attaching third-party context to a newly created report as a staff note.
 *
 * <p>Called on the server main thread right after a report is persisted. Return a small list of
 * key/value facts (for example {@code "permission-group=vip"} or {@code "previous-bans=2"}); each
 * pair is stored as an audit-visible staff note authored by this provider's id. Return an empty
 * list to add nothing. Never perform IO here - a throwing provider is isolated and skipped.
 */
public interface EvidenceProvider {

  String id();

  default List<Map.Entry<String, String>> facts(Report report) {
    return List.of();
  }
}
