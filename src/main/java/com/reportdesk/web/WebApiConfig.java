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

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Validated settings for the optional browser admin console.
 *
 * <p>The console is an enhancement layer: {@link #enabled()} is {@code false} by default and the
 * server is not started at all when it is off. Every threshold here is supplied by {@code
 * config.yml}; the constructor only clamps values into safe ranges so a broken file cannot open an
 * unbounded port or accept unlimited requests.
 *
 * @param enabled master switch, default false
 * @param bind bind address; {@code 0.0.0.0} exposes the console to the LAN/public network
 * @param port listen port, 1-65535
 * @param users configured browser accounts (username + SHA-256 password hash + permission keys + access tier)
 * @param tokenTtlMinutes session token lifetime in minutes
 * @param rateLimitPerMinute request limit per authenticated session per minute
 * @param loginLimitPerMinute failed-login limit per remote client IP per minute
 * @param loginUserLimitPerMinute failed-login limit per normalized username per minute
 * @param maxBodyBytes maximum request body size
 * @param pageSize default page size for API collections
 * @param snapshotLimit maximum number of reports returned by the dashboard snapshot endpoint
 * @param sseEnabled server-sent event stream switch
 * @param sseHeartbeatSeconds SSE heartbeat interval
 * @param maxSseClients maximum simultaneous SSE connections
 * @param turnstileEnabled whether Cloudflare Turnstile login protection is enforced
 * @param turnstileSiteKey public Turnstile site key rendered by the browser widget
 * @param turnstileSecretKey private Turnstile secret used to verify tokens server-side
 * @param trustedProxyIps comma-separated IP literals of reverse proxies allowed to set forwarded
 *     headers; empty disables proxy awareness
 * @param taskHistoryLimit maximum number of in-memory export/maintenance task statuses retained
 * @param agent validated settings for the optional LLM-backed admin agent (disabled by default)
 */
public record WebApiConfig(
    boolean enabled,
    String bind,
    int port,
    List<WebAccount> users,
    int tokenTtlMinutes,
    int rateLimitPerMinute,
    int loginLimitPerMinute,
    int loginUserLimitPerMinute,
    int maxBodyBytes,
    int pageSize,
    int snapshotLimit,
    boolean sseEnabled,
    int sseHeartbeatSeconds,
    int maxSseClients,
    boolean turnstileEnabled,
    String turnstileSiteKey,
    String turnstileSecretKey,
    String trustedProxyIps,
    int taskHistoryLimit,
    WebAgentConfig agent) {

  /** Backwards-compatible constructor for callers that do not override the task history limit. */
  public WebApiConfig(
      boolean enabled,
      String bind,
      int port,
      List<WebAccount> users,
      int tokenTtlMinutes,
      int rateLimitPerMinute,
      int loginLimitPerMinute,
      int loginUserLimitPerMinute,
      int maxBodyBytes,
      int pageSize,
      int snapshotLimit,
      boolean sseEnabled,
      int sseHeartbeatSeconds,
      int maxSseClients,
      boolean turnstileEnabled,
      String turnstileSiteKey,
      String turnstileSecretKey,
      String trustedProxyIps) {
    this(
        enabled,
        bind,
        port,
        users,
        tokenTtlMinutes,
        rateLimitPerMinute,
        loginLimitPerMinute,
        loginUserLimitPerMinute,
        maxBodyBytes,
        pageSize,
        snapshotLimit,
        sseEnabled,
        sseHeartbeatSeconds,
        maxSseClients,
        turnstileEnabled,
        turnstileSiteKey,
        turnstileSecretKey,
        trustedProxyIps,
        50,
        WebAgentConfig.DISABLED);
  }

  /** Backwards-compatible constructor for callers that do not configure the LLM agent. */
  public WebApiConfig(
      boolean enabled,
      String bind,
      int port,
      List<WebAccount> users,
      int tokenTtlMinutes,
      int rateLimitPerMinute,
      int loginLimitPerMinute,
      int loginUserLimitPerMinute,
      int maxBodyBytes,
      int pageSize,
      int snapshotLimit,
      boolean sseEnabled,
      int sseHeartbeatSeconds,
      int maxSseClients,
      boolean turnstileEnabled,
      String turnstileSiteKey,
      String turnstileSecretKey,
      String trustedProxyIps,
      int taskHistoryLimit) {
    this(
        enabled,
        bind,
        port,
        users,
        tokenTtlMinutes,
        rateLimitPerMinute,
        loginLimitPerMinute,
        loginUserLimitPerMinute,
        maxBodyBytes,
        pageSize,
        snapshotLimit,
        sseEnabled,
        sseHeartbeatSeconds,
        maxSseClients,
        turnstileEnabled,
        turnstileSiteKey,
        turnstileSecretKey,
        trustedProxyIps,
        taskHistoryLimit,
        WebAgentConfig.DISABLED);
  }

  /** Permission keys accepted from config.yml and echoed to the browser. */
  public static final Set<String> VALID_PERMISSIONS =
      Set.of(
          "admin", "close", "assign", "delete", "config", "watch", "evidence", "maintenance");

  /** All keys granted to the bootstrap account when no accounts are configured. */
  public static final Set<String> BOOTSTRAP_PERMISSIONS = VALID_PERMISSIONS;

  public WebApiConfig {
    bind = bind == null || bind.isBlank() ? "127.0.0.1" : bind.trim();
    port = port <= 0 || port > 65535 ? 8888 : port;
    users = users == null ? List.of() : List.copyOf(users);
    tokenTtlMinutes = clamp(tokenTtlMinutes, 1, 10_080, 480);
    rateLimitPerMinute = clamp(rateLimitPerMinute, 1, 100_000, 120);
    loginLimitPerMinute = clamp(loginLimitPerMinute, 1, 10_000, 10);
    loginUserLimitPerMinute = clamp(loginUserLimitPerMinute, 1, 10_000, 10);
    maxBodyBytes = clamp(maxBodyBytes, 512, 4_194_304, 65_536);
    pageSize = clamp(pageSize, 1, 200, 20);
    snapshotLimit = clamp(snapshotLimit, 1, 20_000, 1_000);
    sseHeartbeatSeconds = clamp(sseHeartbeatSeconds, 5, 300, 25);
    maxSseClients = clamp(maxSseClients, 1, 200, 25);
    taskHistoryLimit = clamp(taskHistoryLimit, 1, 500, 50);
    // The public site key is only ever shown to the browser; the private secret is
    // used solely for the server-side verify call. Both are trimmed and null-safe.
    turnstileSiteKey = turnstileSiteKey == null ? "" : turnstileSiteKey.trim();
    turnstileSecretKey = turnstileSecretKey == null ? "" : turnstileSecretKey.trim();
    trustedProxyIps = ClientIpResolver.canonicalTrustedProxies(trustedProxyIps, null);
    agent = agent == null ? WebAgentConfig.DISABLED : agent;
  }

  public static WebApiConfig disabled() {
    return new WebApiConfig(
        false,
        "127.0.0.1",
        8888,
        List.of(),
        480,
        120,
        10,
        10,
        65_536,
        20,
        1_000,
        false,
        25,
        25,
        false,
        "",
        "",
        "",
        50,
        WebAgentConfig.DISABLED);
  }

  private static int clamp(int value, int min, int max, int fallback) {
    if (value <= 0) {
      return fallback;
    }
    return Math.max(min, Math.min(max, value));
  }

  /**
   * A browser account: username, SHA-256 hex digest of the password, fine-grained permission keys
   * and a three-level access tier that caps operations across the entire console.
   */
  public record WebAccount(
      String username, String passwordHash, Set<String> permissions, WebAccessTier tier) {

    /** Backwards-compatible constructor deriving the tier from legacy permission keys. */
    public WebAccount(String username, String passwordHash, Set<String> permissions) {
      this(username, passwordHash, permissions, null);
    }

    public WebAccount {
      username = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
      passwordHash = passwordHash == null ? "" : passwordHash.trim().toLowerCase(Locale.ROOT);
      boolean explicitTier = tier != null;
      java.util.Set<String> normalized = new java.util.LinkedHashSet<>();
      if (permissions != null) {
        for (String permission : permissions) {
          if (permission == null) {
            continue;
          }
          String key = permission.trim().toLowerCase(Locale.ROOT);
          if (VALID_PERMISSIONS.contains(key)) {
            normalized.add(key);
          }
        }
      }
      // An account configured with only "tier: readonly|operator|full" gets all read surfaces;
      // the tier itself is what restricts writes. Legacy accounts without tier keep their exact
      // permission set and derive their tier from it.
      if (normalized.isEmpty() && explicitTier) {
        normalized.addAll(VALID_PERMISSIONS);
      }
      permissions = Set.copyOf(normalized);
      tier = explicitTier ? tier : WebAccessTier.fromPermissions(permissions);
    }

    public boolean valid() {
      return !username.isBlank() && passwordHash.matches("[0-9a-f]{64}") && !permissions.isEmpty();
    }

    public boolean has(String permission) {
      return permissions.contains(permission);
    }
  }
}
