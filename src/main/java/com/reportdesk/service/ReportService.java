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
import com.reportdesk.core.BulkClosePlan;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.EvidenceMeta;
import com.reportdesk.core.InputValidator;
import com.reportdesk.core.PriorityPolicy;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportChatSelection;
import com.reportdesk.core.ReportNote;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.ReportSubmissionService;
import com.reportdesk.core.SmartPriorityPolicy;
import com.reportdesk.core.Verdict;
import com.reportdesk.network.NetworkMerger;
import com.reportdesk.api.SubmitInterceptor;
import com.reportdesk.event.ReportPreSubmitEvent;
import com.reportdesk.event.ReportBulkClosedEvent;
import com.reportdesk.event.ReportClaimedEvent;
import com.reportdesk.event.ReportClosedEvent;
import com.reportdesk.event.ReportDeletedEvent;
import com.reportdesk.event.ReportEvidenceCapturedEvent;
import com.reportdesk.event.ReportNoteAddedEvent;
import com.reportdesk.event.ReportPreCloseEvent;
import com.reportdesk.event.ReportReplyAddedEvent;
import com.reportdesk.event.ReportReopenedEvent;
import com.reportdesk.event.ReportStatusChangedEvent;
import com.reportdesk.event.ReportSubmittedEvent;
import com.reportdesk.i18n.MessageKeys;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Bukkit-facing report workflow: validates through the pure core service, captures optional
 * evidence, persists asynchronously, writes audit entries and emits notifications.
 */
public final class ReportService {

  public static final String SYSTEM_NAME = "SYSTEM";

  public record OpResult(
      boolean success, String messageKey, Map<String, String> placeholders, Report report) {

    public OpResult {

      placeholders = placeholders == null ? Map.of() : Map.copyOf(placeholders);
    }

    public static OpResult ok(String key, Map<String, String> placeholders, Report report) {

      return new OpResult(true, key, placeholders, report);
    }

    public static OpResult fail(String key, Map<String, String> placeholders) {

      return new OpResult(false, key, placeholders, null);
    }
  }

  private final ReportDeskPlugin plugin;

  public ReportService(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  public ReportSubmissionService.SubmitResult submit(
      Player reporter, String targetName, String category, String detail, boolean bypassLimits) {

    return submit(reporter, targetName, category, detail, bypassLimits, List.of(), "command");
  }

  public ReportSubmissionService.SubmitResult submit(
      Player reporter,
      String targetName,
      String category,
      String detail,
      boolean bypassLimits,
      List<ReportChatSelection> chatSelections) {

    return submit(
        reporter, targetName, category, detail, bypassLimits, chatSelections, "gui");
  }

  public ReportSubmissionService.SubmitResult submit(
      Player reporter,
      String targetName,
      String category,
      String detail,
      boolean bypassLimits,
      List<ReportChatSelection> chatSelections,
      String reportedFrom) {

    Player onlineTarget = Bukkit.getPlayerExact(targetName);

    String normalizedTarget = plugin.validator().normalizeName(targetName);

    NetworkMerger.NetworkPlayer remoteTarget = findRemoteTarget(normalizedTarget, onlineTarget);

    UUID resolvedTargetId =
        onlineTarget != null
            ? onlineTarget.getUniqueId()
            : (remoteTarget != null ? remoteTarget.uuid() : null);

    boolean targetOnline = onlineTarget != null || remoteTarget != null;

    String targetServerName =
        onlineTarget != null
            ? plugin.config().serverName()
            : (remoteTarget != null ? remoteTarget.displayName() : "");

    ReportPreSubmitEvent preSubmit =
        new ReportPreSubmitEvent(
            reporter.getUniqueId(), reporter.getName(), targetName, category, detail);

    Bukkit.getPluginManager().callEvent(preSubmit);

    if (preSubmit.isCancelled()) {

      plugin.logPlayerRejected(
          "REPORT_REJECTED", reporter, 0L, "cancelled | " + targetName + " | " + reportedFrom);

      return ReportSubmissionService.SubmitResult.error(
          ReportSubmissionService.SubmitReason.CANCELLED, Map.of("player", targetName));
    }

    // Third-party submit interceptors (SPI). A deny cancels the submission like the event; an
    // annotation is appended to the detail. Registry isolates throwing providers.
    String effectiveDetail = detail == null ? "" : detail;
    var interceptorResult = runSubmitInterceptors(reporter, targetName, category, effectiveDetail, reportedFrom);
    if (!interceptorResult.allowed()) {
      plugin.logPlayerRejected(
          "REPORT_REJECTED", reporter, 0L, "interceptor | " + targetName + " | " + reportedFrom);
      return ReportSubmissionService.SubmitResult.error(
          ReportSubmissionService.SubmitReason.CANCELLED,
          Map.of("player", targetName, "reason", interceptorResult.denyMessage()));
    }
    effectiveDetail = interceptorResult.effectiveDetail();

    ReportSubmissionService.SubmitRequest request =
        new ReportSubmissionService.SubmitRequest(
            reporter.getUniqueId(),
            reporter.getName(),
            resolvedTargetId,
            normalizedTarget,
            targetOnline,
            reporter.getFirstPlayed(),
            category,
            effectiveDetail,
            bypassLimits,
            false,
            chatSelections,
            reportedFrom,
            reporterIpHash(reporter),
            targetServerName);

    ReportSubmissionService.SubmitResult result = plugin.submissionService().submit(request);

    if (result.success()) {

      Report finalized = finalizeNewReport(result.report(), onlineTarget);

      fireSubmitted(finalized, reporter.getUniqueId(), reportedFrom);

      return new ReportSubmissionService.SubmitResult(
          result.reason(), finalized, result.placeholders());
    }

    plugin.logPlayerRejected(
        "REPORT_REJECTED",
        reporter,
        0L,
        result.reason().name() + " | " + targetName + " | " + reportedFrom);

    return result;
  }

  public Optional<Report> submitSystem(String targetName, String category, String detail) {

    String normalized = plugin.validator().normalizeName(targetName);

    if (normalized.isBlank()) {

      return Optional.empty();
    }

    Player onlineTarget = Bukkit.getPlayerExact(normalized);

    NetworkMerger.NetworkPlayer remoteTarget = findRemoteTarget(normalized, onlineTarget);

    String targetServerName =
        onlineTarget != null
            ? plugin.config().serverName()
            : (remoteTarget != null ? remoteTarget.displayName() : "");

    ReportSubmissionService.SubmitRequest request =
        new ReportSubmissionService.SubmitRequest(
            new java.util.UUID(0L, 0L),
            SYSTEM_NAME,
            onlineTarget != null
                ? onlineTarget.getUniqueId()
                : (remoteTarget != null ? remoteTarget.uuid() : null),
            normalized,
            onlineTarget != null || remoteTarget != null,
            0L,
            category,
            detail,
            true,
            true,
            List.of(),
            "auto",
            null,
            targetServerName);

    ReportSubmissionService.SubmitResult result = plugin.submissionService().submit(request);

    if (!result.success()) {

      plugin
          .getLogger()
          .warning("System report rejected: " + result.reason() + " " + result.placeholders());

      return Optional.empty();
    }

    return Optional.of(finalizeNewReport(result.report(), onlineTarget));
  }

  public OpResult claim(Report report, Player staff) {

    return claim(
        report,
        staff == null ? new java.util.UUID(0L, 0L) : staff.getUniqueId(),
        staff == null ? "console" : staff.getName());
  }

  /**
   * Claim on behalf of an actor that is not an online player (web console). Runs the identical
   * workflow as the player overload; only the identity source differs.
   */
  public OpResult claim(Report report, UUID staffId, String staffName) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (!report.isOpen()) {

      return OpResult.fail(
          MessageKeys.ADMIN_ALREADY_CLOSED, Map.of("id", String.valueOf(report.id())));
    }

    if (report.isClaimed()) {

      return OpResult.fail(
          MessageKeys.ADMIN_ALREADY_CLAIMED,
          Map.of(
              "id", String.valueOf(report.id()),
              "staff", report.claimedByName()));
    }

    long now = System.currentTimeMillis();

    Report updated = report.withClaim(staffId, staffName == null ? "console" : staffName, now);

    Report from = report;

    update(updated);

    fireStatusChanged(updated, from.status(), updated.status());

    plugin.auditActor("CLAIM", staffName == null ? "console" : staffName, report.id(), "");

    fireClaimed(updated, staffId, staffName == null ? "console" : staffName);

    plugin.notification().onClaimed(updated, staffName == null ? "console" : staffName);

    return OpResult.ok(
        MessageKeys.ADMIN_CLAIMED, Map.of("id", String.valueOf(updated.id())), updated);
  }

