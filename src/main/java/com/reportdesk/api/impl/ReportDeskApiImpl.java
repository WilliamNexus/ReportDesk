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

package com.reportdesk.api.impl;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.api.ActionResult;
import com.reportdesk.api.ActionStatus;
import com.reportdesk.api.CategoryProvider;
import com.reportdesk.api.EvidenceProvider;
import com.reportdesk.api.ExtensionRegistries;
import com.reportdesk.api.NotificationChannel;
import com.reportdesk.api.PunishmentChannel;
import com.reportdesk.api.ReportActions;
import com.reportdesk.api.ReportDeskAPI;
import com.reportdesk.api.ReportQueries;
import com.reportdesk.api.SubmitInterceptor;
import com.reportdesk.api.VerdictAdvisor;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.ReportSubmissionService;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.ExtensionRegistry;
import com.reportdesk.service.GenericRegistry;
import com.reportdesk.util.PrimaryThread;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * The single {@link ReportDeskAPI} implementation, backed entirely by ReportDesk's existing
 * service layer. Kept in an impl package so integrations only compile against the API interfaces.
 */
public final class ReportDeskApiImpl implements ReportDeskAPI {

  private final ReportDeskPlugin plugin;
  private final ReportQueries queries;
  private final ReportActions actions;
  private final ExtensionRegistries extensions;

  public ReportDeskApiImpl(ReportDeskPlugin plugin) {
    this.plugin = plugin;
    this.queries = new Queries(plugin);
    this.actions = new Actions(plugin);
    this.extensions = new Extensions(plugin);
  }

  @Override
  public String apiVersion() {
    return API_VERSION;
  }

  @Override
  public boolean isReady() {
    return plugin.repository() != null && plugin.repository().isReady();
  }

  @Override
  public ReportQueries queries() {
    return queries;
  }

  @Override
  public ReportActions actions() {
    return actions;
  }

  @Override
  public ExtensionRegistries extensions() {
    return extensions;
  }

  // -------------------------------------------------------------------
  // Queries - read only, in-memory, thread-safe
  // -------------------------------------------------------------------

  private static final class Queries implements ReportQueries {

    private final ReportDeskPlugin plugin;

    Queries(ReportDeskPlugin plugin) {
      this.plugin = plugin;
    }

    @Override
    public Optional<Report> findById(long id) {
      return plugin.repository() == null ? Optional.empty() : plugin.repository().get(id);
    }

    @Override
    public List<Report> findByTarget(String targetName) {
      if (plugin.repository() == null || targetName == null || targetName.isBlank()) {
        return List.of();
      }
      String normalized = targetName.trim().toLowerCase(Locale.ROOT);
      return plugin.repository().snapshot().stream()
          .filter(report -> normalized.equals(report.targetName().toLowerCase(Locale.ROOT)))
          .sorted(java.util.Comparator.comparingLong(Report::createdAt).reversed())
          .toList();
    }

    @Override
    public List<Report> findByReporter(UUID reporterId) {
      return plugin.repository() == null || reporterId == null
          ? List.of()
          : List.copyOf(plugin.repository().byReporter(reporterId));
    }

    @Override
    public List<Report> openReports() {
      return plugin.repository() == null ? List.of() : plugin.repository().all().stream()
          .filter(Report::isOpen)
          .toList();
    }

    @Override
    public List<Report> byStatus(ReportStatus status) {
      if (plugin.repository() == null || status == null) {
        return List.of();
      }
      return plugin.repository().filter(ReportFilter.ofStatus(status));
    }

    @Override
    public List<Report> filter(ReportFilter filter) {
      return plugin.repository() == null
          ? List.of()
          : plugin.repository().filter(filter);
    }

    @Override
    public List<Report> all() {
      return plugin.repository() == null ? List.of() : plugin.repository().all();
    }

    @Override
    public ReportStats stats() {
      return plugin.repository() == null
          ? ReportStats.empty()
          : ReportStats.compute(plugin.repository().snapshot());
    }

    @Override
    public List<ReportCategory> categories() {
      return plugin.categories().enabledSorted();
    }

