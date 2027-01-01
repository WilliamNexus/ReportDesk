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

import java.util.Locale;
import java.util.Set;

/**
 * Three-level access tier for the entire web management console.
 *
 * <p>Tiers sit above the existing fine-grained permission nodes: a node still has to be granted,
 * and the tier additionally caps what an account may do across REST endpoints, the AI assistant,
 * slash commands and destructive confirmations.
 *
 * <ul>
 *   <li>{@link #READONLY}: read every console surface, including audit, metrics, sessions and
 *       configuration; no mutations anywhere.</li>
 *   <li>{@link #OPERATOR}: read plus routine report triage (claim/release, close/reopen, note,
 *       reply, assign/transfer, watchlist, bulk close) and non-destructive agent tools; no config
 *       edits, reload, maintenance purge/backup, report deletion or session revocation.</li>
 *   <li>{@link #FULL}: unrestricted access within the granted permission nodes, including system
 *       maintenance, destructive commands and confirmation approvals.</li>
 * </ul>
 */
public enum WebAccessTier {
  READONLY("readonly", "只读"),
  OPERATOR("operator", "操作员"),
  FULL("full", "完全访问");

  /** Permission nodes that only relate to reading or non-destructive inspection. */
  public static final Set<String> READONLY_NODES = Set.of("evidence", "watch");

  /** Permission nodes allowed for routine triage in the operator tier. */
  public static final Set<String> OPERATOR_WRITE_NODES = Set.of("admin", "close", "assign", "watch");

  /** Legacy nodes that indicate an account was intended as an operator before tiers existed. */
  private static final Set<String> OPERATOR_LEGACY_NODES = Set.of("admin", "close", "assign");

  /** Permission nodes reserved for the full-access tier. */
  public static final Set<String> FULL_ONLY_NODES = Set.of("config", "maintenance", "delete");

  /** HTTP methods that never mutate console state. */
  private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

  /** Non-mutating POST endpoints required by the browser's login and SSE lifecycle. */
  private static final Set<String> SESSION_ENDPOINTS =
      Set.of("/api/logout", "/api/stream-token");

  /** Agent endpoints an operator may use; confirmations and undos stay full-access only. */
  private static final Set<String> OPERATOR_AGENT_ENDPOINTS =
      Set.of("/api/agent", "/api/agent/chat", "/api/agent/command", "/api/agent/reset");

  private final String id;
  private final String label;

  WebAccessTier(String id, String label) {
    this.id = id;
    this.label = label;
  }

  public String id() {
    return id;
  }

  public String label() {
    return label;
  }

  /** Parses a configured tier id, returning {@code null} for unknown or blank values. */
  public static WebAccessTier from(String raw) {
    if (raw == null) {
      return null;
    }
    String value = raw.trim().toLowerCase(Locale.ROOT);
    for (WebAccessTier tier : values()) {
      if (tier.id.equals(value)) {
        return tier;
      }
    }
    return null;
  }

  /** Derives a backwards-compatible tier from legacy permission-node sets. */
  public static WebAccessTier fromPermissions(Set<String> permissions) {
    if (permissions == null || permissions.isEmpty()) {
      return READONLY;
    }
    for (String node : FULL_ONLY_NODES) {
      if (permissions.contains(node)) {
        return FULL;
      }
    }
    for (String node : OPERATOR_LEGACY_NODES) {
      if (permissions.contains(node)) {
        return OPERATOR;
      }
    }
    return READONLY;
  }

  /** True when this tier permits a request with the given permission node and HTTP semantics. */
  public boolean allows(String permission, boolean readRequest) {
    if (readRequest) {
      return true;
    }
    return switch (this) {
      case READONLY -> false;
      case OPERATOR -> OPERATOR_WRITE_NODES.contains(permission);
      case FULL -> true;
    };
  }

  /** True when this tier permits the HTTP request before fine-grained permission checks. */
  public boolean allowsRequest(String method, String path) {
    String verb = method == null ? "" : method.toUpperCase(Locale.ROOT);
    if (READ_METHODS.contains(verb) || SESSION_ENDPOINTS.contains(path)) {
      return true;
    }
    return switch (this) {
      case READONLY -> false;
      case OPERATOR -> operatorWriteAllowed(path);
      case FULL -> true;
    };
  }

  private static boolean operatorWriteAllowed(String path) {
    if (OPERATOR_AGENT_ENDPOINTS.contains(path)) {
      return true;
    }
    if ("/api/watchlist".equals(path) || path.startsWith("/api/watchlist/")) {
      return true;
    }
    if ("/api/reports/bulk-close".equals(path)) {
      return true;
    }
    if (path.startsWith("/api/reports/")) {
      String rest = path.substring("/api/reports/".length());
      int slash = rest.indexOf('/');
      if (slash <= 0 || slash == rest.length() - 1) {
        return false;
      }
      String action = rest.substring(slash + 1);
      return Set.of("claim", "release", "reopen", "close", "assign", "transfer", "note", "reply")
          .contains(action);
    }
    return false;
  }

  /** True when this tier may invoke an agent tool with the given capability profile. */
  public boolean allowsTool(String group, String permission, boolean destructive) {
    return switch (this) {
      case READONLY -> "insight".equals(group);
      case OPERATOR -> "insight".equals(group)
          || (!destructive && OPERATOR_WRITE_NODES.contains(permission));
      case FULL -> true;
    };
  }
}
