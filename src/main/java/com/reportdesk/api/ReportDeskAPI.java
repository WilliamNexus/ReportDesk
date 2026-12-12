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

/**
 * Stable entry point for other plugins that want to integrate with ReportDesk.
 *
 * <p>Obtain an instance with {@link ReportDeskAPIProvider#get()} (preferred) or through Bukkit's
 * {@code ServicesManager} under {@code ReportDeskAPI.class}. Both routes return the same object,
 * which stays valid for the lifetime of the server. Never cache it across a server restart.
 *
 * <pre>{@code
 * ReportDeskAPI api = ReportDeskAPIProvider.get().orElse(null);
 * if (api == null) return; // ReportDesk not installed / not enabled
 *
 * long open = api.queries().openReports().size();
 * api.actions().addNote(42L, "MyPlugin", "Followed up from my plugin")
 *     .thenAccept(result -> { if (!result.success()) warn(result.message()); });
 * }</pre>
 *
 * <p><b>Contract stability</b>: types in {@code com.reportdesk.api} are the supported surface.
 * Core/service classes may change shape between releases; prefer the API interfaces wherever they
 * cover the need. {@link #apiVersion()} lets integrations branch on capabilities.
 *
 * <p><b>Threading</b>: every {@link #queries()} method is read-only, hits the in-memory index and
 * is safe from any thread. Every {@link #actions()} method is safe to call from any thread: it
 * executes on the server main thread when called there and otherwise schedules the work there,
 * completing its future on that thread.
 */
public interface ReportDeskAPI {

  /** API contract version. Incremented only when the supported surface changes incompatibly. */
  String API_VERSION = "1.0";

  /** Returns {@link #API_VERSION} of the running implementation. */
  String apiVersion();

  /** Whether the in-memory report index has finished loading from disk. */
  boolean isReady();

  /** Read-only query surface. Safe from any thread. */
  ReportQueries queries();

  /** Write surface. All mutations run on the server main thread. */
  ReportActions actions();

  /** Extension points for registering third-party providers and channels. */
  ExtensionRegistries extensions();

  /** Convenience equivalent to {@code queries().findById(id)}. */
  default java.util.Optional<Report> findReport(long id) {
    return queries().findById(id);
  }
}
