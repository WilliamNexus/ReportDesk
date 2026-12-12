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

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.util.ServerCoreDetector;
import java.util.Locale;
import org.bstats.charts.SimplePie;
import org.bstats.charts.SingleLineChart;

/**
 * Optional bStats telemetry (https://bstats.org).
 *
 * <p>bStats sends fully anonymous aggregate data - server core and version, player count, plugin
 * version, Java and OS version, country - so the author can see how the plugin is used. It never
 * sends player names, IPs, report contents or any other server data.
 *
 * <p>Everything here is best-effort and strictly subordinate to the reporting desk:
 *
 * <ul>
 *   <li>the client is only constructed when {@code metrics.enabled} is true <em>and</em> a real
 *       {@code metrics.service-id} is configured; otherwise nothing is created and no network
 *       call can happen;
 *   <li>every bStats call is wrapped in {@code catch (Throwable)} so a shaded-jar problem or a
 *       blocked network can never prevent the plugin from starting;
 *   <li>charts read only in-memory, thread-safe state (the report index and the volatile config),
 *       so their collection callbacks never touch the disk.
 * </ul>
 */
public final class MetricsService {

  private final ReportDeskPlugin plugin;

  /** Resolved once: {@link ServerCoreDetector#detect()} probes classes reflectively. */
  private final String serverCore;

  private org.bstats.bukkit.Metrics metrics;

  private int runningServiceId;

  public MetricsService(ReportDeskPlugin plugin) {

    this.plugin = plugin;

    this.serverCore = ServerCoreDetector.detect().name().toLowerCase(Locale.ROOT);
  }

  /**
   * Starts the client when the current config allows it. Called on enable; a no-op when a client
   * is already running.
   */
  public synchronized void start() {

    if (metrics != null) {

      return;
    }

    PluginConfig.Metrics settings = plugin.config().metrics();

    if (!settings.enabled()) {

      plugin.getLogger().info("[metrics] bStats telemetry disabled (metrics.enabled=false)");

      return;
    }

    if (!settings.active()) {

      plugin
          .getLogger()
          .info(
              "[metrics] bStats telemetry idle: metrics.service-id is 0; register the plugin at"
                  + " https://bstats.org and set the id to enable reporting");

      return;
    }

    try {

      // bStats writes plugins/bStats/config.yml on first construction (one small file, once) and
      // then schedules its own asynchronous submission task; no further IO happens here.
      org.bstats.bukkit.Metrics started =
          new org.bstats.bukkit.Metrics(plugin, settings.serviceId());

      registerCharts(started);

      this.metrics = started;

      this.runningServiceId = settings.serviceId();

      plugin
          .getLogger()
          .info("[metrics] bStats telemetry enabled (service-id " + settings.serviceId() + ")");

    } catch (Throwable throwable) {

      // Telemetry is best-effort: a broken shaded jar or a hostile classloader must never stop
      // the reporting desk from starting.
      plugin.warning("[metrics] bStats telemetry could not start: " + throwable.getMessage());
    }
  }

  /** Stops the submission task. Safe to call when telemetry was never started. */
  public synchronized void shutdown() {

    if (metrics == null) {

      return;
    }

    try {

      metrics.shutdown();

    } catch (Throwable ignored) {

      // Nothing useful to do while the plugin is shutting down.
    }

    metrics = null;

    runningServiceId = 0;
  }

  /**
   * Applies a config change. The client is rebuilt only when the switch or the service id actually
   * changed, so an unrelated {@code /reports reload} keeps the existing bStats session (and its
   * submission timer) intact.
   */
  public synchronized void reload() {

    PluginConfig.Metrics settings = plugin.config().metrics();

    if (metrics != null && settings.enabled() && settings.serviceId() == runningServiceId) {

      return;
    }

    shutdown();

    start();
  }

  /**
   * Registers the charts that describe how ReportDesk is deployed. Chart ids are permanent once
   * published on bStats, so they are stable snake_case names and their values are plain
   * {@code enabled}/{@code disabled} or counts.
   */
  private void registerCharts(org.bstats.bukkit.Metrics target) {

    target.addCustomChart(new SimplePie("server_core", () -> serverCore));

    target.addCustomChart(
        new SimplePie("plugin_language", () -> text(plugin.config().language())));

    target.addCustomChart(new SimplePie("report_storage", () -> "file-json"));

    target.addCustomChart(
        new SimplePie("evidence_layer", () -> state(plugin.config().evidence().enabled())));

    target.addCustomChart(
        new SimplePie("web_console", () -> state(plugin.config().webApi().enabled())));

    target.addCustomChart(
        new SimplePie(
            "per_player_language",
            () -> state(plugin.config().languageSettings().perPlayerEnabled())));

    target.addCustomChart(new SingleLineChart("reports_total", this::reportCount));

    target.addCustomChart(new SingleLineChart("reports_open", this::openReportCount));

    target.addCustomChart(
        new SingleLineChart("report_categories", () -> plugin.config().categories().size()));
  }

  private int reportCount() {

    return plugin.repository() == null ? 0 : plugin.repository().size();
  }

  private int openReportCount() {

    return plugin.repository() == null ? 0 : plugin.repository().openCount();
  }

  private static String state(boolean value) {

    return value ? "enabled" : "disabled";
  }

  private static String text(String value) {

    return value == null || value.isBlank() ? "unknown" : value.trim();
  }
}
