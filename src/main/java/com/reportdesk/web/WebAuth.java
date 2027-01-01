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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory session and rate-limit state for the browser console.
 *
 * <p>Passwords are never stored in clear text: the config holds a SHA-256 hex digest and login
 * compares digests in constant time. Sessions are opaque random tokens with an expiry derived from
 * {@link WebApiConfig#tokenTtlMinutes()}. Both rate windows are per-key and evicted lazily, so no
 * background task and no high-frequency event listener is involved.
 */
public final class WebAuth {

  /** Upper bound for a normalized username used as a per-account rate-limit key. */
  private static final int MAX_USERNAME_LENGTH = 64;

  /** Result of a login attempt. */
  public enum LoginResult {
    OK,
    INVALID_CREDENTIALS,
    RATE_LIMITED,
    NO_ACCOUNTS
  }

  /** Outcome of a login attempt, carrying the issued token on success. */
  public record LoginResponse(LoginResult result, String token) {

    public static LoginResponse of(LoginResult result) {
      return new LoginResponse(result, "");
    }
  }

  /** Outcome of an administrator's session revocation request. */
  public enum RevokeResult {
    REVOKED,
    NOT_FOUND,
    SELF_DENIED
  }

  /** Non-secret view of an active session for the console's session management panel. */
  public record SessionView(
      String id,
      String username,
      Set<String> permissions,
      WebAccessTier tier,
      long expiresAt,
      boolean current) {}

  public record Session(
      String id, String username, Set<String> permissions, WebAccessTier tier, long expiresAt) {

    public Session {
      if (tier == null) {
        tier = WebAccessTier.fromPermissions(permissions);
      }
    }

    public boolean alive(long now) {
      return now < expiresAt;
    }

    public boolean has(String permission) {
      return permission != null && permissions.contains(permission);
    }
  }

  private record Window(long resetAt, int count) {}

  private volatile WebApiConfig config;

  private final LongSupplier now;

  private final SecureRandom random = new SecureRandom();

  /** Replaced atomically on config reload so HTTP workers never observe a half-installed set. */
  private volatile Map<String, WebApiConfig.WebAccount> accounts = Map.of();

  private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

  private final ConcurrentHashMap<String, Window> requestWindows = new ConcurrentHashMap<>();

  private final ConcurrentHashMap<String, Window> loginWindows = new ConcurrentHashMap<>();

  /** Failed-login windows keyed by normalized username, independent of source IP. */
  private final ConcurrentHashMap<String, Window> accountLoginWindows = new ConcurrentHashMap<>();

  /** Short-lived, single-purpose tokens used only by the read-only SSE stream. */
  private final ConcurrentHashMap<String, Session> streamTokens = new ConcurrentHashMap<>();

  /** Generated when no config account exists; kept only as a digest across listener rebuilds. */
  private volatile String bootstrapPasswordHash = "";

  public WebAuth(WebApiConfig config) {
    this(config, System::currentTimeMillis);
  }

  public WebAuth(WebApiConfig config, LongSupplier now) {
    this.config = config;
    this.now = now;
    this.accounts = snapshotAccounts(config.users());
  }

  /**
   * Ensures at least one usable account exists. When the admin has not configured any, a random
   * password is generated, its digest is installed, and the clear text is returned once so the
   * plugin can log it. No file IO happens here.
   *
   * @return the generated clear-text password, or {@code null} when config already has accounts
   */
  public String ensureBootstrapAccount() {
    if (!accounts.isEmpty()) {
      return null;
    }
    if (!bootstrapPasswordHash.isEmpty()) {
      // The listener is being rebuilt after a reload (e.g. saving config from the web panel).
      // Reinstall the same temporary account instead of generating a new password - otherwise the
      // console notice and credentials file would go stale and every browser would be logged out.
      installBootstrapAccount();
      return null;
    }
    byte[] bytes = new byte[18];
    random.nextBytes(bytes);
    String password = base36(bytes);
    bootstrapPasswordHash = digest(password);
    installBootstrapAccount();
    return password;
  }

  /**
   * Applies accounts from a reloaded config while keeping live sessions and the generated password.
   *
   * <p>Called on every listener rebuild. When the config still has no accounts the temporary admin
   * is restored from its stored digest, so a reload never rotates the password. When permanent
   * accounts are configured the temporary digest is dropped, so the stale credentials file can be
   * removed by the plugin.
   */
  public void syncAccounts(List<WebApiConfig.WebAccount> configured) {
    boolean wasTemporary = !bootstrapPasswordHash.isEmpty();
    Map<String, WebApiConfig.WebAccount> next = snapshotAccounts(configured);
    if (!next.isEmpty()) {
      accounts = next;
      if (wasTemporary) {
        // Permanent credentials replace a password that was never meant to outlive the session;
        // its full-permission sessions must not survive the switch.
        revokeSessionsOf("admin");
      }
      bootstrapPasswordHash = "";
      return;
    }
    if (!bootstrapPasswordHash.isEmpty()) {
      installBootstrapAccount();
    } else {
      accounts = next;
    }
  }

  private static Map<String, WebApiConfig.WebAccount> snapshotAccounts(
      List<WebApiConfig.WebAccount> configured) {
    if (configured == null || configured.isEmpty()) {
      return Map.of();
    }
    Map<String, WebApiConfig.WebAccount> result = new java.util.LinkedHashMap<>();
    for (WebApiConfig.WebAccount account : configured) {
      if (account != null && account.valid()) {
        result.put(account.username(), account);
      }
    }
    return Map.copyOf(result);
  }

  private void revokeSessionsOf(String username) {
    sessions.values().removeIf(session -> session.username().equals(username));
    streamTokens.values().removeIf(session -> session.username().equals(username));
  }

  /** True while the generated admin account (rather than a configured one) is in use. */
  public boolean temporaryAccount() {
    return !bootstrapPasswordHash.isEmpty();
  }

  private void installBootstrapAccount() {
    accounts =
        Map.of(
            "admin",
            new WebApiConfig.WebAccount(
                "admin", bootstrapPasswordHash, WebApiConfig.BOOTSTRAP_PERMISSIONS));
  }

  public List<String> usernames() {
    return accounts.keySet().stream().sorted().toList();
  }

  /** Applies reloaded login thresholds without discarding live sessions or failure windows. */
  public void syncConfig(WebApiConfig config) {
    this.config = config;
  }

  public LoginResponse login(String username, String password, String remoteKey) {
    long current = now.getAsLong();
    String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);

    if (loginRateLimited(remoteKey, loginWindows, config.loginLimitPerMinute(), current)
        || loginRateLimited(
            normalized, accountLoginWindows, config.loginUserLimitPerMinute(), current)) {
      return LoginResponse.of(LoginResult.RATE_LIMITED);
    }

    // Still consume the per-IP failure window, but never store an unbounded username as a key.
    if (normalized.length() > MAX_USERNAME_LENGTH) {
      markLoginFailure(remoteKey, loginWindows, current);
      return LoginResponse.of(LoginResult.INVALID_CREDENTIALS);
    }

    if (accounts.isEmpty()) {
      return LoginResponse.of(LoginResult.NO_ACCOUNTS);
    }

    WebApiConfig.WebAccount account = accounts.get(normalized);

    String presented = digest(password == null ? "" : password);

    String expected = account == null ? bootstrapPasswordHash : account.passwordHash();

    if (account == null || !constantTimeEquals(expected, presented)) {
      markLoginFailure(remoteKey, loginWindows, current);
      markLoginFailure(normalized, accountLoginWindows, current);
      return LoginResponse.of(LoginResult.INVALID_CREDENTIALS);
    }

    loginWindows.remove(remoteKey);
    accountLoginWindows.remove(normalized);

    String token = newToken();

    long ttl = config.tokenTtlMinutes() * 60_000L;

    sessions.put(
        token,
        new Session(
            idFor(token),
            normalized,
            account.permissions(),
            account.tier(),
            current + ttl));

    return new LoginResponse(LoginResult.OK, token);
  }

  /** Returns the session for a token, or {@code null} when it is unknown or expired. */
  public Session authenticate(String token) {
    if (token == null || token.isBlank()) {
      return null;
    }
    long current = now.getAsLong();
    Session session = sessions.get(token.trim());
    if (session == null) {
      return null;
    }
    if (!session.alive(current)) {
      sessions.remove(token.trim());
      return null;
    }
    return session;
  }

  /** Applies the per-session request limit. Returns true when the request is allowed. */
  public boolean allowRequest(String token, Session session) {
    long current = now.getAsLong();
    String key = token == null ? "anonymous" : token;
    synchronized (requestWindows) {
      Window window = requestWindows.get(key);
      if (window == null || current >= window.resetAt()) {
        window = new Window(current + 60_000L, 1);
      } else if (window.count() >= config.rateLimitPerMinute()) {
        requestWindows.put(key, window);
        return false;
      } else {
        window = new Window(window.resetAt(), window.count() + 1);
      }
      requestWindows.put(key, window);
    }
    return session != null;
  }

  public void logout(String token) {
    if (token == null) {
      return;
    }
    Session removed = sessions.remove(token.trim());
    requestWindows.remove(token.trim());
    if (removed != null) {
      streamTokens.values().removeIf(stream -> stream.username().equals(removed.username()));
    }
  }

  public void invalidateAll() {
    sessions.clear();
    requestWindows.clear();
    loginWindows.clear();
    accountLoginWindows.clear();
    streamTokens.clear();
  }

  /**
   * Issues a short-lived token that can only be used by {@code /api/events}. EventSource cannot
   * send an Authorization header, so the browser would otherwise have to put the full session
   * token in the URL where proxies and logs can record it.
   */
  public String issueStreamToken(String token) {
    Session session = authenticate(token);
    if (session == null) {
      return null;
    }
    String stream = newToken();
    long ttl = Math.min(120_000L, config.tokenTtlMinutes() * 60_000L);
    streamTokens.put(
        stream,
        new Session(
            idFor(stream),
            session.username(),
            session.permissions(),
            session.tier(),
            now.getAsLong() + ttl));
    return stream;
  }

  /**
   * Non-secret active-session view for the admin console. Tokens, digests and rate-limit windows
   * are never included; {@code id} is a short prefix of the token's SHA-256 digest.
   */
  public List<SessionView> sessionViews(String currentToken) {
    long current = now.getAsLong();
    String currentId = currentToken == null ? "" : idFor(currentToken.trim());
    List<SessionView> views = new ArrayList<>();
    for (Session session : sessions.values()) {
      if (session.alive(current)) {
        views.add(
            new SessionView(
                session.id(),
                session.username(),
                session.permissions(),
                session.tier(),
                session.expiresAt(),
                session.id().equals(currentId)));
      }
    }
    views.sort(
        java.util.Comparator.comparing(SessionView::username)
            .thenComparingLong(SessionView::expiresAt)
            .thenComparing(SessionView::id));
    return views;
  }

  /**
   * Revokes an active session by its non-secret id. Refuses to revoke the caller's own session so
   * an administrator cannot accidentally lock themselves out of the console; use {@code logout}
   * for that. Revoking a session also drops its SSE stream tokens.
   */
  public RevokeResult revokeSession(String id, String currentToken) {
    if (id == null || id.isBlank()) {
      return RevokeResult.NOT_FOUND;
    }
    String target = id.trim();
    String currentId = currentToken == null ? "" : idFor(currentToken.trim());
    if (target.equals(currentId)) {
      return RevokeResult.SELF_DENIED;
    }
    List<String> revokedUsers = new ArrayList<>();
    boolean found = false;
    for (Map.Entry<String, Session> entry : new ArrayList<>(sessions.entrySet())) {
      if (entry.getValue().id().equals(target)) {
        sessions.remove(entry.getKey());
        requestWindows.remove(entry.getKey());
        revokedUsers.add(entry.getValue().username());
        found = true;
      }
    }
    if (!found) {
      return RevokeResult.NOT_FOUND;
    }
    for (String username : revokedUsers) {
      streamTokens.values().removeIf(stream -> stream.username().equals(username));
    }
    return RevokeResult.REVOKED;
  }

  /** Authenticates a stream token. Returns null when it is unknown or expired. */
  public Session authenticateStream(String token) {
    if (token == null || token.isBlank()) {
      return null;
    }
    Session session = streamTokens.get(token.trim());
    if (session == null) {
      return null;
    }
    if (!session.alive(now.getAsLong())) {
      streamTokens.remove(token.trim());
      return null;
    }
    return session;
  }

  private boolean loginRateLimited(
      String key, ConcurrentHashMap<String, Window> windows, int limit, long current) {
    Window window = windows.get(key);
    return window != null && current < window.resetAt() && window.count() >= limit;
  }

  private void markLoginFailure(
      String key, ConcurrentHashMap<String, Window> windows, long current) {
    synchronized (windows) {
      Window window = windows.get(key);
      if (window == null || current >= window.resetAt()) {
        window = new Window(current + 60_000L, 1);
      } else {
        window = new Window(window.resetAt(), window.count() + 1);
      }
      windows.put(key, window);
    }
  }

  private String newToken() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    StringBuilder builder = new StringBuilder(64);
    for (byte value : bytes) {
      builder.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
    }
    return builder.toString();
  }

  /** Short, one-way public identifier derived from a token; never used for authentication. */
  static String idFor(String token) {
    return digest(token == null ? "" : token).substring(0, 12);
  }

  private static String base36(byte[] bytes) {
    StringBuilder builder = new StringBuilder(bytes.length * 2);
    for (byte value : bytes) {
      builder.append(Character.forDigit((value >> 4) & 0xF, 36));
      builder.append(Character.forDigit(value & 0xF, 36));
    }
    return builder.toString();
  }

  static String digest(String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
      StringBuilder builder = new StringBuilder(64);
      for (byte value : bytes) {
        builder.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
      }
      return builder.toString();
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 unavailable", exception);
    }
  }

  private static boolean constantTimeEquals(String left, String right) {
    if (left == null || right == null || left.length() != right.length()) {
      return false;
    }
    int diff = 0;
    for (int index = 0; index < left.length(); index++) {
      diff |= left.charAt(index) ^ right.charAt(index);
    }
    return diff == 0;
  }

  /** Removes expired state. Called at most once a minute by the API server. */
  void prune() {
    long current = now.getAsLong();
    for (Map.Entry<String, Session> entry : new ArrayList<>(sessions.entrySet())) {
      if (!entry.getValue().alive(current)) {
        sessions.remove(entry.getKey());
      }
    }
    for (Map.Entry<String, Window> entry : new ArrayList<>(requestWindows.entrySet())) {
      if (current >= entry.getValue().resetAt()) {
        requestWindows.remove(entry.getKey());
      }
    }
    for (Map.Entry<String, Window> entry : new ArrayList<>(loginWindows.entrySet())) {
      if (current >= entry.getValue().resetAt()) {
        loginWindows.remove(entry.getKey());
      }
    }
    for (Map.Entry<String, Window> entry : new ArrayList<>(accountLoginWindows.entrySet())) {
      if (current >= entry.getValue().resetAt()) {
        accountLoginWindows.remove(entry.getKey());
      }
    }
    for (Map.Entry<String, Session> entry : new ArrayList<>(streamTokens.entrySet())) {
      if (!entry.getValue().alive(current)) {
        streamTokens.remove(entry.getKey());
      }
    }
  }
}