    @Override
    public boolean isReady() {
      return plugin.repository() != null && plugin.repository().isReady();
    }
  }

  // -------------------------------------------------------------------
  // Actions - always dispatched to the main thread
  // -------------------------------------------------------------------

  private static final class Actions implements ReportActions {

    private final ReportDeskPlugin plugin;

    Actions(ReportDeskPlugin plugin) {
      this.plugin = plugin;
    }

    private <T> CompletableFuture<T> onMain(Supplier<T> work) {
      if (PrimaryThread.isPrimaryThread()) {
        try {
          return CompletableFuture.completedFuture(work.get());
        } catch (Throwable throwable) {
          return CompletableFuture.failedFuture(throwable);
        }
      }
      CompletableFuture<T> future = new CompletableFuture<>();
      plugin.taskScheduler()
          .mainTask(
              () -> {
                try {
                  future.complete(work.get());
                } catch (Throwable throwable) {
                  future.completeExceptionally(throwable);
                }
              });
      return future;
    }

    private ActionResult fromSubmitResult(ReportSubmissionService.SubmitResult result) {
      if (result.success()) {
        return ActionResult.ok(
            result.report(),
            plain(MessageKeys.REPORT_SUCCESS, Map.of("id", String.valueOf(result.report().id()))),
            MessageKeys.REPORT_SUCCESS);
      }
      ActionStatus status = ActionStatus.from(result.reason());
      String key = com.reportdesk.service.ReportService.messageKey(result.reason());
      return ActionResult.failure(status, plain(key, result.placeholders()), key, result.placeholders());
    }

    private ActionResult fromOpResult(com.reportdesk.service.ReportService.OpResult result) {
      String key = result.messageKey();
      String message = plain(key, result.placeholders());
      if (result.success()) {
        return ActionResult.ok(result.report(), message, key);
      }
      ActionStatus status = statusFromMessageKey(key);
      return ActionResult.failure(status, message, key, result.placeholders());
    }

    private ActionStatus statusFromMessageKey(String key) {
      if (key == null) {
        return ActionStatus.ERROR;
      }
      String lower = key.toLowerCase(Locale.ROOT);
      if (lower.contains("not_found")) {
        return ActionStatus.NOT_FOUND;
      }
      if (lower.contains("invalid")) {
        return ActionStatus.INVALID_INPUT;
      }
      if (lower.contains("disabled") || lower.contains("not_allowed")) {
        return ActionStatus.DISABLED;
      }
      if (lower.contains("full") || lower.contains("already") || lower.contains("not_claimed")
          || lower.contains("not_closed") || lower.contains("not_owner")) {
        return ActionStatus.CONFLICT;
      }
      if (lower.contains("cancelled")) {
        return ActionStatus.CANCELLED;
      }
      return ActionStatus.ERROR;
    }

    private String plain(String key, Map<String, String> placeholders) {
      if (key == null || key.isBlank() || plugin.messages() == null) {
        return "";
      }
      return plugin.messages().plain(key, placeholders);
    }

    @Override
    public CompletableFuture<ActionResult> submit(
        Player reporter, String targetName, String category, String detail) {
      return onMain(
          () -> {
            if (reporter == null) {
              return ActionResult.failure(ActionStatus.INVALID_INPUT, "Reporter is required");
            }
            return fromSubmitResult(
                plugin.reportService().submit(reporter, targetName, category, detail, false, List.of(), "api"));
          });
    }

    @Override
    public CompletableFuture<ActionResult> submitSystem(
        String targetName, String category, String detail) {
      return onMain(
          () -> {
            Optional<Report> created =
                plugin.reportService().submitSystem(targetName, category, detail);
            return created
                .map(report -> ActionResult.ok(report, "", MessageKeys.REPORT_SUCCESS))
                .orElseGet(
                    () ->
                        ActionResult.failure(
                            ActionStatus.INVALID_INPUT, "System report was rejected"));
          });
    }