  /**
   * Assigns an unclaimed report to a specific online admin (roadmap P1#4). Idempotent: assigning
   * a report that already carries the target's claim succeeds without side effects, so repeated
   * calls never duplicate notifications. The actor may be {@code null} for the console.
   */
  public OpResult assign(Report report, Player actor, Player target) {

    return assign(
        report,
        actor == null ? new java.util.UUID(0L, 0L) : actor.getUniqueId(),
        actor == null ? "console" : actor.getName(),
        target);
  }

  /** Web console variant of {@link #assign(Report, Player, Player)}. */
  public OpResult assign(Report report, UUID actorId, String actorName, Player target) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (target == null) {

      return OpResult.fail(
          MessageKeys.ADMIN_ASSIGN_TARGET_OFFLINE, Map.of("id", String.valueOf(report.id())));
    }

    var outcome = plugin.assignmentService().assign(report, target.getUniqueId(), target.getName());

    switch (outcome.outcome()) {
      case ASSIGNED:

        update(outcome.report());

        fireStatusChanged(outcome.report(), ReportStatus.OPEN, ReportStatus.CLAIMED);

        plugin.auditActor("ASSIGN", actorName == null ? "console" : actorName, report.id(), "to " + target.getName());

        fireClaimed(outcome.report(), target.getUniqueId(), target.getName());

        plugin.notification().onAssigned(outcome.report(), target.getName(), false);

        return OpResult.ok(MessageKeys.ADMIN_ASSIGNED, outcome.placeholders(), outcome.report());

      case ALREADY_ASSIGNED:

        return OpResult.ok(
            MessageKeys.ADMIN_ALREADY_ASSIGNED,
            placeholders(report, target.getName()),
            report);

      case CLAIMED_BY_OTHER:

        return OpResult.fail(MessageKeys.ADMIN_ALREADY_CLAIMED, outcome.placeholders());

      default:

        return OpResult.fail(
            MessageKeys.ADMIN_ALREADY_CLOSED, Map.of("id", String.valueOf(report.id())));
    }
  }

  /**
   * Hands the claim of a claimed report to another online admin, keeping the original claim time
   * so the handling timeline survives the hand-off. Only the current claimer or an actor holding
   * {@code override} rights (console, or a {@code reportdesk.admin.close} admin) may transfer.
   */
  public OpResult transfer(Report report, Player actor, Player target, boolean override) {

    return transfer(
        report,
        actor == null ? new java.util.UUID(0L, 0L) : actor.getUniqueId(),
        actor == null ? "console" : actor.getName(),
        target,
        override);
  }

  /** Web console variant of {@link #transfer(Report, Player, Player, boolean)}. */
  public OpResult transfer(
      Report report, UUID actorId, String actorName, Player target, boolean override) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (target == null) {

      return OpResult.fail(
          MessageKeys.ADMIN_ASSIGN_TARGET_OFFLINE, Map.of("id", String.valueOf(report.id())));
    }

    var outcome =
        plugin
            .assignmentService()
            .transfer(report, actorId, override, target.getUniqueId(), target.getName());

    switch (outcome.outcome()) {
      case TRANSFERRED:

        update(outcome.report());

        plugin.auditActor(
            "TRANSFER",
            actorName == null ? "console" : actorName,
            report.id(),
            "from " + (report.claimedByName().isBlank() ? "-" : report.claimedByName())
                + " to "
                + target.getName());

        plugin.notification().onAssigned(outcome.report(), target.getName(), true);

        Map<String, String> transferPlaceholders =
            new java.util.LinkedHashMap<>(outcome.placeholders());

        transferPlaceholders.put(
            "from", report.claimedByName().isBlank() ? "-" : report.claimedByName());

        return OpResult.ok(
            MessageKeys.ADMIN_TRANSFERRED, transferPlaceholders, outcome.report());

      case ALREADY_ASSIGNED:

        return OpResult.ok(
            MessageKeys.ADMIN_ALREADY_ASSIGNED,
            placeholders(report, target.getName()),
            report);

      case NOT_CLAIMED:

        return OpResult.fail(MessageKeys.ADMIN_NOT_CLAIMED, Map.of("id", String.valueOf(report.id())));

      case NOT_OWNER:

        return OpResult.fail(
            MessageKeys.ADMIN_TRANSFER_NOT_OWNER,
            Map.of("id", String.valueOf(report.id()), "staff", report.claimedByName()));

      default:

        return OpResult.fail(
            MessageKeys.ADMIN_ALREADY_CLOSED, Map.of("id", String.valueOf(report.id())));
    }
  }

  private static Map<String, String> placeholders(Report report, String staff) {

    Map<String, String> values = new java.util.LinkedHashMap<>();

    values.put("id", String.valueOf(report.id()));

    values.put("staff", staff == null ? "" : staff);

    return values;
  }

  public OpResult release(Report report, Player staff) {

    return release(
        report,
        staff == null ? new java.util.UUID(0L, 0L) : staff.getUniqueId(),
        staff == null ? "console" : staff.getName());
  }

  /** Web console variant of {@link #release(Report, Player)}. */
  public OpResult release(Report report, UUID staffId, String staffName) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (!report.isClaimed()) {

      return OpResult.fail(
          MessageKeys.ADMIN_NOT_CLAIMED, Map.of("id", String.valueOf(report.id())));
    }

    Report from = report;

    Report updated = report.withClaimReleased(System.currentTimeMillis());

    update(updated);

    fireStatusChanged(updated, from.status(), updated.status());

    plugin.auditActor("RELEASE", staffName == null ? "console" : staffName, report.id(), "");

    return OpResult.ok(
        MessageKeys.ADMIN_RELEASED, Map.of("id", String.valueOf(updated.id())), updated);
  }

  /** Shared note validation for single and bulk closes so neither path can bypass it. */
  static InputValidator.Result validateCloseNote(InputValidator validator, String note) {
    String safeNote = note == null ? "" : note.trim();
    if (safeNote.isEmpty()) {
      return InputValidator.Result.ok();
    }
    return validator.validateNote(safeNote);
  }

  public OpResult close(Report report, Verdict verdict, Player staff, String note) {

    return close(
        report,
        verdict,
        staff == null ? new java.util.UUID(0L, 0L) : staff.getUniqueId(),
        staff == null ? "console" : staff.getName(),
        note);
  }

  /** Web console variant of {@link #close(Report, Verdict, Player, String)}. */
  public OpResult close(Report report, Verdict verdict, UUID staffId, String staffName, String note) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (report.isTerminal()) {

      return OpResult.fail(
          MessageKeys.ADMIN_ALREADY_CLOSED, Map.of("id", String.valueOf(report.id())));
    }

    if (verdict == null) {

      return OpResult.fail(MessageKeys.GENERAL_INVALID_VERDICT, Map.of());
    }

    String safeNote = note == null ? "" : note.trim();

    var validation = validateCloseNote(plugin.validator(), safeNote);

    if (!validation.valid()) {

      return OpResult.fail(
          MessageKeys.GENERAL_INVALID_INPUT,
          Map.of("reason", validation.reason().name().toLowerCase(java.util.Locale.ROOT)));
    }

    String closeActor = staffName == null || staffName.isBlank() ? "console" : staffName;

    // Cancellable ecosystem hook: a third-party plugin may veto this closure.
    ReportPreCloseEvent preClose =
        new ReportPreCloseEvent(report, verdict, staffId, closeActor, safeNote);
    try {
      Bukkit.getPluginManager().callEvent(preClose);
    } catch (Throwable ignored) {
      // A misbehaving listener must not break the close path.
    }
    if (preClose.isCancelled()) {
      return OpResult.fail(MessageKeys.GENERAL_CANCELLED, Map.of("id", String.valueOf(report.id())));
    }

    Report from = report;

    Report updated =
        report.withClosed(
            verdict, staffId, closeActor, safeNote, System.currentTimeMillis());

    update(updated);

    fireStatusChanged(updated, from.status(), updated.status());

    plugin.auditActor(
        "CLOSE", closeActor, report.id(), verdict.name() + (safeNote.isBlank() ? "" : " | " + safeNote));

    fireClosed(updated, verdict, staffId, closeActor);

    plugin.notification().onClosed(updated, closeActor);

    plugin.punishment().apply(updated, verdict, closeActor);

    return OpResult.ok(
        MessageKeys.ADMIN_CLOSED,
        Map.of(
            "id", String.valueOf(updated.id()),
            "verdict", plugin.messages().plain(NotificationService.verdictKey(verdict.name()))),
        updated);
  }

  /**
   * Bulk-close several reports with a single verdict, guarded by a configurable cap
   * (roadmap P2#12). Each report is closed through the same path as a single close (repository,
   * status + closed events, reporter/target notification, optional punishment), but the audit
   * trail is one consolidated {@code BULK_CLOSE} entry listing every id, instead of one line per
   * report. The caller enforces {@code reports.bulk-max}; this method also re-checks the cap so
   * the service is safe even when called directly.
   *
   * @param ids the report ids to close; the batch is truncated to the configured cap
   * @param verdict the verdict applied to every report that is not already terminal
   * @param actor the admin performing the action (nullable for the console)
   * @param note an optional close note applied to every report
   * @return an aggregate result with closed / skipped / missing counts
   */
  public OpResult bulkClose(List<Long> ids, Verdict verdict, Player actor, String note) {

    return bulkClose(
        ids,
        verdict,
        actor == null ? new java.util.UUID(0L, 0L) : actor.getUniqueId(),
        actor == null ? "console" : actor.getName(),
        note);
  }

  /** Web console variant of {@link #bulkClose(List, Verdict, Player, String)}. */
  public OpResult bulkClose(
      List<Long> ids, Verdict verdict, UUID staffId, String staffName, String note) {

    if (ids == null || ids.isEmpty() || verdict == null) {

      return OpResult.fail(MessageKeys.ADMIN_BULK_EMPTY, Map.of());
    }

    String safeNote = note == null ? "" : note.trim();

    var validation = validateCloseNote(plugin.validator(), safeNote);

    if (!validation.valid()) {

      return OpResult.fail(
          MessageKeys.GENERAL_INVALID_INPUT,
          Map.of(
              "reason", validation.reason().name().toLowerCase(java.util.Locale.ROOT),
              "word", validation.word()));
    }

    String closeActor = staffName == null || staffName.isBlank() ? "console" : staffName;

    long now = System.currentTimeMillis();

    BulkClosePlan.Plan plan =
        BulkClosePlan.plan(
            plugin.repository(),
            ids,
            plugin.config().reports().bulkMax(),
            verdict,
            staffId,
            closeActor,
            safeNote,
            now);

    List<Report> actuallyClosed = new java.util.ArrayList<>();

    for (Report planned : plan.toClose()) {

      Report current = plugin.repository().get(planned.id()).orElse(null);

      if (current == null || current.isTerminal()) {

        continue;
      }

      // Cancellable ecosystem hook: match the single close path so third-party plugins
      // cannot be bypassed by submitting a batch.
      ReportPreCloseEvent preClose =
          new ReportPreCloseEvent(current, verdict, staffId, closeActor, safeNote);
      try {
        Bukkit.getPluginManager().callEvent(preClose);
      } catch (Throwable ignored) {
        // A misbehaving listener must not break the bulk-close path.
      }
      if (preClose.isCancelled()) {

        continue;
      }

      Report updated = current.withClosed(verdict, staffId, closeActor, safeNote, now);

      update(updated);

      fireStatusChanged(updated, current.status(), updated.status());

      fireClosed(updated, verdict, staffId, closeActor);

      plugin.notification().onClosed(updated, closeActor);

      plugin.punishment().apply(updated, verdict, closeActor);

      actuallyClosed.add(updated);
    }

    int closedCount = actuallyClosed.size();

    int skippedCount = plan.skipped() + (plan.toClose().size() - closedCount);

    fireBulkClosed(
        actuallyClosed,
        verdict,
        closeActor,
        closedCount,
        skippedCount,
        plan.missing());

    // One consolidated audit entry for the whole batch, not one line per report.

    plugin.auditActor(
        "BULK_CLOSE",
        closeActor,
        0L,
        verdict.name()
            + " | closed="
            + closedCount
            + " skipped="
            + skippedCount
            + " missing="
            + plan.missing());

    Map<String, String> placeholders = new java.util.LinkedHashMap<>();

    placeholders.put("closed", String.valueOf(closedCount));

    placeholders.put("skipped", String.valueOf(skippedCount));

    placeholders.put("missing", String.valueOf(plan.missing()));

    placeholders.put("verdict", plugin.messages().plain(NotificationService.verdictKey(verdict.name())));

    if (plan.capped()) {

      placeholders.put("capped", String.valueOf(plugin.config().reports().bulkMax()));
    }

    return OpResult.ok(MessageKeys.ADMIN_BULK_CLOSED, placeholders, null);
  }

  public OpResult reopen(Report report, Player staff) {

    return reopen(report, staff == null ? "console" : staff.getName());
  }

  /** Web console variant of {@link #reopen(Report, Player)}. */
  public OpResult reopen(Report report, String staffName) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    if (!report.isTerminal()) {

      return OpResult.fail(MessageKeys.ADMIN_NOT_CLOSED, Map.of("id", String.valueOf(report.id())));
    }

    Report from = report;

    Report updated = report.withReopened(System.currentTimeMillis());

    update(updated);

    fireStatusChanged(updated, from.status(), updated.status());

    String actor = staffName == null || staffName.isBlank() ? "console" : staffName;

    plugin.auditActor("REOPEN", actor, report.id(), "");

    fireReopened(updated, new java.util.UUID(0L, 0L), actor);

    plugin.notification().onReopened(updated, actor);

    return OpResult.ok(
        MessageKeys.ADMIN_REOPENED, Map.of("id", String.valueOf(updated.id())), updated);
  }

  public OpResult delete(Report report, Player staff) {

    return delete(report, staff == null ? "console" : staff.getName());
  }

  /** Web console variant of {@link #delete(Report, Player)}. */
  public OpResult delete(Report report, String staffName) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    plugin.repository().remove(report.id());

    plugin.persistDelete(report.id());

    plugin.storage().deleteEvidence(report.id());

    plugin.auditActor("DELETE", staffName == null ? "console" : staffName, report.id(), report.targetName());

    fireDeleted(report, staffName == null ? "console" : staffName);

    return OpResult.ok(
        MessageKeys.ADMIN_DELETED, Map.of("id", String.valueOf(report.id())), report);
  }

  public OpResult addNote(Report report, Player staff, String text) {

    return addNote(report, staff == null ? "console" : staff.getName(), text);
  }

  /** Web console variant of {@link #addNote(Report, Player, String)}. */
  public OpResult addNote(Report report, String staffName, String text) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    var validation = plugin.validator().validateNote(text);

    if (!validation.valid()) {

      Map<String, String> placeholders = new LinkedHashMap<>();

      placeholders.put("reason", validation.reason().name().toLowerCase(java.util.Locale.ROOT));

      placeholders.put("word", validation.word());

      return OpResult.fail(MessageKeys.GENERAL_INVALID_INPUT, placeholders);
    }

    int max = plugin.config().security().maxNotesPerReport();

    if (report.notes().size() >= max) {

      return OpResult.fail(MessageKeys.ADMIN_NOTES_FULL, Map.of("limit", String.valueOf(max)));
    }

    String actor = staffName == null || staffName.isBlank() ? "console" : staffName;

    ReportNote note =
        new ReportNote(
            new java.util.UUID(0L, 0L), actor, System.currentTimeMillis(), text.trim());

    Report updated = report.withNote(note, System.currentTimeMillis());

    update(updated);

    plugin.auditActor("NOTE", actor, report.id(), text.trim());

    fireNoteAdded(updated, note);

    return OpResult.ok(
        MessageKeys.ADMIN_NOTE_ADDED, Map.of("id", String.valueOf(updated.id())), updated);
  }

  /**
   * Flushes pending write-ahead log entries into reports.json. Called on
   *
   * <p>plugin disable so the on-disk state is a clean snapshot.
   */
  public void flush() {

    plugin.storage().compactReports();
  }

  /**
   * Adds a message to the report conversation. Staff replies notify the
   *
   * <p>reporter; player replies notify staff. The reporter's own messages are
   *
   * <p>always considered read.
   */
  public OpResult addReply(Report report, Player author, String text, boolean staff) {

    return addReply(
        report,
        author == null ? new java.util.UUID(0L, 0L) : author.getUniqueId(),
        author == null ? "console" : author.getName(),
        text,
        staff);
  }

  /** Web console variant of {@link #addReply(Report, Player, String, boolean)}. */
  public OpResult addReply(Report report, UUID authorId, String authorName, String text, boolean staff) {

    if (report == null) {

      return OpResult.fail(MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));
    }

    PluginConfig.Replies settings = plugin.config().replies();

    if (!settings.enabled()) {

      return OpResult.fail(
          staff ? MessageKeys.ADMIN_REPLY_DISABLED : MessageKeys.REPORT_REPLY_DISABLED, Map.of());
    }

    if (!staff) {

      if (!settings.allowPlayerReplies()) {

        return OpResult.fail(MessageKeys.REPORT_REPLY_NOT_ALLOWED, Map.of());
      }

      if (!report.reporterId().equals(authorId)) {

        return OpResult.fail(
            MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(report.id())));
      }
    }

    var validation = plugin.validator().validateReply(text, settings.maxLength());

    if (!validation.valid()) {

      Map<String, String> placeholders = new LinkedHashMap<>();

      placeholders.put("reason", validation.reason().name().toLowerCase(java.util.Locale.ROOT));

      placeholders.put("word", validation.word());

      placeholders.put("max", String.valueOf(settings.maxLength()));

      return OpResult.fail(MessageKeys.GENERAL_INVALID_INPUT, placeholders);
    }

    if (report.replies().size() >= settings.maxPerReport()) {

      return OpResult.fail(
          staff ? MessageKeys.ADMIN_REPLY_FULL : MessageKeys.REPORT_REPLY_FULL,
          Map.of("limit", String.valueOf(settings.maxPerReport())));
    }

    long now = System.currentTimeMillis();

    String replyActor = authorName == null || authorName.isBlank() ? "console" : authorName;

    ReportReply reply =
        new ReportReply(authorId, replyActor, staff, text.trim(), now);

    Report updated = report.withReply(reply, now);

    if (!staff) {

      updated = updated.withReporterReadAt(now);
    }

    update(updated);

    if (staff) {

      plugin.auditActor("REPLY", replyActor, report.id(), text.trim());

    } else {

      plugin.logNamed(
          com.reportdesk.core.AuditEntry.ActorType.PLAYER,
          authorId,
          replyActor,
          "PLAYER_REPLY",
          report.id(),
          text.trim());
    }

    fireReplyAdded(updated, reply);

    if (settings.notifyOnReply()) {

      plugin.notification().onReply(updated, reply, staff);
    }

    return OpResult.ok(
        staff ? MessageKeys.ADMIN_REPLY_SENT : MessageKeys.REPORT_REPLY_SENT,
        Map.of("id", String.valueOf(updated.id())),
        updated);
  }

  /** Marks staff replies as read for the reporter. Persistence stays async. */
  public void markReporterRead(Report report) {

    if (report == null || report.unreadReplies() <= 0) {

      return;
    }

    update(report.withReporterReadAt(System.currentTimeMillis()));
  }

  public static String messageKey(ReportSubmissionService.SubmitReason reason) {

    return switch (reason) {
      case SUCCESS -> MessageKeys.REPORT_SUCCESS;

      case NOT_READY -> MessageKeys.GENERAL_LOADING;

      case INVALID_TARGET -> MessageKeys.GENERAL_PLAYER_NOT_FOUND;

      case CATEGORY_UNKNOWN -> MessageKeys.REPORT_CATEGORY_UNKNOWN;

      case CATEGORY_DISABLED -> MessageKeys.REPORT_CATEGORY_DISABLED;

      case SELF_REPORT -> MessageKeys.GENERAL_SELF_REPORT;

      case REQUIRES_ONLINE -> MessageKeys.GENERAL_TARGET_OFFLINE;

      case OFFLINE_DISABLED -> MessageKeys.GENERAL_OFFLINE_TARGET_DISABLED;

      case ACCOUNT_TOO_YOUNG -> MessageKeys.REPORT_ACCOUNT_TOO_YOUNG;

      case DETAIL_EMPTY -> MessageKeys.REPORT_DETAIL_REQUIRED;

      case DETAIL_TOO_SHORT -> MessageKeys.REPORT_DETAIL_SHORT;

      case DETAIL_TOO_LONG -> MessageKeys.REPORT_DETAIL_LONG;

      case DETAIL_ILLEGAL -> MessageKeys.GENERAL_INVALID_INPUT;

      case DETAIL_BLOCKED -> MessageKeys.REPORT_DETAIL_BLOCKED;

      case COOLDOWN -> MessageKeys.REPORT_COOLDOWN;

      case DAILY_LIMIT -> MessageKeys.REPORT_DAILY_LIMIT;

      case SAME_TARGET -> MessageKeys.REPORT_SAME_TARGET;

      case DUPLICATE -> MessageKeys.REPORT_DUPLICATE;

      case MAX_OPEN -> MessageKeys.REPORT_MAX_OPEN;

      case CANCELLED -> MessageKeys.GENERAL_CANCELLED;
    };
  }

  private Report finalizeNewReport(Report report, Player onlineTarget) {

    Report updated = applyPriority(report);

    boolean captureEnabled = onlineTarget != null && plugin.config().evidence().enabled();

    Evidence evidence = null;

    if (captureEnabled) {

      if (plugin.taskScheduler().isFolia()) {

        // Reading the target's inventory/location/health is region-bound state: on Folia it must
        // happen on the target's owning region, but the caller is on the reporter's thread
        // (a different region) or the global thread. Defer just this snapshot; priority,
        // notifications and the garbage-report handling below stay synchronous.
        final Report priorityApplied = updated;

        plugin
            .taskScheduler()
            .forEntity(
                onlineTarget,
                () -> {
                  Evidence captured = plugin.evidence().capture(onlineTarget, priorityApplied);

                  if (captured != null) {

                    // This callback runs on the target's region thread, after the submitting
                    // thread has already stored the report and may have auto-closed it (or an
                    // admin may have claimed/closed it). Re-read the CURRENT state and attach
                    // evidence to that, never to the stale priorityApplied snapshot — otherwise
                    // put() here would revert a close/claim back to OPEN.
                    var current = plugin.repository().get(priorityApplied.id());
                    if (current.isEmpty()) {
                      // The report was deleted while evidence capture was in flight; do not
                      // resurrect it. The captured snapshot is still worth keeping on disk.
                      plugin.storage().saveEvidence(captured);
                      return;
                    }

                    Report withEvidence =
                        current.get()
                            .withEvidence(EvidenceMeta.of(captured), System.currentTimeMillis());

                    plugin.repository().put(withEvidence);

                    plugin.storage().saveEvidence(captured);

                    // Persist the merged state too: the evidence meta lives on the report, and
                    // the synchronous path below has already written the pre-evidence version.
                    plugin.persistReport(withEvidence);

                    fireEvidenceCaptured(withEvidence, captured);
                  }
                });
      } else {

        evidence = plugin.evidence().capture(onlineTarget, updated);

        if (evidence != null) {

          updated = updated.withEvidence(EvidenceMeta.of(evidence), System.currentTimeMillis());

          plugin.storage().saveEvidence(evidence);

          fireEvidenceCaptured(updated, evidence);
        }
      }
    }

    plugin.repository().put(updated);

    plugin.persistReport(updated);

    String summary = updated.targetName() + " | " + updated.category();

    if (updated.systemGenerated()) {

      plugin.logSystem("SYSTEM_REPORT", "system", updated.id(), summary);

    } else {

      plugin.logNamed(
          com.reportdesk.core.AuditEntry.ActorType.PLAYER,
          updated.reporterId(),
          updated.reporterName(),
          "REPORT_CREATE",
          updated.id(),
          summary + " | " + updated.reportedFrom());
    }

    // Third-party evidence providers may attach structured facts as staff notes.
    updated = applyEvidenceProviders(updated);

    plugin.notification().onCreated(updated);

    return garbageAutoClose(updated);
  }

  /**
   * Appends facts from registered evidence providers as audit-visible system notes. Each provider
   * is isolated by the registry; IO is never performed on this (main) thread by this method.
   */
  private Report applyEvidenceProviders(Report report) {
    var registry = plugin.evidenceProviders();
    if (registry == null || registry.size() == 0) {
      return report;
    }
    Report result = report;
    long now = System.currentTimeMillis();
    final Report target = result;
    java.util.List<com.reportdesk.core.ReportNote> notes = new java.util.ArrayList<>();
    registry.dispatch(
        provider -> {
          java.util.List<Map.Entry<String, String>> facts;
          try {
            facts = provider.facts(target);
          } catch (Throwable throwable) {
            return; // isolated
          }
          if (facts == null) {
            return;
          }
          for (Map.Entry<String, String> fact : facts) {
            if (fact == null || fact.getKey() == null || fact.getKey().isBlank()) {
              continue;
            }
            String text = "[" + provider.id() + "] " + fact.getKey() + "=" + (fact.getValue() == null ? "" : fact.getValue());
            notes.add(new com.reportdesk.core.ReportNote(
                new java.util.UUID(0L, 0L), "evidence-provider", now, text));
          }
        });
    for (com.reportdesk.core.ReportNote note : notes) {
      result = result.withNote(note, now);
    }
    if (notes.isEmpty()) {
      return report;
    }
    plugin.repository().put(result);
    plugin.persistReport(result);
    return result;
  }

  private Report applyPriority(Report report) {

    PriorityPolicy policy = plugin.config().priorityPolicy();

    ReportPriority categorySeverity =
        plugin
            .config()
            .category(report.category())
            .map(ReportCategory::severity)
            .orElse(ReportPriority.NORMAL);

    int openForTarget = plugin.repository().countOpenForTarget(report.targetName());

    ReportPriority effective = policy.resolve(categorySeverity, openForTarget);

    PluginConfig.SmartPriority smart = plugin.config().smartPriority();

    Report updated = report;

    if (smart.enabled()) {

      // Optional smart layer: score the submission and let the score move the
      // priority (and, below the garbage band, trigger the configured action).

      SmartPriorityPolicy.Evaluation evaluation =
          new SmartPriorityPolicy()
              .evaluate(report, scoreFactors(report), smart, categorySeverity);

      updated = updated.withSmartScore(evaluation.score());

      if (evaluation.garbage()
          && smart.garbageAction() == PluginConfig.SmartPriority.GarbageAction.DEMOTE) {

        effective = ReportPriority.LOW;

      } else if (!evaluation.garbage()) {

        if (evaluation.score() >= smart.urgentScore()) {

          effective = ReportPriority.URGENT;

        } else if (evaluation.score() >= smart.highScore()
            && effective.ordinal() < ReportPriority.HIGH.ordinal()) {

          effective = ReportPriority.HIGH;
        }
      }
    }

    long dueAt = policy.dueAt(effective, report.createdAt());

    updated = updated.withPriority(effective, dueAt, report.createdAt());

    plugin.repository().put(updated);

    return updated;
  }

  /**
   * Secondary-index lookups on the submission hot path; no repository scan and no storage IO. The
   * report being scored has not yet been inserted into the repository, so its reporter's total
   * excludes it exactly as before.
   */
  private SmartPriorityPolicy.Factors scoreFactors(Report report) {

    var repository = plugin.repository();

    return new SmartPriorityPolicy.Factors(
        repository.countByReporter(report.reporterId()),
        repository.countResolvedByReporter(report.reporterId()),
        repository.countOpenForTarget(report.targetName()),
        repository.countResolvedForTarget(report.targetName()));
  }

  /**
   * Closes garbage-band reports automatically when the smart layer is on and the garbage
   * action is AUTO_CLOSE; everything else is persisted asynchronously like every other
   *
   * <p>mutation.
   */
  private Report garbageAutoClose(Report report) {

    PluginConfig.SmartPriority smart = plugin.config().smartPriority();

    if (!smart.enabled()
        || smart.garbageAction() != PluginConfig.SmartPriority.GarbageAction.AUTO_CLOSE
        || report.smartScore() == 0
        || report.smartScore() > smart.garbageScore()) {

      return report;
    }

    long now = System.currentTimeMillis();

    Report closed =
        report.withClosed(
            Verdict.INSUFFICIENT,
            null,
            "system",
            "smart-priority: score " + report.smartScore(),
            now);

    plugin.repository().put(closed);

    plugin.persistReport(closed);

    plugin.logSystem("SMART_GARBAGE_CLOSE", "system", closed.id(), "score=" + closed.smartScore());

    plugin.notification().onClosed(closed, "system");

    return closed;
  }

  private void update(Report report) {

    plugin.repository().put(report);

    plugin.persistReport(report);
  }

  /** Cross-server presence fallback used when {@code network.cross-server-online-check} is on. */
  private NetworkMerger.NetworkPlayer findRemoteTarget(String name, Player onlineLocal) {
    if (onlineLocal != null
        || plugin.network() == null
        || !plugin.network().crossServerOnlineCheckEnabled()) {
      return null;
    }
    return plugin.network().findRemoteOnline(name);
  }

  private void fireSubmitted(Report report, UUID reporterId, String source) {

    try {

      Bukkit.getPluginManager()
          .callEvent(new ReportSubmittedEvent(report, reporterId, source == null ? "" : source));

    } catch (Throwable ignored) {

      // A misbehaving listener must never break the core submission path.
    }
  }

  private void fireStatusChanged(Report report, ReportStatus from, ReportStatus to) {

    try {

      Bukkit.getPluginManager()
          .callEvent(new ReportStatusChangedEvent(report, from, to));

    } catch (Throwable ignored) {

      // A misbehaving listener must never break the admin workflow.
    }
  }

  /** Ecosystem hook: fires after a claim took effect; a throwing listener never breaks it. */
  private void fireClaimed(Report report, UUID staffId, String staffName) {

    try {

      Bukkit.getPluginManager().callEvent(new ReportClaimedEvent(report, staffId, staffName));

    } catch (Throwable ignored) {

      // A misbehaving listener must never break the admin workflow.
    }
  }

  /** Ecosystem hook: fires after a closure took effect; a throwing listener never breaks it. */
  private void fireClosed(Report report, Verdict verdict, UUID staffId, String staffName) {

    try {

      Bukkit.getPluginManager()
          .callEvent(new ReportClosedEvent(report, verdict, staffId, staffName));

    } catch (Throwable ignored) {

      // A misbehaving listener must never break the admin workflow.
    }
  }

  /** Ecosystem hook: fires after the evidence layer captured a snapshot for a new report. */
  private void fireEvidenceCaptured(Report report, Evidence evidence) {

    try {

      Bukkit.getPluginManager()
          .callEvent(new ReportEvidenceCapturedEvent(report, evidence));

    } catch (Throwable ignored) {

      // A misbehaving listener must never break the submission path.
    }
  }

  private void fireReopened(Report report, UUID staffId, String staffName) {
    try {
      Bukkit.getPluginManager().callEvent(new ReportReopenedEvent(report, staffId, staffName));
    } catch (Throwable ignored) {
    }
  }

  private void fireDeleted(Report report, String staffName) {
    try {
      Bukkit.getPluginManager().callEvent(new ReportDeletedEvent(report, staffName));
    } catch (Throwable ignored) {
    }
  }

  private void fireNoteAdded(Report report, com.reportdesk.core.ReportNote note) {
    try {
      Bukkit.getPluginManager().callEvent(new ReportNoteAddedEvent(report, note));
    } catch (Throwable ignored) {
    }
  }

  private void fireReplyAdded(Report report, com.reportdesk.core.ReportReply reply) {
    try {
      Bukkit.getPluginManager().callEvent(new ReportReplyAddedEvent(report, reply));
    } catch (Throwable ignored) {
    }
  }

  private void fireBulkClosed(
      List<Report> closed,
      Verdict verdict,
      String staffName,
      int closedCount,
      int skippedCount,
      int missingCount) {
    try {
      Bukkit.getPluginManager()
          .callEvent(
              new ReportBulkClosedEvent(
                  closed, verdict, staffName, closedCount, skippedCount, missingCount));
    } catch (Throwable ignored) {
    }
  }

  /** Result of running the submit interceptor chain. */
  private record InterceptorOutcome(boolean allowed, String effectiveDetail, String denyMessage) {}

  /**
   * Runs third-party submit interceptors with per-provider exception isolation. The first denial
   * wins; annotations from allow decisions are appended in registration order.
   */
  private InterceptorOutcome runSubmitInterceptors(
      Player reporter, String targetName, String category, String detail, String source) {
    var registry = plugin.submitInterceptors();
    if (registry == null || registry.size() == 0) {
      return new InterceptorOutcome(true, detail, "");
    }

    SubmitInterceptor.Context context =
        new SubmitInterceptor.Context(
            reporter.getUniqueId(),
            reporter.getName(),
            targetName,
            category,
            detail == null ? "" : detail,
            source == null ? "" : source);

    StringBuilder effective = new StringBuilder(detail == null ? "" : detail);
    StringBuilder deny = new StringBuilder();

    registry.dispatch(
        interceptor -> {
          SubmitInterceptor.Decision decision;
          try {
            decision = interceptor.beforeSubmit(context);
          } catch (Throwable throwable) {
            return; // isolated: treat a throwing provider as "allow"
          }
          if (decision == null) {
            return;
          }
          if (!decision.allow()) {
            if (deny.length() == 0 && decision.denyMessage() != null && !decision.denyMessage().isBlank()) {
              deny.append(decision.denyMessage());
            }
          } else if (decision.note() != null && !decision.note().isBlank()) {
            if (effective.length() > 0) {
              effective.append('\n');
            }
            effective.append(decision.note());
          }
        });

    if (deny.length() > 0) {
      return new InterceptorOutcome(false, effective.toString(), deny.toString());
    }
    return new InterceptorOutcome(true, effective.toString(), "");
  }

  /**
   * Optional provenance layer, off by default: when enabled, only the salted SHA-256 of the
   * reporter's IP is attached; the plaintext address never leaves this method.
   */
  private String reporterIpHash(Player reporter) {

    if (!plugin.config().security().ipHashEnabled()) {

      return "";
    }

    java.net.InetSocketAddress remote = reporter.getAddress();

    if (remote == null || remote.getAddress() == null) {

      return "";
    }

    return com.reportdesk.util.IpHasher.hash(
        plugin.config().security().ipHashSalt(), remote.getAddress().getHostAddress());
  }
}
