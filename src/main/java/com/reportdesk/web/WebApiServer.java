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

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.ConfigLabels;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.web.agent.WebAgentBridge;
import com.reportdesk.web.agent.WebAgentClient;
import com.reportdesk.web.agent.WebAgentRuntime;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.HealthMetricsService;
import com.reportdesk.service.MaintenanceService;
import com.reportdesk.storage.AuditQuery;
import com.reportdesk.storage.AuditStorage;
import com.reportdesk.storage.CsvExporter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Built-in HTTP API for the browser admin console.
 *
 * <p>Lifecycle: the server is only created when {@code web-api.enabled} is true. All Bukkit state
 * mutations are dispatched to the main thread and waited on off-thread; storage reads are already
 * future-based. No file IO and no Bukkit API calls happen on the HTTP worker threads except through
 * those wrappers. Disabled means zero threads, zero sockets, zero listeners.
 */
public final class WebApiServer {

  // JavaPlugin#getResource delegates to PluginClassLoader#getResource, whose resource names are
  // class-relative and must NOT start with '/'. A leading slash makes the lookup always return
  // null on a server even though the page is bundled (Class#getResourceAsStream, used by tests,
  // accepts the slash and hid this bug).
  private static final String INDEX_RESOURCE = "web/index.html";

  /**
   * Placeholder served when the bundled page cannot be found. Kept as a constant so the hot-swap
   * path can hand it out without re-encoding it on every request.
   */
  private static final byte[] MISSING_PAGE =
      ("<!DOCTYPE html><html><head><meta charset='utf-8'><title>ReportDesk</title></head>"
          .concat("<body><h1>Web UI missing</h1><p>web/index.html is not bundled.</p></body></html>"))
      .getBytes(StandardCharsets.UTF_8);

  private final ReportDeskPlugin plugin;

  private final WebApiConfig config;

  private final WebAuth auth;

  private final WebSseHub sse;

  /** Immutable console dictionaries, loaded once at start-up from the bundled language files. */
  private final WebI18n i18n = WebI18n.bundled();

  /** Revision-keyed aggregation cache shared by all read endpoints. */
  private final WebAggregates aggregates = new WebAggregates();

  /** Bounded in-memory status history for export and maintenance tasks (roadmap R6). */
  private final WebTaskRegistry tasks;

  /** Optional LLM agent runtime; no HTTP client or threads are created while the agent is off. */
  private final WebAgentClient agentClient;

  private final WebAgentRuntime agentRuntime;

  private final Gson gson = new Gson();

  private final ExecutorService workers;

  /** Socket writes are serialised here so a slow browser can never stall the server main thread. */
  private final ExecutorService sseWrites;

  private final ScheduledExecutorService sweeper;

  private final AtomicBoolean running = new AtomicBoolean(false);

  private HttpServer server;

  private volatile byte[] indexBytes;

  /** Last time the "missing page" warning was logged, to throttle repeated warnings. */
  private volatile long lastMissingWarnAt;

  /** Dedicated HTTP client for the optional server-side Cloudflare Turnstile verify call. */
  private final HttpClient turnstileClient;

  /** Normalized IP literals of reverse proxies whose forwarded headers may be trusted. */
  private volatile Set<String> trustedProxies;

  private final Listener listener = new Listener();

  public WebApiServer(ReportDeskPlugin plugin, WebApiConfig config) {
    this(plugin, config, new WebAuth(config));
  }

  /**
   * Creates a listener around an existing authenticator. Reusing the authenticator when the
   * listener is rebuilt keeps browser sessions and the generated temporary password alive.
   */
  public WebApiServer(ReportDeskPlugin plugin, WebApiConfig config, WebAuth auth) {
    this.plugin = plugin;
    this.config = config;
    this.auth = auth;
    this.tasks = new WebTaskRegistry(config.taskHistoryLimit());
    this.agentClient = config.agent().enabled() ? new WebAgentClient() : null;
    this.agentRuntime =
        new WebAgentRuntime(
            config.agent(),
            agentClient == null
                ? (settings, messages, tools) -> {
                  throw new IllegalStateException("agent_disabled");
                }
                : agentClient,
            System::currentTimeMillis);
    this.trustedProxies = ClientIpResolver.parseTrustedProxies(config.trustedProxyIps(), null);
    this.sse = new WebSseHub(plugin::warning);
    this.turnstileClient =
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    // Each SSE connection occupies its handler thread until the browser disconnects, so the
    // request pool must be able to grow beyond the number of simultaneous streams.
    this.workers =
        Executors.newCachedThreadPool(
            runnable -> {
              Thread thread = new Thread(runnable, "ReportDesk-Web");
              thread.setDaemon(true);
              return thread;
            });
    this.sseWrites =
        Executors.newSingleThreadExecutor(
            runnable -> {
              Thread thread = new Thread(runnable, "ReportDesk-Web-SSE");
              thread.setDaemon(true);
              return thread;
            });
    this.sweeper =
        Executors.newSingleThreadScheduledExecutor(
            runnable -> {
              Thread thread = new Thread(runnable, "ReportDesk-Web-Sweep");
              thread.setDaemon(true);
              return thread;
            });
  }

  /** Starts the HTTP server. Returns the one-time generated password when applicable. */
  public String start() {
    if (!config.enabled() || !running.compareAndSet(false, true)) {
      return null;
    }

    String generatedPassword = null;

    try {
      server = HttpServer.create(new InetSocketAddress(config.bind(), config.port()), 0);
      server.createContext("/", this::serveIndex);
      server.createContext("/api/", this::handleApi);
      server.setExecutor(workers);
      server.start();

      // Generate the temporary password only after the socket is bound, so a port conflict
      // cannot print or persist credentials for a console that never came up.
      generatedPassword = auth.ensureBootstrapAccount();

      Bukkit.getPluginManager().registerEvents(listener, plugin);

      sweeper.scheduleAtFixedRate(
          () -> {
            try {
              auth.prune();
              if (config.agent().enabled()) {
                agentRuntime.prune();
              }
              if (config.sseEnabled()) {
                sseWrites.execute(sse::heartbeat);
              }
            } catch (RuntimeException exception) {
              plugin.warning("[web-api] sweeper: " + exception.getMessage());
            }
          },
          60L,
          60L,
          TimeUnit.SECONDS);

      plugin
          .getLogger()
          .info(
              "[web-api] browser console listening on http://"
                  + config.bind()
                  + ":"
                  + config.port()
                  + " (sse="
                  + config.sseEnabled()
                  + ")");

    } catch (IOException exception) {
      running.set(false);
      plugin.getLogger().warning("[web-api] failed to start: " + exception.getMessage());
      return null;
    }

    return generatedPassword;
  }

  public void stop() {
    if (!running.compareAndSet(true, false)) {
      return;
    }
    // Sessions deliberately survive a listener rebuild: the plugin reuses this authenticator for
    // the new server. They are revoked once, on plugin disable, by ReportDeskPlugin#onDisable.
    sseWrites.shutdownNow();
    sse.close();
    if (agentClient != null) {
      agentClient.shutdown();
    }
    try {
      org.bukkit.event.HandlerList.unregisterAll(listener);
    } catch (RuntimeException ignored) {
      // Server may be shutting down already.
    }
    sweeper.shutdownNow();
    if (server != null) {
      server.stop(0);
      server = null;
    }
    workers.shutdownNow();
  }

  public boolean running() {
    return running.get();
  }

  /** Returns the authenticator shared with the plugin across listener rebuilds. */
  public WebAuth auth() {
    return auth;
  }

  public int clientCount() {
    return sse.size();
  }

  // -------------------------------------------------------------------
  // Static page
  // -------------------------------------------------------------------

  private void serveIndex(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    if (!"/".equals(path) && !"/index.html".equals(path)) {
      send(exchange, 404, "text/plain; charset=utf-8", "Not found");
      return;
    }
    byte[] bytes = indexBytes;
    if (bytes == null) {
      bytes = loadIndex();
      // Cache only a real page. A null result (bundled page not found, or an empty read) is
      // intentionally NOT cached, so the next request re-reads the resource: if the operator drops
      // in a jar that bundles web/index.html while the server is running, the console recovers on
      // the next hit instead of being stuck on the "missing" page until a restart.
      if (bytes != null && bytes.length > 0) {
        indexBytes = bytes;
      }
      if (bytes == null) {
        warnMissingOnce();
        bytes = MISSING_PAGE;
      }
    }
    sendBytes(exchange, 200, "text/html; charset=utf-8", bytes);
  }