    @Override
    public CompletableFuture<ActionResult> claim(long reportId, Player staff) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().claim(find(reportId), staff)));
    }

    @Override
    public CompletableFuture<ActionResult> claim(long reportId, String actorName) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().claim(find(reportId), CONSOLE_UUID, safeActor(actorName))));
    }

    @Override
    public CompletableFuture<ActionResult> close(
        long reportId, Verdict verdict, Player staff, String note) {
      return onMain(
          () -> fromOpResult(plugin.reportService().close(find(reportId), verdict, staff, note)));
    }

    @Override
    public CompletableFuture<ActionResult> close(
        long reportId, Verdict verdict, String actorName, String note) {
      return onMain(
          () ->
              fromOpResult(
                  plugin
                      .reportService()
                      .close(find(reportId), verdict, CONSOLE_UUID, safeActor(actorName), note)));
    }

    @Override
    public CompletableFuture<ActionResult> reopen(long reportId, String actorName) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().reopen(find(reportId), safeActor(actorName))));
    }

    @Override
    public CompletableFuture<ActionResult> addNote(long reportId, String actorName, String text) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().addNote(find(reportId), safeActor(actorName), text)));
    }

    @Override
    public CompletableFuture<ActionResult> addReply(
        long reportId, String actorName, String text, boolean staff) {
      return onMain(
          () ->
              fromOpResult(
                  plugin
                      .reportService()
                      .addReply(
                          find(reportId), CONSOLE_UUID, safeActor(actorName), text, staff)));
    }

    @Override
    public CompletableFuture<ActionResult> release(long reportId, String actorName) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().release(find(reportId), CONSOLE_UUID, safeActor(actorName))));
    }

    @Override
    public CompletableFuture<ActionResult> delete(long reportId, String actorName) {
      return onMain(
          () ->
              fromOpResult(
                  plugin.reportService().delete(find(reportId), safeActor(actorName))));
    }

    @Override
    public CompletableFuture<Void> flush() {
      return onMain(
          () -> {
            plugin.reportService().flush();
            return null;
          });
    }

    private Report find(long reportId) {
      return plugin.repository() == null ? null : plugin.repository().get(reportId).orElse(null);
    }

    private String safeActor(String actorName) {
      return actorName == null || actorName.isBlank() ? "API" : actorName.trim();
    }
  }

  // -------------------------------------------------------------------
  // Extension registries
  // -------------------------------------------------------------------

  private static final class Extensions implements ExtensionRegistries {

    private final ExtensionRegistry<NotificationChannel> notificationChannels;
    private final ExtensionRegistry<PunishmentChannel> punishmentChannels;
    private final ExtensionRegistry<SubmitInterceptor> submitInterceptors;
    private final ExtensionRegistry<CategoryProvider> categoryProviders;
    private final ExtensionRegistry<EvidenceProvider> evidenceProviders;
    private final ExtensionRegistry<VerdictAdvisor> verdictAdvisors;

    Extensions(ReportDeskPlugin plugin) {
      this.notificationChannels = registryOf(plugin.notificationChannelRegistry());
      this.punishmentChannels = registryOf(plugin.punishmentChannelRegistry());
      this.submitInterceptors = plugin.submitInterceptors();
      this.categoryProviders = plugin.categoryProviders();
      this.evidenceProviders = plugin.evidenceProviders();
      this.verdictAdvisors = plugin.verdictAdvisors();
    }

    private static <T> ExtensionRegistry<T> registryOf(ExtensionRegistry<T> registry) {
      return registry;
    }

    @Override
    public ExtensionRegistry<NotificationChannel> notificationChannels() {
      return notificationChannels;
    }

    @Override
    public ExtensionRegistry<PunishmentChannel> punishmentChannels() {
      return punishmentChannels;
    }

    @Override
    public ExtensionRegistry<SubmitInterceptor> submitInterceptors() {
      return submitInterceptors;
    }

    @Override
    public ExtensionRegistry<CategoryProvider> categoryProviders() {
      return categoryProviders;
    }

    @Override
    public ExtensionRegistry<EvidenceProvider> evidenceProviders() {
      return evidenceProviders;
    }

    @Override
    public ExtensionRegistry<VerdictAdvisor> verdictAdvisors() {
      return verdictAdvisors;
    }
  }
}
