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

package com.reportdesk.web.agent;

import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.HealthMetricsService;
import com.reportdesk.service.MaintenanceService;
import com.reportdesk.service.ReportService;
import com.reportdesk.service.WatchlistService;
import com.reportdesk.storage.AuditStorage;
import com.reportdesk.web.WebAccessTier;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * Narrow facade through which the LLM agent reads console state and performs admin operations.
 *
 * <p>Implemented by the embedded HTTP server so every tool call inherits the exact same main-thread
 * dispatch, permission checks, async audit logging and SSE broadcast as the human console. Keeping
 * the facade an interface lets the tool catalogue and conversation loop be unit tested without a
 * running Bukkit server or HTTP socket.
 */
public interface WebAgentBridge {

  /** Thrown when the authenticated session lacks the permission required by a tool. */
  final class ForbiddenException extends RuntimeException {
    public ForbiddenException(String permission) {
      super("missing permission: " + permission);
    }
  }

  /** Three-level console access tier of the authenticated session. */
  default WebAccessTier tier() {
    return WebAccessTier.FULL;
  }

  boolean has(String permission);

  void require(String permission);

  /** Dispatches Bukkit-dependent work to the server thread; never performs blocking storage IO. */
  <T> T onMain(Callable<T> task);

  ReportRepository repository();

  PluginConfig config();

  ReportService reportService();

  ConfigEditService configEditor();

  WatchlistService watchlist();

  MaintenanceService maintenance();

  /** Reloads plugin configuration (dispatched to the server thread by the implementation). */
  void reloadConfig();

  /** Asynchronously writes one scalar config value (never on the server main thread). */
  CompletableFuture<ConfigEditService.Result> setConfig(ConfigKey key, String value);

  /** Asynchronously purges reports older than {@code days} days. */
  CompletableFuture<MaintenanceService.MaintenanceResult> purgeOlderThan(int days);

  /** Queues an asynchronous data flush / backup refresh. */
  void flush();

  HealthMetricsService healthMetrics();

  AuditStorage auditStorage();

  int pageSize();

  int snapshotLimit();

  UUID staffId();

  String actor();

  /** Writes an async audit entry attributed to the authenticated web operator. */
  void audit(String action, String detail);

  void broadcast(String event);

  /** Snapshot of online player names, read on the server thread by the implementation. */
  Set<String> onlineNames();

  /** Online staff names visible to the human console's assignment dropdown. */
  List<String> onlineStaff();

  boolean validPlayerName(String name);

  String categoryDisplay(String id);
}
