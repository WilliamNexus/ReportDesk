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

package com.reportdesk.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.util.VersionComparator;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Startup update check.
 *
 * <p>On every server start the plugin performs exactly one small GET against the configured
 * endpoint on a background thread, reads the version it advertises and compares it with the
 * running build. Nothing is downloaded, installed or executed: the result only drives a console
 * notice, an optional one-time chat notice for administrators, and the reply of
 * {@code /reports update}.
 *
 * <p>Everything here is strictly subordinate to the reporting desk:
 *
 * <ul>
 *   <li>{@code update-check.enabled=false} means no client is created and no request is made;
 *   <li>the request runs on its own daemon thread with a hard timeout, so a black-holed network
 *       can never delay startup or block the main thread;
 *   <li>every failure (DNS, TLS, timeout, malformed body) is reduced to a single informational
 *       log line and a {@link Status#FAILED} result — never an exception.
 * </ul>
 */
public final class UpdateService {

  /** State machine of the last check. */
  public enum Status {
    /** The check is switched off in config.yml. */
    DISABLED,
    /** Enabled but not run yet. */
    IDLE,
    /** A request is in flight. */
    CHECKING,
    /** The running build is current. */
    UP_TO_DATE,
    /** The endpoint advertises a newer build. */
    OUTDATED,
    /** The request or the response could not be used. */
    FAILED
  }

  /**
   * Outcome of one check.
   *
   * @param status terminal state
   * @param currentVersion the running plugin version
   * @param latestVersion the version advertised by the endpoint, or {@code null}
   * @param downloadUrl where an operator can read about / fetch the release, or {@code null}
   * @param detail human readable reason for {@link Status#FAILED}, or an empty string
   */
  public record CheckResult(
      Status status, String currentVersion, String latestVersion, String downloadUrl, String detail) {

    public boolean updateAvailable() {

      return status == Status.OUTDATED;
    }

    public String url() {

      return downloadUrl == null || downloadUrl.isBlank() ? "-" : downloadUrl;
    }
  }

  private static final String LOG_PREFIX = "[update] ";

  private final ReportDeskPlugin plugin;

  private final ExecutorService httpExecutor;

  private final AtomicBoolean inFlight = new AtomicBoolean(false);

  /** Players already told about the pending update in this session. */
  private final Set<UUID> notified = ConcurrentHashMap.newKeySet();

  private volatile CheckResult result;

  private volatile HttpClient client;

  /** Timeout the cached client was built with, so a config change rebuilds it. */
  private volatile int clientTimeoutSeconds = -1;

  /** Settings of the last scheduled check, used to avoid re-checking an unchanged config. */
  private volatile PluginConfig.UpdateCheck lastCheckedSettings;

  public UpdateService(ReportDeskPlugin plugin) {

    this.plugin = plugin;

    this.httpExecutor =
        Executors.newSingleThreadExecutor(
            runnable -> {
              Thread thread = new Thread(runnable, "ReportDesk-UpdateCheck");

              // Daemon: a hung DNS lookup must never keep the JVM alive at shutdown.
              thread.setDaemon(true);

              return thread;
            });

    this.result = new CheckResult(Status.IDLE, currentVersion(), null, null, "");
  }

  /** The version this server runs, as declared by the plugin descriptor. */
  public String currentVersion() {

    String version = plugin.getDescription().getVersion();

    return version == null || version.isBlank() ? "unknown" : version.trim();
  }

  /** Last known outcome; never {@code null}. */
  public CheckResult result() {

    return result;
  }

  public Status status() {

    return result.status();
  }

  public boolean updateAvailable() {

    return result.updateAvailable();
  }

  /** Runs the startup check once. A no-op (with one log line) when the check is disabled. */
  public synchronized void start() {

    PluginConfig.UpdateCheck settings = plugin.config().updateCheck();

    if (!settings.enabled()) {

      plugin.getLogger().info(LOG_PREFIX + "update check disabled (update-check.enabled=false)");

      result = new CheckResult(Status.DISABLED, currentVersion(), null, null, "");

      return;
    }

    if (!settings.active()) {

      plugin
          .getLogger()
          .info(LOG_PREFIX + "update check idle: update-check.endpoint is empty or invalid");

      return;
    }

    checkAsync(null);
  }

  /**
   * Schedules a check unless one is already running.
   *
   * @param callback optional consumer invoked on the HTTP worker thread with the outcome; callers
   *     that touch Bukkit state must hop back to the main thread themselves
   * @return {@code true} when a new request was started
   */
  public boolean checkAsync(Consumer<CheckResult> callback) {

    PluginConfig.UpdateCheck settings = plugin.config().updateCheck();

    if (!settings.active()) {

      CheckResult skipped =
          new CheckResult(Status.DISABLED, currentVersion(), null, null, "");

      result = skipped;

      if (callback != null) {

        callback.accept(skipped);
      }

      return false;
    }

    if (!inFlight.compareAndSet(false, true)) {

      return false;
    }

    this.lastCheckedSettings = settings;

    CheckResult checking =
        new CheckResult(Status.CHECKING, currentVersion(), null, null, "");

    result = checking;

    HttpRequest request;

    try {

      request = buildRequest(settings);

    } catch (RuntimeException exception) {

      // A malformed endpoint is already filtered by the config loader; this is the last guard.
      inFlight.set(false);

      complete(new CheckResult(
          Status.FAILED, currentVersion(), null, null, exception.getMessage()), callback);

      return false;
    }

    try {

      clientFor(settings.timeoutSeconds())
          .sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
          .whenComplete(
              (response, throwable) -> {
                try {

                  complete(
                      throwable != null
                          ? failed(describe(throwable))
                          : interpret(response.statusCode(), response.body()),
                      callback);

                } catch (RuntimeException exception) {

                  complete(failed(describe(exception)), callback);

                } finally {

                  inFlight.set(false);
                }
              });

    } catch (RuntimeException exception) {

      inFlight.set(false);

      complete(failed(describe(exception)), callback);

      return false;
    }

    return true;
  }

  /**
   * Re-runs the check after {@code /reports reload}, but only when the operator actually changed
   * the settings or nothing has been checked yet — a plain reload must not poll the endpoint
   * again.
   */
  public void reload() {

    PluginConfig.UpdateCheck settings = plugin.config().updateCheck();

    if (!settings.active()) {

      return;
    }

    if (settings.equals(lastCheckedSettings) && result.status() != Status.IDLE) {

      return;
    }

    checkAsync(null);
  }

  /** Releases the HTTP worker. Safe to call when no check ever ran. */
  public void shutdown() {

    httpExecutor.shutdownNow();

    try {

      httpExecutor.awaitTermination(2, TimeUnit.SECONDS);

    } catch (InterruptedException exception) {

      Thread.currentThread().interrupt();

    } finally {

      client = null;
    }
  }

  /**
   * Tells an administrator once per session that a newer build is available. Called on join, so
   * it already runs on the player's thread and may send chat messages directly.
   */
  public void notifyOnJoin(Player player) {

    PluginConfig.UpdateCheck settings = plugin.config().updateCheck();

    if (!settings.active() || !settings.notifyAdmins()) {

      return;
    }

    notifyAdmin(player, result);
  }

  /**
   * Sends the one-time reminder to a single administrator. Shared by the join path (main thread)
   * and the post-check broadcast (hopped to the main thread by {@link #notifyOnlineAdmins}).
   */
  private void notifyAdmin(Player player, CheckResult current) {

    if (player == null || !current.updateAvailable()) {

      return;
    }

    if (!player.hasPermission("reportdesk.admin")) {

      return;
    }

    if (!notified.add(player.getUniqueId())) {

      return;
    }

    player.sendMessage(
        plugin
            .messagesFor(player)
            .prefixed(
                MessageKeys.UPDATE_AVAILABLE,
                Map.of(
                    "current", current.currentVersion(),
                    "latest", String.valueOf(current.latestVersion()),
                    "url", current.url())));
  }

  /** Drops the "already told" flag for a player who left. */
  public void forget(UUID playerId) {

    if (playerId != null) {

      notified.remove(playerId);
    }
  }

  // -------------------------------------------------------------------
  // Internals
  // -------------------------------------------------------------------

  private HttpRequest buildRequest(PluginConfig.UpdateCheck settings) {

    return HttpRequest.newBuilder(URI.create(settings.endpoint()))
        .timeout(Duration.ofSeconds(settings.timeoutSeconds()))
        .header("User-Agent", "ReportDesk/" + currentVersion())
        .header("Accept", "application/json, text/plain;q=0.9, */*;q=0.5")
        .GET()
        .build();
  }

  /**
   * Returns the shared client, rebuilding it when the configured timeout changed. The client is
   * bound to the plugin's single daemon thread, so no request can ever run on the server thread.
   */
  private HttpClient clientFor(int timeoutSeconds) {

    HttpClient existing = client;

    if (existing != null && clientTimeoutSeconds == timeoutSeconds) {

      return existing;
    }

    synchronized (this) {

      if (client != null && clientTimeoutSeconds == timeoutSeconds) {

        return client;
      }

      client =
          HttpClient.newBuilder()
              .connectTimeout(Duration.ofSeconds(timeoutSeconds))
              .followRedirects(HttpClient.Redirect.NORMAL)
              .executor(httpExecutor)
              .build();

      clientTimeoutSeconds = timeoutSeconds;

      return client;
    }
  }

  private void complete(CheckResult outcome, Consumer<CheckResult> callback) {

    result = outcome;

    announce(outcome);

    // The startup check runs on the HTTP worker and usually finishes before any admin joins.
    // Notify the administrators who are already online, otherwise they would never see the
    // reminder unless they relog after the check completed.
    notifyOnlineAdmins(outcome);

    if (callback != null) {

      callback.accept(outcome);
    }
  }

  /**
   * Tells every online administrator about a freshly discovered update. Runs on the HTTP worker,
   * so the Bukkit lookup and the chat messages are hopped onto the main thread. The shared
   * {@link #notified} set keeps one message per player per session, including the join-time path.
   */
  private void notifyOnlineAdmins(CheckResult outcome) {

    if (!outcome.updateAvailable()) {

      return;
    }

    PluginConfig.UpdateCheck settings = plugin.config().updateCheck();

    if (!settings.active() || !settings.notifyAdmins()) {

      return;
    }

    plugin
        .taskScheduler()
        .mainTask(
            () -> {
              for (Player player : Bukkit.getOnlinePlayers()) {
                notifyAdmin(player, outcome);
              }
            });
  }

  private CheckResult failed(String detail) {

    return new CheckResult(
        Status.FAILED, currentVersion(), null, null, detail == null ? "" : detail);
  }

  /**
   * Turns one HTTP response into a result. A non-200 status is a failure; a 404 is reported as
   * "no release published yet" because that is the normal state of a repository that has not cut
   * a release, not an operator error.
   */
  private CheckResult interpret(int statusCode, String body) {

    if (statusCode == 404) {

      return new CheckResult(
          Status.FAILED, currentVersion(), null, null, "HTTP 404 (no release published)");
    }

    if (statusCode < 200 || statusCode >= 300) {

      return failed("HTTP " + statusCode);
    }

    RemoteRelease remote = parse(body);

    if (remote.version() == null || remote.version().isBlank()) {

      return failed("the response does not contain a version");
    }

    String current = currentVersion();

    if (VersionComparator.isNewer(remote.version(), current)) {

      return new CheckResult(Status.OUTDATED, current, remote.version(), remote.url(), "");
    }

    return new CheckResult(Status.UP_TO_DATE, current, remote.version(), remote.url(), "");
  }

  /**
   * Accepts a GitHub release document ({@code tag_name} plus {@code html_url} / asset links), a
   * generic JSON object exposing a version field, or a plain-text body that is just the version.
   */
  static RemoteRelease parse(String body) {

    if (body == null) {

      return new RemoteRelease(null, null);
    }

    String trimmed = body.trim();

    if (trimmed.isEmpty()) {

      return new RemoteRelease(null, null);
    }

    if (!trimmed.startsWith("{")) {

      // Plain text: the first line that actually looks like a version tag wins, so an HTML error
      // page or a stray JSON array is not mistaken for a release.
      for (String line : trimmed.split("\\R")) {

        String candidate = line.trim();

        if (looksLikeVersion(candidate)) {

          return new RemoteRelease(candidate, null);
        }
      }

      return new RemoteRelease(null, null);
    }

    JsonElement root;

    try {

      root = JsonParser.parseString(trimmed);

    } catch (RuntimeException exception) {

      return new RemoteRelease(null, null);
    }

    if (!root.isJsonObject()) {

      return new RemoteRelease(null, null);
    }

    JsonObject object = root.getAsJsonObject();

    String version =
        firstString(
            object, "tag_name", "version", "latest", "latest_version", "latest-version", "tag");

    String url = assetUrl(object);

    if (url == null) {

      url = firstString(object, "html_url", "download_url", "download", "url");
    }

    return new RemoteRelease(version, url);
  }

  /**
   * Plain-text version guard: a tag must start with a digit or a {@code v} followed by a digit and
   * must not contain whitespace. Anything else (an HTML error page, an array, a prose message) is
   * treated as "no version" rather than reported to the operator as a bogus release.
   */
  private static boolean looksLikeVersion(String candidate) {

    if (candidate == null || candidate.isEmpty()) {

      return false;
    }

    for (int index = 0; index < candidate.length(); index++) {

      if (Character.isWhitespace(candidate.charAt(index))) {

        return false;
      }
    }

    char first = candidate.charAt(0);

    if (first == 'v' || first == 'V') {

      return candidate.length() > 1 && Character.isDigit(candidate.charAt(1));
    }

    return Character.isDigit(first);
  }

  /** Prefers the first downloadable asset of a release over the human-readable release page. */
  private static String assetUrl(JsonObject object) {

    JsonElement assets = object.get("assets");

    if (assets == null || !assets.isJsonArray()) {

      return null;
    }

    JsonArray array = assets.getAsJsonArray();

    for (JsonElement element : array) {

      if (!element.isJsonObject()) {

        continue;

      }

      String url = firstString(element.getAsJsonObject(), "browser_download_url", "download_url");

      if (url != null && !url.isBlank()) {

        return url;

      }
    }

    return null;
  }

  private static String firstString(JsonObject object, String... keys) {

    for (String key : keys) {

      JsonElement value = object.get(key);

      if (value == null || !value.isJsonPrimitive()) {

        continue;
      }

      String text = value.getAsString();

      if (text != null && !text.isBlank()) {

        return text.trim();
      }
    }

    return null;
  }

  private void announce(CheckResult outcome) {

    switch (outcome.status()) {
      case OUTDATED -> {
        plugin.getLogger().warning("==========================================================");
        plugin
            .getLogger()
            .warning(
                LOG_PREFIX
                    + "ReportDesk "
                    + outcome.latestVersion()
                    + " is available (this server runs "
                    + outcome.currentVersion()
                    + ")");
        plugin.getLogger().warning(LOG_PREFIX + "download: " + outcome.url());
        plugin.getLogger().warning("==========================================================");
      }

      case UP_TO_DATE ->
          plugin
              .getLogger()
              .info(
                  LOG_PREFIX
                      + "ReportDesk "
                      + outcome.currentVersion()
                      + " is the latest version");

      case FAILED ->
          plugin
              .getLogger()
              .info(LOG_PREFIX + "update check skipped: " + outcome.detail());

      default -> {
        // CHECKING / IDLE / DISABLED are not announced.
      }
    }
  }

  private static String describe(Throwable throwable) {

    Throwable current = throwable;

    while (current.getCause() != null && current.getCause() != current) {

      current = current.getCause();
    }

    String message = current.getMessage();

    return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
  }

  /**
   * Version plus link advertised by an endpoint.
   *
   * @param version advertised version tag, or {@code null} when the body had none
   * @param url release/download link, or {@code null}
   */
  record RemoteRelease(String version, String url) {}
}
