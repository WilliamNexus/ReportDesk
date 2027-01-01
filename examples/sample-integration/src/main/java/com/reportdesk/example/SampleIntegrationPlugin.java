/*
 * ReportDesk Sample Integration - minimal third-party plugin example.
 * Copyright (C) 2026 William
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published
 * by the Free Software Foundation, version 3 of the License.
 */

package com.reportdesk.example;

import com.reportdesk.api.ActionStatus;
import com.reportdesk.api.ReportDeskAPI;
import com.reportdesk.api.ReportDeskAPIProvider;
import com.reportdesk.api.SubmitInterceptor;
import com.reportdesk.event.ReportSubmittedEvent;
import java.util.Arrays;
import java.util.Optional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Minimal ReportDesk integration (roadmap R8). Demonstrates the five documented touchpoints:
 *
 * <ol>
 *   <li><b>Obtaining the API</b> — {@link ReportDeskAPIProvider#get()} with a null-safe fallback,
 *       retried once on the first tick because {@code depend: [ReportDesk]} does not guarantee
 *       ReportDesk finished its async startup load.</li>
 *   <li><b>Read-only queries</b> — {@code /samplestats} reads the in-memory index from any thread.</li>
 *   <li><b>Async writes</b> — {@code /samplenote} calls {@code actions().addNote(...)} and renders
 *       the {@link com.reportdesk.api.ActionResult} outcome; the future completes on the main
 *       thread, and a failed result is handled instead of assumed.</li>
 *   <li><b>Registering an SPI</b> — a {@link SubmitInterceptor} that tags reports whose detail
 *       mentions the sample keyword, registered in {@code onEnable} and removed in
 *       {@code onDisable}.</li>
 *   <li><b>Listening to a lifecycle event</b> — a Bukkit listener for {@link ReportSubmittedEvent}.
 *   </ol>
 *
 * <p>Threading rules respected here: queries are safe from any thread; action futures arrive on
 * the main thread; the interceptor runs on the main thread and does no IO.
 */
public final class SampleIntegrationPlugin extends JavaPlugin implements Listener {

  /** Interceptor id; registration is keyed by it, so keep it stable and unique. */
  private static final String INTERCEPTOR_ID = "sample-tagging-guard";

  /** Reports whose detail contains this token get an annotation from the interceptor. */
  private static final String TAG_KEYWORD = "sampletag";

  /** Null while ReportDesk is still loading; assigned in {@link #tryConnect()}. */
  private volatile ReportDeskAPI api;

  private final SubmitInterceptor interceptor =
      new SubmitInterceptor() {
        @Override
        public String id() {

          return INTERCEPTOR_ID;
        }

        @Override
        public Decision beforeSubmit(Context context) {

          // Main thread, no IO: inspect and decide immediately.
          if (context.detail() != null && context.detail().contains(TAG_KEYWORD)) {

            return Decision.allow("[sample] flagged by ReportDeskSampleIntegration");
          }

          return Decision.allow("");
        }
      };

  @Override
  public void onEnable() {

    if (!tryConnect()) {

      // ReportDesk is listed as a depend, but its async startup load may not be done yet.
      // Retry once everything else has finished loading instead of disabling immediately.
      getServer()
          .getScheduler()
          .runTask(this, this::tryConnect);
    }

    // SPI registration is explicit and id-keyed; unregister in onDisable.
    if (api != null) {

      api.extensions().submitInterceptors().register(interceptor);
    }

    getServer().getPluginManager().registerEvents(this, this);
  }

  @Override
  public void onDisable() {

    if (api != null) {

      api.extensions().submitInterceptors().unregister(INTERCEPTOR_ID);
    }

    api = null;
  }

  /** Connects to the API and logs the contract version; safe to call repeatedly. */
  private boolean tryConnect() {

    if (api != null) {

      return true;
    }

    Optional<ReportDeskAPI> resolved = ReportDeskAPIProvider.get();

    if (resolved.isEmpty() || !resolved.get().isReady()) {

      getLogger().info("ReportDesk not ready yet; will retry.");

      return false;
    }

    api = resolved.get();

    getLogger().info("Connected to ReportDesk API " + api.apiVersion());

    return true;
  }

  /** {@code /samplestats [target]} — read-only queries, safe from any thread. */
  @Override
  public boolean onCommand(
      CommandSender sender, Command command, String label, String[] args) {

    ReportDeskAPI current = api;

    if (current == null || !current.isReady()) {

      sender.sendMessage("ReportDesk is not ready yet.");

      return true;
    }

    if (command.getName().equalsIgnoreCase("samplestats")) {

      int open = current.queries().openReports().size();

      sender.sendMessage("Open reports: " + open);

      if (args.length >= 1) {

        sender.sendMessage(
            "Reports about '" + args[0] + "': " + current.queries().findByTarget(args[0]).size());
      }

      return true;
    }

    if (command.getName().equalsIgnoreCase("samplenote")) {

      if (args.length < 2) {

        sender.sendMessage("Usage: /samplenote <id> <text...>");

        return true;
      }

      long id;

      try {

        id = Long.parseLong(args[0]);

      } catch (NumberFormatException exception) {

        sender.sendMessage("Invalid id: " + args[0]);

        return true;
      }

      String text = String.join(" ", Arrays.copyOfRange(args, 1, args.length));

      // Async write: the future completes on the main thread; always handle the failure path.
      current
          .actions()
          .addNote(id, sender.getName(), text)
          .whenComplete(
              (result, throwable) -> {
                if (throwable != null) {

                  sender.sendMessage("Note failed: " + throwable.getMessage());

                  return;
                }

                if (result.status() != ActionStatus.SUCCESS) {

                  sender.sendMessage(
                      "Note rejected (" + result.status() + "): " + result.message());

                  return;
                }

                sender.sendMessage("Note added to report #" + result.reportId());
              });

      return true;
    }

    return false;
  }

  /** Lifecycle event listener: every submitted report is announced in the console. */
  @EventHandler
  public void onReportSubmitted(ReportSubmittedEvent event) {

    getLogger()
        .info(
            () ->
                "Report #"
                    + event.getReport().id()
                    + " submitted by "
                    + event.getReporterId()
                    + " (source: "
                    + event.getSource()
                    + ")");
  }

  /** Exposed for tests/guards that verify the plugin only touches the public surface. */
  Optional<ReportDeskAPI> api() {

    return Optional.ofNullable(api);
  }
}