  private byte[] loadIndex() {
    try (InputStream stream = plugin.getResource(INDEX_RESOURCE)) {
      if (stream == null) {
        return null;
      }
      return stream.readAllBytes();
    } catch (IOException exception) {
      plugin.warning("[web-api] cannot load bundled page: " + exception.getMessage());
      return null;
    }
  }

  /**
   * Logs the "page not bundled" condition at most once per minute, so a missing page during a
   * hot-swap does not spam the console on every request.
   */
  private void warnMissingOnce() {
    long now = System.currentTimeMillis();
    if (now - lastMissingWarnAt >= 60_000L) {
      lastMissingWarnAt = now;
      plugin.warning(
          "[web-api] web/index.html is not bundled in the loaded jar; showing a placeholder "
              + "until a jar containing the web page is loaded");
    }
  }

  // -------------------------------------------------------------------
  // Routing
  // -------------------------------------------------------------------

  private void handleApi(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);

    try {
      if ("/api/login".equals(path) && "POST".equals(method)) {
        doLogin(exchange);
        return;
      }

      if ("/api/turnstile".equals(path) && "GET".equals(method)) {
        sendJson(
            exchange,
            200,
            Map.of(
                "enabled", config.turnstileEnabled(),
                "siteKey", config.turnstileSiteKey()));
        return;
      }

      if ("/api/health".equals(path) && "GET".equals(method)) {
        sendJson(exchange, 200, Map.of("ok", true, "version", plugin.getDescription().getVersion()));
        return;
      }

      // The language selector must work on the login screen, before a session exists. Both
      // endpoints only expose bundled translation strings and reject codes outside the whitelist.
      if ("/api/i18n/languages".equals(path) && "GET".equals(method)) {
        sendJson(exchange, 200, i18n.languagePayload(plugin.config().language()));
        return;
      }

      if (path.startsWith("/api/i18n/") && "GET".equals(method)) {
        String code = path.substring("/api/i18n/".length());
        if (code.isEmpty() || code.contains("/") || code.contains("\\") || code.contains("..")) {
          sendJson(exchange, 400, Map.of("error", "invalid_language"));
          return;
        }
        sendJson(exchange, 200, i18n.dictionaryPayload(code));
        return;
      }

      String token = header(exchange, "Authorization");
      if (token != null && token.regionMatches(true, 0, "Bearer ", 0, 7)) {
        token = token.substring(7).trim();
      }
      WebAuth.Session session = auth.authenticate(token);

      // EventSource cannot send custom headers, so the browser exchanges its session token for a
      // short-lived, read-only stream token in the query string. The full session token is never
      // placed in a URL where a proxy or access log could record it.
      if (session == null && "/api/events".equals(path)) {
        String streamToken = query(exchange).get("token");
        session = auth.authenticateStream(streamToken);
        if (session != null) {
          token = streamToken;
        }
      }

      if (session == null) {
        sendJson(exchange, 401, Map.of("error", "unauthorized"));
        return;
      }

      if (!auth.allowRequest(token, session)) {
        sendJson(exchange, 429, Map.of("error", "rate_limited"));
        return;
      }

      // Three-tier console gate: caps every mutation before route-level fine-grained checks.
      if (!session.tier().allowsRequest(method, path)) {
        throw new Forbidden();
      }

      route(exchange, path, method, token, session);

    } catch (Forbidden exception) {
      try {
        sendJson(exchange, 403, Map.of("error", "forbidden"));
      } catch (IOException ignored) {
        // Response may already be committed.
      }
    } catch (PayloadTooLarge exception) {
      try {
        sendJson(exchange, 413, Map.of("error", "payload_too_large"));
      } catch (IOException ignored) {
        // Response may already be committed.
      }
    } catch (IllegalArgumentException exception) {
      try {
        sendJson(exchange, 400, Map.of("error", exception.getMessage()));
      } catch (IOException ignored) {
        // Response may already be committed.
      }
    } catch (Throwable exception) {
      plugin.warning("[web-api] request failed: " + exception);
      try {
        sendJson(exchange, 500, Map.of("error", "internal_error"));
      } catch (IOException ignored) {
        // Response may already be committed.
      }
    }
  }

  private void route(
      HttpExchange exchange,
      String path,
      String method,
      String token,
      WebAuth.Session session)
      throws IOException {

    if ("/api/logout".equals(path) && "POST".equals(method)) {
      auth.logout(token);
      sendJson(exchange, 200, Map.of("ok", true));
      return;
    }

    if ("/api/stream-token".equals(path) && "POST".equals(method)) {
      String streamToken = auth.issueStreamToken(token);
      sendJson(exchange, 200, Map.of("token", streamToken == null ? "" : streamToken));
      return;
    }

    if ("/api/me".equals(path) && "GET".equals(method)) {
      sendJson(
          exchange,
          200,
          Map.of(
              "username", session.username(),
              "permissions", session.permissions(),
              "tier", session.tier().id()));
      return;
    }

    if ("/api/metrics".equals(path) && "GET".equals(method)) {
      // Same aggregate semantics and TTL cache as /reports metrics; no extra statistics definition.
      require(session, "admin");
      sendJson(exchange, 200, metrics());
      return;
    }

    if ("/api/sessions".equals(path) && "GET".equals(method)) {
      require(session, "admin");
      sendJson(exchange, 200, Map.of("items", auth.sessionViews(token)));
      return;
    }

    if ("/api/sessions/revoke".equals(path) && "POST".equals(method)) {
      require(session, "admin");
      sendJson(exchange, 200, revokeSession(exchange, token, session));
      return;
    }

    if ("/api/tasks".equals(path) && "GET".equals(method)) {
      sendJson(
          exchange,
          200,
          Map.of("items", tasks.snapshot(session.username(), session.has("admin"))));
      return;
    }

    if ("/api/bootstrap".equals(path) && "GET".equals(method)) {
      sendJson(exchange, 200, bootstrap(session));
      return;
    }

    if ("/api/reports".equals(path) && "GET".equals(method)) {
      sendJson(exchange, 200, reports(exchange, session));
      return;
    }

    if ("/api/snapshot".equals(path) && "GET".equals(method)) {
      List<Map<String, Object>> items = new ArrayList<>();
      for (Report report : plugin.repository().snapshot()) {
        if (items.size() >= config.snapshotLimit()) {
          break;
        }
        items.add(WebDto.report(report));
      }
      sendJson(exchange, 200, Map.of("items", items, "limit", config.snapshotLimit()));
      return;
    }

    if ("/api/reports/bulk-close".equals(path) && "POST".equals(method)) {
      require(session, "close");
      sendJson(exchange, 200, bulkClose(exchange, session));
      return;
    }

    if (path.startsWith("/api/reports/")) {
      reportRoutes(exchange, path, method, session);
      return;
    }

    if ("/api/players".equals(path) && "GET".equals(method)) {
      sendJson(exchange, 200, Map.of("players", players()));
      return;
    }

    if (path.startsWith("/api/watchlist")) {
      watchRoutes(exchange, path, method, session);
      return;
    }

    if ("/api/audit".equals(path) && "GET".equals(method)) {
      // The unified activity log contains player report details and replies and must not be
      // readable by a restricted account that was only granted view/watch permissions.
      require(session, "admin");
      sendJson(exchange, 200, audit(exchange));
      return;
    }

    if (path.startsWith("/api/config")) {
      configRoutes(exchange, path, method, session);
      return;
    }

    if (path.startsWith("/api/maintenance")) {
      maintenanceRoutes(exchange, path, method, session);
      return;
    }

    if (path.startsWith("/api/agent")) {
      agentRoutes(exchange, path, method, session);
      return;
    }

    if ("/api/export".equals(path) && "GET".equals(method)) {
      // Exporting the whole repository exposes report contents and IP hashes, so it is gated by
      // the maintenance permission (the same node the console labels "export / cleanup / backup").
      require(session, "maintenance");
      String taskId = tasks.begin("export.csv", session.username());
      try {
        byte[] payload =
            ("\ufeff" + CsvExporter.toCsv(plugin.repository().snapshot()))
                .getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, 200, "text/csv; charset=utf-8", payload);
        taskSucceeded(taskId, "bytes=" + payload.length);
      } catch (RuntimeException exception) {
        taskFailed(taskId, exception.getMessage());
        throw exception;
      }
      return;
    }

    if ("/api/events".equals(path) && "GET".equals(method)) {
      if (!config.sseEnabled()) {
        sendJson(exchange, 404, Map.of("error", "sse_disabled"));
        return;
      }
      events(exchange, session);
      return;
    }

    sendJson(exchange, 404, Map.of("error", "not_found"));
  }

  private void reportRoutes(
      HttpExchange exchange, String path, String method, WebAuth.Session session)
      throws IOException {
    String rest = path.substring("/api/reports/".length());
    String[] segments = rest.split("/");
    if (segments.length == 0 || segments[0].isBlank()) {
      sendJson(exchange, 404, Map.of("error", "not_found"));
      return;
    }
    Long id = parseLong(segments[0]);
    if (id == null || id <= 0) {
      sendJson(exchange, 400, Map.of("error", "invalid_id"));
      return;
    }
    Optional<Report> found = plugin.repository().get(id);
    if (found.isEmpty()) {
      sendJson(exchange, 404, Map.of("error", "report_not_found"));
      return;
    }
    Report report = found.get();

    if (segments.length == 1 && "GET".equals(method)) {
      Map<String, Object> result = new LinkedHashMap<>(WebDto.report(report));
      if (report.evidence().present() && session.has("evidence")) {
        try {
          Optional<com.reportdesk.core.Evidence> full =
              plugin.storage().loadEvidence(id).get(5, TimeUnit.SECONDS);
          full.ifPresent(evidence -> result.put("evidence", WebDto.evidence(evidence)));
        } catch (Exception exception) {
          plugin.warning("[web-api] evidence read failed: " + exception.getMessage());
        }
      }
      sendJson(exchange, 200, result);
      return;
    }

    if (segments.length == 2 && "full-evidence".equals(segments[1]) && "GET".equals(method)) {
      require(session, "evidence");
      try {
        Optional<com.reportdesk.core.Evidence> full =
            plugin.storage().loadEvidence(id).get(5, TimeUnit.SECONDS);
        if (full.isEmpty()) {
          sendJson(exchange, 404, Map.of("error", "no_evidence"));
        } else {
          sendJson(exchange, 200, WebDto.evidence(full.get()));
        }
      } catch (Exception exception) {
        sendJson(exchange, 500, Map.of("error", "evidence_read_failed"));
      }
      return;
    }

    if (segments.length != 2 || !"POST".equals(method)) {
      sendJson(exchange, 404, Map.of("error", "not_found"));
      return;
    }

    String action = segments[1];
    switch (action) {
      case "claim" -> {
        require(session, "admin");
        sendJson(
            exchange,
            200,
            result(callOnMain(() -> plugin.reportService().claim(currentReport(id), ZERO_UUID, session.username()))));
      }
      case "release" -> {
        require(session, "admin");
        sendJson(
            exchange,
            200,
            result(callOnMain(() -> plugin.reportService().release(currentReport(id), ZERO_UUID, session.username()))));
      }
      case "reopen" -> {
        require(session, "close");
        sendJson(
            exchange,
            200,
            result(callOnMain(() -> plugin.reportService().reopen(currentReport(id), session.username()))));
      }
      case "delete" -> {
        require(session, "delete");
        sendJson(
            exchange,
            200,
            result(callOnMain(() -> plugin.reportService().delete(currentReport(id), session.username()))));
      }
      case "close" -> {
        require(session, "close");
        JsonObject body = body(exchange);
        Verdict verdict = Verdict.parse(string(body, "verdict"));
        String note = string(body, "note");
        if (verdict == null) {
          sendJson(exchange, 400, Map.of("error", "invalid_verdict"));
          return;
        }
        sendJson(
            exchange,
            200,
            result(
                callOnMain(
                    () ->
                        plugin
                            .reportService()
                            .close(currentReport(id), verdict, ZERO_UUID, session.username(), note))));
      }
      case "assign", "transfer" -> {
        require(session, "assign");
        JsonObject body = body(exchange);
        String staffName = string(body, "staff");
        WebReportActions.Assignment assignment = WebReportActions.Assignment.fromAction(action);
        boolean override = session.permissions().contains("close");
        var outcome =
            callOnMain(
                () -> {
                  Player target = staffName.isEmpty() ? null : Bukkit.getPlayerExact(staffName);
                  if (target == null || !target.hasPermission("reportdesk.admin")) {
                    return null;
                  }
                  // A "transfer" hands an already-claimed report to another admin; "assign"
                  // claims an unclaimed one. Keep the mapping in one tested place so the two
                  // service calls can never be swapped again.
                  return assignment == WebReportActions.Assignment.TRANSFER
                      ? plugin
                          .reportService()
                          .transfer(currentReport(id), ZERO_UUID, session.username(), target, override)
                      : plugin.reportService().assign(currentReport(id), ZERO_UUID, session.username(), target);
                });
        if (outcome == null) {
          sendJson(exchange, 400, Map.of("error", "staff_offline"));
          return;
        }
        sendJson(exchange, 200, result(outcome));
      }
      case "note" -> {
        require(session, "admin");
        JsonObject body = body(exchange);
        String text = string(body, "text");
        sendJson(
            exchange,
            200,
            result(callOnMain(() -> plugin.reportService().addNote(currentReport(id), session.username(), text))));
      }
      case "reply" -> {
        require(session, "admin");
        JsonObject body = body(exchange);
        String text = string(body, "text");
        sendJson(
            exchange,
            200,
            result(
                callOnMain(
                    () ->
                        plugin
                            .reportService()
                            .addReply(currentReport(id), ZERO_UUID, session.username(), text, true))));
      }
      default -> sendJson(exchange, 404, Map.of("error", "not_found"));
    }
  }

  private static final UUID ZERO_UUID = new UUID(0L, 0L);

  /**
   * Re-reads a report on the calling thread. Write routes call this from inside {@link
   * #callOnMain(Callable)} so the service always mutates the current state: the snapshot taken by
   * {@link #reportRoutes} on the HTTP worker may be stale by the time the task reaches the server
   * thread, and writing it back would silently undo a concurrent claim/close/reply.
   */
  private Report currentReport(long id) {
    return plugin.repository().get(id).orElse(null);
  }

  private Map<String, Object> result(com.reportdesk.service.ReportService.OpResult outcome) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("success", outcome.success());
    map.put("messageKey", outcome.messageKey());
    map.put("placeholders", outcome.placeholders());
    if (outcome.report() != null) {
      map.put("report", WebDto.report(outcome.report()));
    }
    return map;
  }

  // -------------------------------------------------------------------
  // Login
  // -------------------------------------------------------------------

  private void doLogin(HttpExchange exchange) throws IOException {
    JsonObject body = body(exchange);
    String username = string(body, "username");
    String password = string(body, "password");
    String turnstileToken = string(body, "turnstileToken");
    String remote =
        ClientIpResolver.resolve(
            exchange.getRemoteAddress().getAddress().getHostAddress(),
            header(exchange, "X-Forwarded-For"),
            trustedProxies);

    // Optional Cloudflare Turnstile guard. When enabled, a valid human-proof token is required
    // before credentials are even checked; verification is fail-closed, so any error or a missing
    // secret blocks the login. When disabled (the default) this whole path is skipped and login
    // behaves exactly as before.
    if (config.turnstileEnabled()) {
      if (!verifyTurnstile(turnstileToken, remote)) {
        sendJson(exchange, 403, Map.of("error", "turnstile_required"));
        return;
      }
    }

    WebAuth.LoginResponse outcome = auth.login(username, password, remote);

    switch (outcome.result()) {
      case RATE_LIMITED -> {
        sendJson(exchange, 429, Map.of("error", "rate_limited"));
        return;
      }
      case INVALID_CREDENTIALS, NO_ACCOUNTS -> {
        sendJson(exchange, 401, Map.of("error", "invalid_credentials"));
        return;
      }
      default -> {
        // Successful login carries the issued token.
      }
    }

    String token = outcome.token();
    WebAuth.Session session = auth.authenticate(token);
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("token", token);
    response.put("username", session == null ? username : session.username());
    response.put("permissions", session == null ? Set.of() : session.permissions());
    response.put("tier", session == null ? WebAccessTier.READONLY.id() : session.tier().id());
    sendJson(exchange, 200, response);
  }

  /**
   * Server-side Cloudflare Turnstile verification. Fail-closed: a blank secret, a network error, a
   * non-200 response or a {@code success != true} body all reject the login. Only called when
   * {@code turnstileEnabled} is true.
   */
  private boolean verifyTurnstile(String responseToken, String remoteIp) {
    String secret = config.turnstileSecretKey();
    if (secret.isBlank()) {
      plugin.getLogger().warning("[web-api] turnstile enabled but secret-key is empty; rejecting login");
      return false;
    }
    if (responseToken == null || responseToken.isBlank()) {
      return false;
    }
    try {
      StringBuilder form =
          new StringBuilder("response=").append(encodeForm(responseToken)).append("&secret=").append(encodeForm(secret));
      if (remoteIp != null && !remoteIp.isBlank() && !"0:0:0:0:0:0:0:1".equals(remoteIp) && !"127.0.0.1".equals(remoteIp)) {
        form.append("&remoteip=").append(encodeForm(remoteIp));
      }
      HttpRequest request =
          HttpRequest.newBuilder()
              .uri(URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
              .timeout(Duration.ofSeconds(6))
              .header("Content-Type", "application/x-www-form-urlencoded")
              .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
              .build();
      HttpResponse<String> reply =
          turnstileClient.send(request, HttpResponse.BodyHandlers.ofString());
      if (reply.statusCode() != 200) {
        plugin.getLogger().warning("[web-api] turnstile verify returned HTTP " + reply.statusCode());
        return false;
      }
      JsonObject parsed = JsonParser.parseString(reply.body()).getAsJsonObject();
      return parsed.has("success") && parsed.get("success").getAsBoolean();
    } catch (Exception exception) {
      plugin.getLogger().warning("[web-api] turnstile verify failed: " + exception.getMessage());
      return false;
    }
  }

  /** URL-encodes a single form value without pulling in a URL-encoded-form helper. */
  private static String encodeForm(String value) {
    try {
      return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    } catch (RuntimeException exception) {
      return value == null ? "" : value;
    }
  }

  // -------------------------------------------------------------------
  // Collections
  // -------------------------------------------------------------------

  private Map<String, Object> bootstrap(WebAuth.Session session) {
    PluginConfig config = plugin.config();
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("serverName", config.serverName());
    result.put("version", plugin.getDescription().getVersion());
    result.put("permissions", session.permissions());
    result.put("tier", session.tier().id());
    result.put("sseEnabled", this.config.sseEnabled());
    result.put("pageSize", this.config.pageSize());

    List<Map<String, Object>> categories = new ArrayList<>();
    for (var category : config.categories()) {
      if (!category.enabled()) {
        continue;
      }
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("id", category.id());
      item.put("name", plugin.categoryDisplay(category.id()));
      Map<String, String> names = new LinkedHashMap<>();
      for (WebI18n.Language language : i18n.languages()) {
        names.put(language.code(), plugin.categoryDisplay(category.id(), language.code()));
      }
      item.put("names", names);
      item.put("icon", category.icon());
      item.put("severity", WebDto.priority(category.severity()));
      categories.add(item);
    }
    result.put("categories", categories);

    var messages = plugin.messages();
    // The full config catalog is an admin surface. Restricted accounts only receive the small
    // non-sensitive subset the console needs to render dashboards and dialogs.
    if (session.has("config")) {
      result.put("configKeys", configKeysPayload(config, plugin.configEditor().defaults(), messages));
    } else {
      result.put("publicConfig", publicConfigPayload(config));
    }

    Map<String, Object> sectionLabels = new LinkedHashMap<>();
    Map<String, Object> sectionDescriptions = new LinkedHashMap<>();
    for (String section : ConfigKeys.sections()) {
      sectionLabels.put(section, ConfigLabels.sectionLabel(messages, section));
      sectionDescriptions.put(section, ConfigLabels.sectionDescription(messages, section));
    }
    result.put("configSectionLabels", sectionLabels);
    result.put("configSectionDescriptions", sectionDescriptions);

    Map<String, Object> rules = new LinkedHashMap<>();
    rules.put("retentionDays", config.reports().retentionDays());
    rules.put("maxBackups", config.storage().maxBackups());
    rules.put("bulkMax", config.reports().bulkMax());
    rules.put("noteMaxLength", config.security().noteMaxLength());
    rules.put("replyMaxLength", config.replies().maxLength());
    rules.put("maxNotesPerReport", config.security().maxNotesPerReport());
    rules.put("playerNamePattern", config.security().playerNamePattern());
    rules.put("watchlistMaxTargets", config.notifications().watchlistMaxTargets());
    rules.put("watchlistEnabled", config.notifications().watchlistEnabled());
    rules.put("evidenceEnabled", config.evidence().enabled());
    rules.put("smartPriorityEnabled", config.smartPriority().enabled());
    rules.put("priorityEnabled", config.reports().priority().enabled());
    rules.put("slaUrgent", config.reports().priority().slaUrgentHours());
    rules.put("slaHigh", config.reports().priority().slaHighHours());
    rules.put("slaNormal", config.reports().priority().slaNormalHours());
    rules.put("slaLow", config.reports().priority().slaLowHours());
    result.put("rules", rules);

    result.put("staff", callOnMain(this::onlineStaff));
    result.put("onlinePlayers", callOnMain(() -> Bukkit.getOnlinePlayers().size()));
    return result;
  }

  /** Full config catalog for {@code config}-permission sessions; secret values are masked. */
  static List<Map<String, Object>> configKeysPayload(
      PluginConfig config,
      PluginConfig defaults,
      com.reportdesk.i18n.Messages messages) {

    List<Map<String, Object>> keys = new ArrayList<>();
    for (ConfigKey key : ConfigKeys.all()) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("path", key.path());
      item.put("kind", key.kind().name());
      item.put("suggestions", key.suggestions());
      item.put("value", key.display(key.current(config)));
      item.put("defaultValue", key.display(key.current(defaults)));
      item.put("restartRequired", key.restartRequired());
      item.put("secret", key.secret());
      item.put("label", ConfigLabels.label(messages, key.path()));
      item.put("desc", ConfigLabels.description(messages, key.path()));
      keys.add(item);
    }
    return keys;
  }

  /** Non-sensitive console values exposed to authenticated accounts without {@code config}. */
  static Map<String, Object> publicConfigPayload(PluginConfig config) {

    Map<String, Object> publicConfig = new LinkedHashMap<>();
    for (String path : ConfigKeys.PUBLIC_UI_KEYS) {
      ConfigKeys.find(path)
          .ifPresent(key -> publicConfig.put(path, key.display(key.current(config))));
    }
    return publicConfig;
  }

  /** Audit detail for config edits; secret keys never record their new value. */
  static String configAuditDetail(ConfigKey key, String value) {

    return key.secret() ? key.path() + " = <redacted>" : key.path() + " = " + value;
  }

  private List<Map<String, Object>> onlineStaff() {
    List<Map<String, Object>> staff = new ArrayList<>();
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (player.hasPermission("reportdesk.admin")) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", player.getName());
        item.put("role", player.isOp() ? "超级管理员" : "管理员");
        item.put("online", true);
        staff.add(item);
      }
    }
    staff.sort(Comparator.comparing(value -> String.valueOf(value.get("name"))));
    return staff;
  }

  private Map<String, Object> reports(HttpExchange exchange, WebAuth.Session session) {
    Map<String, String> query = query(exchange);
    ReportFilter filter = filterFrom(query);
    int page = parseInt(query.get("page"), 1);
    int size = parseInt(query.get("size"), config.pageSize());
    size = Math.max(1, Math.min(size, config.pageSize()));

    // "mine" is a web-console concept: a web operator has no game UUID, so claims made from
    // the console are recorded under the claimant's name (WebDto exposes that name as
    // "claimedBy"). Filter by that name before paging, matching the browser's own filter,
    // instead of by a synthetic UUID that can never equal a real claim id.
    List<Report> matches = plugin.repository().filter(filter);
    if ("mine".equals(query.getOrDefault("status", "all"))) {
      matches =
          matches.stream()
              .filter(report -> WebReportActions.isMine(session.username(), report.claimedByName()))
              .toList();
    }
    Page<Report> paged = Page.of(matches, page, size);
    List<Map<String, Object>> items = new ArrayList<>();
    for (Report report : paged.items()) {
      items.add(WebDto.report(report));
    }

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("items", items);
    result.put("page", paged.page());
    result.put("pageSize", paged.pageSize());
    result.put("totalItems", paged.totalItems());
    result.put("totalPages", paged.totalPages());
    WebAggregates.Snapshot agg = aggregateSnapshot();
    result.put("stats", agg.stats());
    result.put("players", playersWithOnline(agg));
    return result;
  }

  private ReportFilter filterFrom(Map<String, String> query) {
    String status = query.getOrDefault("status", "all");
    String category = query.getOrDefault("category", "all");
    String priority = query.getOrDefault("priority", "all");
    String q = query.getOrDefault("q", "");
    String sort = query.getOrDefault("sort", "newest");

    Set<ReportStatus> statuses = Set.of();
    if ("closed".equals(status)) {
      statuses = Set.of(ReportStatus.RESOLVED, ReportStatus.REJECTED, ReportStatus.DUPLICATE, ReportStatus.AUTO_CLOSED);
    } else if ("overdue".equals(status)) {
      statuses = Set.of(ReportStatus.OPEN, ReportStatus.CLAIMED);
    } else {
      ReportStatus parsed = ReportStatus.parse(status.toUpperCase(Locale.ROOT), null);
      if (parsed != null) {
        statuses = Set.of(parsed);
      }
    }

    Set<ReportPriority> priorities = Set.of();
    ReportPriority parsedPriority = null;
    try {
      parsedPriority = ReportPriority.valueOf(priority.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ignored) {
      // "all" and unknown values mean no priority filter.
    }
    if (parsedPriority != null) {
      priorities = Set.of(parsedPriority);
    }

    ReportFilter.SortOrder sortOrder =
        switch (sort) {
          case "oldest" -> ReportFilter.SortOrder.OLDEST;
          case "priority" -> ReportFilter.SortOrder.PRIORITY;
          case "smart" -> ReportFilter.SortOrder.SMART;
          default -> ReportFilter.SortOrder.NEWEST;
        };

    ReportFilter filter =
        new ReportFilter(
            statuses,
            "all".equals(category) ? "" : category,
            q,
            // A web operator has no game UUID; "mine" is applied by claimant name in reports().
            null,
            sortOrder,
            priorities,
            "overdue".equals(status));

    return filter;
  }

  /** Returns the revision-keyed aggregate snapshot for the current repository state. */
  private WebAggregates.Snapshot aggregateSnapshot() {
    return aggregates.get(plugin.repository().revision(), plugin.repository().snapshot());
  }

  private List<Map<String, Object>> players() {
    return playersWithOnline(aggregateSnapshot());
  }

  /**
   * Merges the live online-player set into cached directory rows. Only the Bukkit player list is
   * read on the server thread; the report aggregation stays on the HTTP worker.
   */
  private List<Map<String, Object>> playersWithOnline(WebAggregates.Snapshot agg) {
    List<Map<String, Object>> result = new ArrayList<>(agg.players().size());
    for (Map<String, Object> cached : agg.players()) {
      result.add(new LinkedHashMap<>(cached));
    }
    Set<String> online = callOnMain(this::onlineNamesLower);
    for (Map<String, Object> row : result) {
      String name = String.valueOf(row.get("name"));
      row.put("online", online.contains(name.toLowerCase(Locale.ROOT)));
    }
    return result;
  }

  private Set<String> onlineNamesLower() {
    Set<String> online = new java.util.HashSet<>();
    for (Player player : Bukkit.getOnlinePlayers()) {
      online.add(player.getName().toLowerCase(Locale.ROOT));
    }
    return online;
  }

  // -------------------------------------------------------------------
  // Watchlist
  // -------------------------------------------------------------------

  private void watchRoutes(
      HttpExchange exchange, String path, String method, WebAuth.Session session)
      throws IOException {
    require(session, "watch");
    UUID staffId = webStaffId(session.username());

    if ("/api/watchlist".equals(path) && "GET".equals(method)) {
      List<Map<String, Object>> rows = new ArrayList<>();
      WebAggregates.Snapshot agg = aggregateSnapshot();
      for (var entry : plugin.watchlist().watchedBy(staffId)) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("target", entry.targetName());
        row.put("at", entry.createdAt());
        WebAggregates.TargetSummary summary =
            agg.targets().get(entry.targetName().toLowerCase(Locale.ROOT));
        row.put("count", summary == null ? 0 : summary.total());
        row.put("open", summary == null ? 0 : summary.open());
        row.put("last", summary == null ? 0L : summary.lastCreatedAt());
        rows.add(row);
      }
      sendJson(exchange, 200, Map.of("items", rows));
      return;
    }

    if ("/api/watchlist".equals(path) && "POST".equals(method)) {
      JsonObject body = body(exchange);
      String target = string(body, "target");
      var validation = plugin.validator().validatePlayerName(target);
      if (!validation.valid() || target.isBlank()) {
        sendJson(exchange, 400, Map.of("error", "invalid_player_name"));
        return;
      }
      var outcome = plugin.watchlist().toggle(staffId, target);
      Map<String, Object> response = new LinkedHashMap<>();
      response.put("result", outcome.name());
      response.put("ok", outcome == com.reportdesk.service.WatchlistService.ToggleResult.ADDED
          || outcome == com.reportdesk.service.WatchlistService.ToggleResult.REMOVED);
      plugin.logWeb("WEB_WATCH", session.username(), 0L, outcome + " " + target);
      broadcast("watchlist", "{}");
      sendJson(exchange, 200, response);
      return;
    }

    if (path.startsWith("/api/watchlist/") && "DELETE".equals(method)) {
      String target = path.substring("/api/watchlist/".length());
      var outcome = plugin.watchlist().remove(staffId, target);
      plugin.logWeb("WEB_UNWATCH", session.username(), 0L, outcome + " " + target);
      broadcast("watchlist", "{}");
      sendJson(exchange, 200, Map.of("result", outcome.name()));
      return;
    }

    sendJson(exchange, 404, Map.of("error", "not_found"));
  }

  private UUID webStaffId(String username) {
    return UUID.nameUUIDFromBytes(("web:" + username).getBytes(StandardCharsets.UTF_8));
  }

  // -------------------------------------------------------------------
  // Audit
  // -------------------------------------------------------------------

  /**
   * Operational health view for the console. Reuses {@link HealthMetricsService#snapshot()} and
   * therefore the same 24-hour window, overdue SLA definition, TTL cache and directory sizes as
   * {@code /reports metrics}. Aggregation never runs on the HTTP worker or the server main thread.
   */
  private Map<String, Object> metrics() {
    HealthMetricsService.Snapshot snapshot;
    try {
      snapshot = plugin.healthMetrics().snapshot().get(10, TimeUnit.SECONDS);
    } catch (Exception exception) {
      return Map.of("error", "metrics_unavailable");
    }
    if (snapshot == null) {
      return Map.of("error", "metrics_unavailable");
    }
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("createdLast24h", snapshot.createdLast24h());
    result.put("closedLast24h", snapshot.closedLast24h());
    result.put("open", snapshot.open());
    result.put("overdue", snapshot.overdue());
    result.put("watchedTargets", snapshot.watchedTargets());
    result.put("storageBytes", snapshot.storageBytes());
    result.put("backupBytes", snapshot.backupBytes());
    result.put("auditBytes", snapshot.auditBytes());
    result.put("auditLines", snapshot.auditLines());
    result.put("computedAt", snapshot.computedAt());
    result.put(
        "cached",
        plugin.healthMetrics().cacheFresh(System.currentTimeMillis()));
    return result;
  }

  private Map<String, Object> revokeSession(
      HttpExchange exchange, String token, WebAuth.Session session) throws IOException {
    JsonObject body = body(exchange);
    WebAuth.RevokeResult result = auth.revokeSession(string(body, "id"), token);
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("ok", result == WebAuth.RevokeResult.REVOKED);
    response.put("status", result.name());
    if (result == WebAuth.RevokeResult.REVOKED) {
      plugin.logWeb("WEB_SESSION_REVOKE", session.username(), 0L, string(body, "id"));
    }
    return response;
  }

  private Map<String, Object> audit(HttpExchange exchange) {
    Map<String, String> query = query(exchange);
    int page = parseInt(query.get("page"), 1);
    AuditQuery filter = auditQuery(query);
    int size = config.pageSize();

    AuditStorage.AuditResult result;
    try {
      result = plugin.auditStorage().query(filter, page, size).get(5, TimeUnit.SECONDS);
    } catch (Exception exception) {
      result = new AuditStorage.AuditResult(List.of(), 1, 1, 0);
    }

    List<Map<String, Object>> rows = new ArrayList<>();
    Set<String> actions = new java.util.LinkedHashSet<>();
    for (String line : result.lines()) {
      AuditEntry entry = AuditEntry.fromLine(line);
      if (entry == null) {
        continue;
      }
      actions.add(entry.action());
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("at", entry.timestamp());
      row.put("actor", entry.actorName());
      row.put("actorId", entry.actorId().toString());
      row.put("actorType", entry.actorType().name());
      row.put("action", entry.action());
      row.put("reportId", entry.reportId() <= 0 ? 0L : entry.reportId());
      row.put("detail", entry.detail());
      rows.add(row);
    }

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("items", rows);
    response.put("page", result.page());
    response.put("totalPages", result.totalPages());
    response.put("totalItems", result.totalItems());
    response.put("actions", actions.stream().sorted().toList());
    return response;
  }

  /** Parses multi-dimensional audit filters; invalid time bounds are ignored rather than throwing. */
  static AuditQuery auditQuery(Map<String, String> query) {
    String rawType = query.get("type");
    AuditEntry.ActorType type =
        rawType == null || rawType.isBlank() || "all".equalsIgnoreCase(rawType)
            ? null
            : AuditEntry.parseType(rawType);
    if (type == AuditEntry.ActorType.UNKNOWN) {
      type = null;
    }
    String action = query.get("action");
    if (action != null && "all".equalsIgnoreCase(action.trim())) {
      action = "";
    }
    return new AuditQuery(
        type,
        query.getOrDefault("actor", ""),
        action == null ? "" : action,
        query.getOrDefault("q", ""),
        parseTimeBound(query.get("from")),
        parseTimeBound(query.get("to")));
  }

  /** Accepts epoch milliseconds or an ISO-8601 instant; invalid or non-positive values mean unset. */
  static long parseTimeBound(String value) {
    if (value == null || value.isBlank()) {
      return 0L;
    }
    try {
      return Math.max(0L, Long.parseLong(value.trim()));
    } catch (NumberFormatException ignored) {
      try {
        return Math.max(0L, java.time.Instant.parse(value.trim()).toEpochMilli());
      } catch (RuntimeException invalid) {
        return 0L;
      }
    }
  }

  // -------------------------------------------------------------------
  // Config
  // -------------------------------------------------------------------

  private void configRoutes(
      HttpExchange exchange, String path, String method, WebAuth.Session session)
      throws IOException {
    if ("/api/config".equals(path) && "GET".equals(method)) {
      require(session, "config");
      sendJson(
          exchange,
          200,
          Map.of(
              "keys",
              configKeysPayload(
                  plugin.config(), plugin.configEditor().defaults(), plugin.messages())));
      return;
    }

    if ("/api/config/set".equals(path) && "POST".equals(method)) {
      require(session, "config");
      JsonObject body = body(exchange);
      String keyPath = string(body, "path");
      String value = string(body, "value");
      Optional<ConfigKey> key = ConfigKeys.find(keyPath);
      if (key.isEmpty()) {
        sendJson(exchange, 400, Map.of("error", "unknown_key"));
        return;
      }
      if (key.get().secret() && ConfigKey.isMask(value)) {
        sendJson(exchange, 400, Map.of("error", "masked_value"));
        return;
      }
      CompletableFuture<ConfigEditService.Result> pending =
          plugin.configEditor().set(key.get(), value);
      ConfigEditService.Result result;
      try {
        result = pending.get(10, TimeUnit.SECONDS);
      } catch (Exception exception) {
        sendJson(exchange, 500, Map.of("error", "write_failed"));
        return;
      }
      Map<String, Object> response = new LinkedHashMap<>();
      response.put("ok", result.ok());
      response.put("status", result.status().name());
      response.put("reason", result.reason());
      if (result.ok()) {
        plugin.logWeb("WEB_CONFIG_SET", session.username(), 0L, configAuditDetail(key.get(), value));
        broadcast("config", "{}");
      }
      sendJson(exchange, 200, response);
      return;
    }

    if ("/api/config/reload".equals(path) && "POST".equals(method)) {
      require(session, "config");
      String taskId = tasks.begin("config.reload", session.username());
      try {
        runOnMain(plugin::reloadAll);
        plugin.logWeb("WEB_RELOAD", session.username(), 0L, "");
        broadcast("config", "{}");
        taskSucceeded(taskId, "reloaded");
        sendJson(exchange, 200, Map.of("ok", true));
      } catch (RuntimeException exception) {
        taskFailed(taskId, exception.getMessage());
        sendJson(exchange, 500, Map.of("error", "reload_failed"));
      }
      return;
    }

    if ("/api/config/backups".equals(path) && "GET".equals(method)) {
      require(session, "config");
      List<String> backups;
      try {
        backups = plugin.storage().listConfigBackups().get(10, TimeUnit.SECONDS);
      } catch (Exception exception) {
        sendJson(exchange, 500, Map.of("error", "backup_list_failed"));
        return;
      }
      sendJson(exchange, 200, Map.of("backups", backups));
      return;
    }

    if ("/api/config/restore".equals(path) && "POST".equals(method)) {
      require(session, "config");
      JsonObject body = body(exchange);
      String name = string(body, "name");
      boolean confirm =
          body.has("confirm")
              && body.get("confirm").isJsonPrimitive()
              && body.get("confirm").getAsBoolean();
      // The dry-run (confirm=false) is a preflight check, not a task; only confirmed restores
      // create a status entry so the task list never fills with confirmation probes.
      String taskId = confirm ? tasks.begin("config.restore", session.username()) : null;
      ConfigEditService.Result result;
      try {
        result = plugin.configEditor().restore(name, confirm).get(20, TimeUnit.SECONDS);
      } catch (Exception exception) {
        if (taskId != null) {
          taskFailed(taskId, exception.getMessage());
        }
        sendJson(exchange, 500, Map.of("error", "restore_failed"));
        return;
      }
      Map<String, Object> response = new LinkedHashMap<>();
      response.put("ok", result.ok());
      response.put("status", result.status().name());
      response.put("reason", result.reason());
      response.put("restored", result.ok() ? result.newValue() : "");
      if (result.ok()) {
        plugin.logWeb("WEB_CONFIG_RESTORE", session.username(), 0L, result.newValue());
        broadcast("config", "{}");
        if (taskId != null) {
          taskSucceeded(taskId, result.newValue());
        }
      } else if (taskId != null) {
        taskFailed(taskId, result.status().name());
      }
      sendJson(exchange, 200, response);
      return;
    }

    sendJson(exchange, 404, Map.of("error", "not_found"));
  }

  // -------------------------------------------------------------------
  // Maintenance
  // -------------------------------------------------------------------

  private void maintenanceRoutes(
      HttpExchange exchange, String path, String method, WebAuth.Session session)
      throws IOException {
    if (!"POST".equals(method)) {
      sendJson(exchange, 404, Map.of("error", "not_found"));
      return;
    }
    require(session, "maintenance");

    if ("/api/maintenance/purge".equals(path)) {
      JsonObject body = body(exchange);
      int days = body.has("days") && body.get("days").isJsonPrimitive()
          ? body.get("days").getAsInt()
          : plugin.config().reports().retentionDays();
      String taskId = tasks.begin("maintenance.purge", session.username());
      // The purge runs fully asynchronous: the repository mutations are thread-safe and the
      // file work happens on the storage executors. Waiting on the future from this HTTP
      // worker (never from the main thread) keeps the server thread free of blocking IO.
      int purged;
      try {
        var outcome =
            plugin.maintenance().purgeOlderThan(Math.max(0, days)).get(30, TimeUnit.SECONDS);
        purged = outcome.purgedReports();
      } catch (Exception exception) {
        plugin.warning("[web-api] purge failed: " + exception.getMessage());
        taskFailed(taskId, exception.getMessage());
        sendJson(exchange, 500, Map.of("error", "purge_failed"));
        return;
      }
      plugin.logWeb("WEB_PURGE", session.username(), 0L, "days=" + days + " removed=" + purged);
      taskSucceeded(taskId, "days=" + days + " removed=" + purged);
      broadcast("reports", "{}");
      sendJson(exchange, 200, Map.of("purged", purged));
      return;
    }

    if ("/api/maintenance/backup".equals(path)) {
      String taskId = tasks.begin("maintenance.backup", session.username());
      try {
        runOnMain(
            () -> {
              plugin.reportService().flush();
              plugin.logWeb("WEB_BACKUP", session.username(), 0L, "");
            });
        taskSucceeded(taskId, "flush queued");
      } catch (RuntimeException exception) {
        taskFailed(taskId, exception.getMessage());
        throw exception;
      }
      sendJson(exchange, 200, Map.of("ok", true));
      return;
    }

    if ("/api/maintenance/clear-closed".equals(path)) {
      JsonObject body = body(exchange);
      boolean confirm = body.has("confirm") && body.get("confirm").getAsBoolean();
      if (!confirm) {
        sendJson(exchange, 400, Map.of("error", "confirm_required"));
        return;
      }
      String taskId = tasks.begin("maintenance.clear-closed", session.username());
      int removed;
      try {
        removed = callOnMain(() -> clearReports(true, session.username()));
      } catch (RuntimeException exception) {
        taskFailed(taskId, exception.getMessage());
        throw exception;
      }
      taskSucceeded(taskId, "removed=" + removed);
      broadcast("reports", "{}");
      sendJson(exchange, 200, Map.of("removed", removed));
      return;
    }

    if ("/api/maintenance/clear-all".equals(path)) {
      JsonObject body = body(exchange);
      boolean confirm = body.has("confirm") && body.get("confirm").getAsBoolean();
      if (!confirm) {
        sendJson(exchange, 400, Map.of("error", "confirm_required"));
        return;
      }
      String taskId = tasks.begin("maintenance.clear-all", session.username());
      int removed;
      try {
        removed = callOnMain(() -> clearReports(false, session.username()));
      } catch (RuntimeException exception) {
        taskFailed(taskId, exception.getMessage());
        throw exception;
      }
      taskSucceeded(taskId, "removed=" + removed);
      broadcast("reports", "{}");
      sendJson(exchange, 200, Map.of("removed", removed));
      return;
    }

    sendJson(exchange, 404, Map.of("error", "not_found"));
  }

  /** Shared destructive sweep, always executed on the server thread. */
  private int clearReports(boolean terminalOnly, String actor) {
    int removed = 0;
    for (Report report : new ArrayList<>(plugin.repository().snapshot())) {
      if (terminalOnly && !report.isTerminal()) {
        continue;
      }
      plugin.repository().remove(report.id());
      plugin.persistDelete(report.id());
      plugin.storage().deleteEvidence(report.id());
      removed++;
    }
    plugin.logWeb(
        terminalOnly ? "WEB_CLEAR_CLOSED" : "WEB_CLEAR_ALL", actor, 0L, "removed=" + removed);
    return removed;
  }

  private Map<String, Object> bulkClose(HttpExchange exchange, WebAuth.Session session)
      throws IOException {
    JsonObject body = body(exchange);
    Verdict verdict = Verdict.parse(string(body, "verdict"));
    if (verdict == null) {
      return Map.of("success", false, "error", "invalid_verdict");
    }
    List<Long> ids = new ArrayList<>();
    if (body.has("ids") && body.get("ids").isJsonArray()) {
      for (var element : body.getAsJsonArray("ids")) {
        Long id = parseLong(element.getAsString());
        if (id != null) {
          ids.add(id);
        }
      }
    }
    if (ids.isEmpty()) {
      return Map.of("success", false, "error", "empty_selection");
    }
    String note = string(body, "note");
    var outcome =
        callOnMain(
            () -> plugin.reportService().bulkClose(ids, verdict, ZERO_UUID, session.username(), note));
    broadcast("reports", "{}");
    return result(outcome);
  }

  // -------------------------------------------------------------------
  // LLM Agent (enhancement layer, disabled by default)
  // -------------------------------------------------------------------

  private void agentRoutes(
      HttpExchange exchange, String path, String method, WebAuth.Session session)
      throws IOException {
    // Single switch check on the disabled path: no config reads, no state work, no async tasks.
    if (!config.agent().enabled()) {
      sendJson(exchange, 404, Map.of("error", "agent_disabled"));
      return;
    }
    require(session, "admin");
    WebAgentBridge bridge = new AgentBridge(session);
    try {
      if ("/api/agent".equals(path) && "GET".equals(method)) {
        sendJson(exchange, 200, agentRuntime.status(bridge));
        return;
      }
      if ("/api/agent/chat".equals(path) && "POST".equals(method)) {
        JsonObject body = body(exchange);
        boolean reset = body.has("reset") && body.get("reset").isJsonPrimitive() && body.get("reset").getAsBoolean();
        if (reset) {
          agentRuntime.reset(bridge);
        }
        String message = string(body, "message");
        sendJson(
            exchange,
            200,
            (message.startsWith("/")
                    ? agentRuntime.command(bridge, message)
                    : agentRuntime.chat(bridge, message))
                .payload());
        return;
      }
      if ("/api/agent/command".equals(path) && "POST".equals(method)) {
        JsonObject body = body(exchange);
        sendJson(exchange, 200, agentRuntime.command(bridge, string(body, "command")).payload());
        return;
      }
      if ("/api/agent/confirm".equals(path) && "POST".equals(method)) {
        JsonObject body = body(exchange);
        boolean approved =
            body.has("confirm")
                && body.get("confirm").isJsonPrimitive()
                && body.get("confirm").getAsBoolean();
        sendJson(
            exchange,
            200,
            agentRuntime.confirm(bridge, string(body, "confirmId"), approved).payload());
        return;
      }
      if ("/api/agent/undo".equals(path) && "POST".equals(method)) {
        JsonObject body = body(exchange);
        sendJson(exchange, 200, agentRuntime.undo(bridge, string(body, "undoId")).payload());
        return;
      }
      if ("/api/agent/reset".equals(path) && "POST".equals(method)) {
        sendJson(exchange, 200, agentRuntime.reset(bridge).payload());
        return;
      }
      sendJson(exchange, 404, Map.of("error", "not_found"));
    } catch (WebAgentRuntime.RateLimitedException limited) {
      sendJson(exchange, 429, Map.of("error", "agent_rate_limited"));
    } catch (WebAgentBridge.ForbiddenException forbidden) {
      sendJson(exchange, 403, Map.of("error", "forbidden"));
    } catch (IllegalArgumentException invalid) {
      sendJson(exchange, 400, Map.of("error", invalid.getMessage()));
    } catch (IllegalStateException disabled) {
      sendJson(exchange, 404, Map.of("error", "agent_disabled"));
    }
  }

  /** Session-bound agent facade reusing the HTTP server's main-thread dispatch and audit path. */
  private final class AgentBridge implements WebAgentBridge {
    private final WebAuth.Session session;

    private AgentBridge(WebAuth.Session session) {
      this.session = session;
    }

    @Override
    public WebAccessTier tier() {
      return session.tier();
    }

    @Override
    public boolean has(String permission) {
      return session.has(permission);
    }

    @Override
    public void require(String permission) {
      if (!session.has(permission)) {
        throw new WebAgentBridge.ForbiddenException(permission);
      }
    }

    @Override
    public <T> T onMain(Callable<T> task) {
      return callOnMain(task);
    }

    @Override
    public ReportRepository repository() {
      return plugin.repository();
    }

    @Override
    public PluginConfig config() {
      return plugin.config();
    }

    @Override
    public com.reportdesk.service.ReportService reportService() {
      return plugin.reportService();
    }

    @Override
    public ConfigEditService configEditor() {
      return plugin.configEditor();
    }

    @Override
    public com.reportdesk.service.WatchlistService watchlist() {
      return plugin.watchlist();
    }

    @Override
    public MaintenanceService maintenance() {
      return plugin.maintenance();
    }

    @Override
    public void reloadConfig() {
      runOnMain(plugin::reloadAll);
    }

    @Override
    public CompletableFuture<ConfigEditService.Result> setConfig(ConfigKey key, String value) {
      return plugin.configEditor().set(key, value);
    }

    @Override
    public CompletableFuture<MaintenanceService.MaintenanceResult> purgeOlderThan(int days) {
      return plugin.maintenance().purgeOlderThan(days);
    }

    @Override
    public void flush() {
      runOnMain(plugin.reportService()::flush);
    }

    @Override
    public HealthMetricsService healthMetrics() {
      return plugin.healthMetrics();
    }

    @Override
    public AuditStorage auditStorage() {
      return plugin.auditStorage();
    }

    @Override
    public int pageSize() {
      return config.pageSize();
    }

    @Override
    public int snapshotLimit() {
      return config.snapshotLimit();
    }

    @Override
    public UUID staffId() {
      return webStaffId(session.username());
    }

    @Override
    public String actor() {
      return session.username();
    }

    @Override
    public void audit(String action, String detail) {
      plugin.logWeb(action, session.username(), 0L, detail);
    }

    @Override
    public void broadcast(String event) {
      WebApiServer.this.broadcast(event, "{}");
    }

    @Override
    public Set<String> onlineNames() {
      return callOnMain(WebApiServer.this::onlineNamesLower);
    }

    @Override
    public List<String> onlineStaff() {
      return callOnMain(
          () -> {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
              if (player.hasPermission("reportdesk.admin")) {
                names.add(player.getName());
              }
            }
            names.sort(String.CASE_INSENSITIVE_ORDER);
            return names;
          });
    }

    @Override
    public boolean validPlayerName(String name) {
      return plugin.validator().validatePlayerName(name).valid();
    }

    @Override
    public String categoryDisplay(String id) {
      return plugin.categoryDisplay(id);
    }
  }

  // -------------------------------------------------------------------
  // SSE
  // -------------------------------------------------------------------

  private void events(HttpExchange exchange, WebAuth.Session session) throws IOException {
    if (sse.size() >= config.maxSseClients()) {
      sendJson(exchange, 503, Map.of("error", "too_many_streams"));
      return;
    }

    exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
    exchange.getResponseHeaders().set("Cache-Control", "no-cache");
    exchange.getResponseHeaders().set("Connection", "keep-alive");
    exchange.sendResponseHeaders(200, 0);

    Object client = sse.add(exchange, session.permissions(), config.maxSseClients());
    if (client == null) {
      // Another connection won the last slot between the check and the add.
      exchange.close();
      return;
    }
    try {
      // Keep the handler alive until the client disconnects or the server stops.
      while (running.get()) {
        Thread.sleep(1000L);
        if (!sse.contains(client)) {
          break;
        }
      }
    } catch (InterruptedException ignored) {
      Thread.currentThread().interrupt();
    } finally {
      sse.remove(client);
      client = null;
    }
  }

  private void broadcast(String event, String data) {
    if (config.sseEnabled()) {
      sseWrites.execute(() -> sse.broadcast(event, data));
    }
  }

  /** Runs Bukkit-dependent work on the server thread and returns its result to the HTTP worker. */
  private <T> T callOnMain(Callable<T> task) {
    if (Bukkit.isPrimaryThread()) {
      try {
        return task.call();
      } catch (RuntimeException exception) {
        throw exception;
      } catch (Exception exception) {
        throw new IllegalStateException("main-thread task failed", exception);
      }
    }

    FutureTask<T> future = new FutureTask<>(task);
    plugin.taskScheduler().mainTask(future);
    try {
      return future.get(15L, TimeUnit.SECONDS);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while waiting for server thread", exception);
    } catch (ExecutionException exception) {
      Throwable cause = exception.getCause();
      if (cause instanceof RuntimeException runtime) {
        throw runtime;
      }
      throw new IllegalStateException("main-thread task failed", cause);
    } catch (TimeoutException exception) {
      throw new IllegalStateException("server thread did not respond in time");
    }
  }

  private void runOnMain(Runnable task) {
    callOnMain(
        () -> {
          task.run();
          return null;
        });
  }

  private void taskSucceeded(String id, String message) {
    tasks.succeed(id, message);
    broadcast("tasks", "{}");
  }

  private void taskFailed(String id, String message) {
    tasks.fail(id, message);
    broadcast("tasks", "{}");
  }

  // Broadcasting from the main thread is safe: the hub only writes to socket streams and never
  // touches Bukkit state. It is called from the event listener below.
  private final class Listener implements org.bukkit.event.Listener {

    @org.bukkit.event.EventHandler
    public void onSubmitted(com.reportdesk.event.ReportSubmittedEvent event) {
      if (!config.sseEnabled()) {
        return;
      }
      broadcast("reports", "{}");
    }

    @org.bukkit.event.EventHandler
    public void onStatus(com.reportdesk.event.ReportStatusChangedEvent event) {
      if (!config.sseEnabled()) {
        return;
      }
      broadcast("reports", "{}");
    }

    @org.bukkit.event.EventHandler
    public void onClosed(com.reportdesk.event.ReportClosedEvent event) {
      if (!config.sseEnabled()) {
        return;
      }
      broadcast("reports", "{}");
    }
  }

  // -------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------

  private void require(WebAuth.Session session, String permission) throws IOException {
    if (!session.has(permission)) {
      throw new Forbidden();
    }
  }

  private static final class Forbidden extends RuntimeException {}

  static final class PayloadTooLarge extends RuntimeException {}

  private JsonObject body(HttpExchange exchange) throws IOException {
    byte[] bytes = readLimited(exchange.getRequestBody(), config.maxBodyBytes());
    if (bytes.length == 0) {
      return new JsonObject();
    }
    try {
      return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    } catch (RuntimeException exception) {
      throw new IllegalArgumentException("invalid JSON body");
    }
  }

  /**
   * Reads at most {@code limit} bytes, then probes one more byte so an oversized body is rejected
   * without ever buffering it. Unlike {@code readAllBytes} this cannot be used to exhaust heap with
   * a single unauthenticated request.
   */
  static byte[] readLimited(InputStream stream, int limit) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(limit, 8192));
    byte[] buffer = new byte[8192];
    int total = 0;
    while (total <= limit) {
      int read = stream.read(buffer, 0, Math.min(buffer.length, limit - total + 1));
      if (read < 0) {
        break;
      }
      out.write(buffer, 0, read);
      total += read;
    }
    if (total > limit) {
      throw new PayloadTooLarge();
    }
    return out.toByteArray();
  }

  private static String string(JsonObject body, String key) {
    if (body == null || !body.has(key) || body.get(key).isJsonNull()) {
      return "";
    }
    return body.get(key).getAsString();
  }

  private static Map<String, String> query(HttpExchange exchange) {
    Map<String, String> result = new LinkedHashMap<>();
    String raw = exchange.getRequestURI().getRawQuery();
    if (raw == null || raw.isBlank()) {
      return result;
    }
    for (String pair : raw.split("&")) {
      int index = pair.indexOf('=');
      if (index <= 0) {
        continue;
      }
      String key = java.net.URLDecoder.decode(pair.substring(0, index), StandardCharsets.UTF_8);
      String value = java.net.URLDecoder.decode(pair.substring(index + 1), StandardCharsets.UTF_8);
      result.put(key, value);
    }
    return result;
  }

  private static String header(HttpExchange exchange, String name) {
    List<String> values = exchange.getRequestHeaders().get(name);
    return values == null || values.isEmpty() ? null : values.get(0);
  }

  private static Long parseLong(String value) {
    try {
      return Long.parseLong(value.trim());
    } catch (RuntimeException exception) {
      return null;
    }
  }

  private static int parseInt(String value, int fallback) {
    if (value == null) {
      return fallback;
    }
    try {
      return Integer.parseInt(value.trim());
    } catch (RuntimeException exception) {
      return fallback;
    }
  }

  private void sendJson(HttpExchange exchange, int status, Object value) throws IOException {
    String json = gson.toJson(value);
    sendBytes(exchange, status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
  }

  private String contentSecurityPolicy() {
    String scriptSrc = "script-src 'unsafe-inline' 'self'";
    String connectSrc = "connect-src 'self'";
    String frameSrc = "";
    if (config.turnstileEnabled()) {
      // The Cloudflare Turnstile widget loads its script, makes verify calls, and embeds an
      // iframe; allow that origin on script-src / connect-src / frame-src only while the guard
      // is on.
      scriptSrc = "script-src 'unsafe-inline' 'self' https://challenges.cloudflare.com";
      connectSrc = "connect-src 'self' https://challenges.cloudflare.com";
      frameSrc = "frame-src https://challenges.cloudflare.com; ";
    }
    return "default-src 'self'; "
        + scriptSrc
        + "; style-src 'unsafe-inline' 'self'; "
        + "img-src 'self' data:; "
        + connectSrc
        + "; "
        + frameSrc
        + "frame-ancestors 'none'";
  }

  private void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes)
      throws IOException {
    exchange.getResponseHeaders().set("Content-Type", contentType);
    exchange.getResponseHeaders().set("Cache-Control", "no-store");
    exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
    exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
    exchange.getResponseHeaders().set("Content-Security-Policy", contentSecurityPolicy());
    exchange.sendResponseHeaders(status, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  private void send(HttpExchange exchange, int status, String contentType, String message)
      throws IOException {
    sendBytes(exchange, status, contentType, message.getBytes(StandardCharsets.UTF_8));
  }
}
