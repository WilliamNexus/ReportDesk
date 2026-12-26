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
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.nativeform.NativeFormGuards;
import com.reportdesk.nativeform.NativeFormSpec;
import com.reportdesk.nativeform.NativeFormSpec.ButtonSpec;
import com.reportdesk.nativeform.NativeFormSpec.InputSpec;
import com.reportdesk.nativeform.NativeFormSpec.OptionSpec;
import com.reportdesk.nativeform.NativeFormSupport;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Business flows for Minecraft Java 1.21.6+ native custom dialogs (form-style dialogs rendered by
 * Paper's native Dialog API on servers exposing it, Paper 1.21.7+).
 *
 * <p>Provides a native report custom form (target text input, category dropdown, multiline detail
 * input), paginated own-history list/detail/reply, and an admin workbench (paginated queue, detail,
 * claim/release/reopen, verdict + note close form).
 *
 * <p><b>Default-off enhancement (AGENTS.md §5):</b> every public {@code open*} entry point's first
 * statement checks {@link #enabled()}; when off it returns {@code false} immediately with no bridge
 * or repository calls, letting callers fall back to the Inventory GUI or text views.
 *
 * <p><b>Security model:</b> button handlers are bound server-side by button id closure, never
 * resolved from client strings. Every callback re-resolves the online {@link Player}, re-checks
 * permissions (and report ownership for reporter views), validates dropdown values against fixed
 * server-side sets, consumes a per-dialog token once and applies a configurable per-player submit
 * cooldown. State changes all go through {@link ReportService} so persistence, audit and rate limits
 * behave identically to chat/GUI flows.
 */
public final class NativeFormService {

  private static final String BTN_CLOSE_ID = "close";

  /** Fixed close verdicts offered by the native close form (server-side whitelist). */
  private static final Verdict[] CLOSE_VERDICTS = {
    Verdict.RESOLVED, Verdict.REJECTED, Verdict.DUPLICATE, Verdict.INSUFFICIENT
  };

  /** Java usernames are at most 16 characters (protocol constant, not a business threshold). */
  private static final int MAX_USERNAME_LENGTH = 16;

  private final ReportDeskPlugin plugin;
  private final NativeDialogBridge bridge;
  private final NativeFormGuards guards = new NativeFormGuards();
  private final Logger logger;

  public NativeFormService(ReportDeskPlugin plugin, NativeDialogBridge bridge) {
    this.plugin = plugin;
    this.bridge = bridge != null ? bridge : new NativeDialogBridge(plugin.getLogger());
    this.logger = plugin.getLogger();
  }

  public NativeDialogBridge bridge() {
    return bridge;
  }

  public NativeFormGuards guards() {
    return guards;
  }

  /** Single short-circuit switch check for the whole enhancement layer. */
  public boolean enabled() {
    return plugin.config() != null
        && plugin.config().nativeForms() != null
        && plugin.config().nativeForms().enabled();
  }

  /** True when the layer is on and this player's client can render native dialogs. */
  public boolean supportsClient(Player player) {
    if (!enabled()) {
      return false;
    }
    return player != null
        && bridge.supports(player, plugin.config().nativeForms().minClientProtocol());
  }

  /** Drops per-player in-memory cooldown state on quit. */
  public void forget(UUID playerId) {
    if (!enabled()) {
      return;
    }
    guards.forget(playerId);
  }

  // -------------------------------------------------------------------
  // Player: report custom form
  // -------------------------------------------------------------------

  /** Opens the native report form; returns false (no-op) when off, unauthorized or unsupported. */
  public boolean openReportForm(Player player, String presetTarget) {
    if (!enabled()) {
      return false;
    }
    if (player == null || !player.hasPermission("reportdesk.report")) {
      return false;
    }
    if (!bridge.supports(player, plugin.config().nativeForms().minClientProtocol())) {
      return false;
    }
    return renderReportForm(player, presetTarget == null ? "" : presetTarget, null, "");
  }

  private boolean renderReportForm(
      Player player, String target, String selectedCategory, String detail) {
    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    Messages m = plugin.messagesFor(player);

    List<String> categoryIds = enabledCategoryIds();
    String defaultCat = resolveDefaultCategory(categoryIds, selectedCategory);

    List<OptionSpec> options = new ArrayList<>();
    for (String id : categoryIds) {
      String label = NativeFormSupport.escapeMm(plugin.categoryDisplay(id));
      options.add(OptionSpec.of(id, label, id.equals(defaultCat)));
    }

    int detailMax =
        Math.max(
            16,
            Math.min(cfg.inputMaxChars(), plugin.config().security().detailMaxLength()));
    String safeInitialDetail = NativeFormSupport.truncate(detail, detailMax);

    List<InputSpec> inputs = new ArrayList<>();
    inputs.add(
        InputSpec.text(
            "target",
            mm(player, "nativeform.label-target"),
            cfg.textInputWidth(),
            NativeFormSupport.truncate(target, MAX_USERNAME_LENGTH),
            MAX_USERNAME_LENGTH));
    if (!options.isEmpty()) {
      inputs.add(
          InputSpec.singleOption(
              "category", mm(player, "nativeform.label-category"), cfg.textInputWidth(), options));
    }
    if (cfg.multilineDetail()) {
      safeInitialDetail = limitLines(safeInitialDetail, cfg.detailMaxLines());
      inputs.add(
          InputSpec.multiline(
              "detail",
              mm(player, "nativeform.label-detail"),
              cfg.textInputWidth(),
              safeInitialDetail,
              detailMax,
              cfg.detailMaxLines(),
              cfg.detailHeight()));
    } else {
      inputs.add(
          InputSpec.text(
              "detail",
              mm(player, "nativeform.label-detail"),
              cfg.textInputWidth(),
              safeInitialDetail,
              detailMax));
    }

    List<ButtonSpec> buttons =
        List.of(
            new ButtonSpec("submit", mm(player, "nativeform.btn-submit"), "", buttonWidth(cfg)),
            new ButtonSpec("cancel", mm(player, "nativeform.btn-cancel"), "", buttonWidth(cfg)));
    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);

    List<String> body = new ArrayList<>();
    body.add(mm(player, "nativeform.body-report"));

    String formToken = newToken();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    actions.put(
        "submit",
        values -> {
          String inputTarget = str(values.get("target")).trim();
          String inputCategory = str(values.get("category")).trim();
          String inputDetail = str(values.get("detail"));
          runForPlayer(
              player.getUniqueId(),
              () -> {
                Player current = Bukkit.getPlayer(player.getUniqueId());
                if (current == null || !current.hasPermission("reportdesk.report")) {
                  return;
                }
                if (!guards.tryConsume(formToken + ":submit")) {
                  return;
                }
                if (!guards.checkAndMarkCooldown(
                    current.getUniqueId(),
                    plugin.config().nativeForms().submitCooldownMillis(),
                    System.currentTimeMillis())) {
                  current.sendMessage(
                      plugin
                          .messagesFor(current)
                          .prefixed("nativeform.too-fast", Map.of()));
                  return;
                }
                handleReportSubmit(current, inputTarget, inputCategory, inputDetail);
              });
        });
    actions.put(
        "cancel",
        values ->
            runForPlayer(
                player.getUniqueId(),
                () -> {
                  Player current = Bukkit.getPlayer(player.getUniqueId());
                  if (current != null) {
                    current.sendMessage(
                        plugin.messagesFor(current).prefixed(MessageKeys.GENERAL_CANCELLED, Map.of()));
                  }
                }));

    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.form(
            mm(player, "nativeform.title-report"),
            body,
            inputs,
            buttons,
            exit),
        actions,
        cfg);
  }

  private void handleReportSubmit(Player player, String target, String categoryRaw, String detail) {
    if (!enabled()) {
      return;
    }
    Set<String> allowed = new HashSet<>(enabledCategoryIds());
    String categoryId =
        allowed.contains(categoryRaw)
            ? categoryRaw
            : resolveDefaultCategory(new ArrayList<>(allowed), null);

    boolean bypass = player.hasPermission(plugin.config().limits().bypassPermission());
    var result =
        plugin
            .reportService()
            .submit(player, target, categoryId, detail, bypass, List.of(), "native-form");

    Messages m = plugin.messagesFor(player);
    Map<String, String> placeholders = new LinkedHashMap<>(result.placeholders());
    placeholders.put("player", target == null ? "" : target);
    placeholders.put("target", target == null ? "" : target);
    placeholders.put("category", plugin.categoryDisplay(categoryId));
    if (!result.success()) {
      placeholders.putIfAbsent("reason", result.reason().name().toLowerCase(Locale.ROOT));
    }
    player.sendMessage(m.prefixed(ReportService.messageKey(result.reason()), placeholders));

    if (!result.success()) {
      // Preserve the player's typed values and reopen with a fresh one-time token.
      renderReportForm(player, target, categoryId, detail);
      return;
    }

    long reportId = result.report() != null ? result.report().id() : 0L;
    List<ButtonSpec> buttons =
        List.of(
            new ButtonSpec(
                "my-reports", mm(player, "nativeform.btn-my-reports"), "", buttonWidth(plugin.config().nativeForms())));
    ButtonSpec closeBtn = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);
    List<String> body =
        List.of(
            mm(
                player,
                "nativeform.submit-success",
                Map.of("id", String.valueOf(reportId))));
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    actions.put(
        "my-reports",
        values -> runForPlayer(player.getUniqueId(), () -> {
          Player current = Bukkit.getPlayer(player.getUniqueId());
          if (current != null && current.hasPermission("reportdesk.report")) {
            openHistoryForm(current, 1);
          }
        }));
    bridge.show(
        player,
        NativeFormSpec.DialogSpec.menu(
            mm(player, "nativeform.title-report-done"),
            body,
            buttons,
            closeBtn,
            1),
        actions,
        plugin.config().nativeForms());
  }

  // -------------------------------------------------------------------
  // Player: own history list / detail / reply
  // -------------------------------------------------------------------

  public boolean openHistoryForm(Player player) {
    if (!enabled()) {
      return false;
    }
    return openHistoryForm(player, 1);
  }

  public boolean openHistoryForm(Player player, int page) {
    if (!enabled()) {
      return false;
    }
    if (player == null || !player.hasPermission("reportdesk.report")) {
      return false;
    }
    if (!bridge.supports(player, plugin.config().nativeForms().minClientProtocol())) {
      return false;
    }
    if (!plugin.repository().isReady()) {
      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));
      return true;
    }

    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    UUID uuid = player.getUniqueId();
    // Ownership is forced on the server; no client parameter can widen this filter.
    ReportFilter filter = ReportFilter.all().withReporter(uuid);
    int requestedPage = Math.max(1, page);
    Page<Report> result = plugin.repository().page(filter, requestedPage, cfg.listPageSize());

    List<ButtonSpec> buttons = new ArrayList<>();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    for (Report report : result.items()) {
      String buttonId = "item_" + report.id();
      buttons.add(reportEntryButton(player, cfg, report, buttonId));
      final long reportId = report.id();
      final int returnPage = result.page();
      actions.put(
          buttonId,
          values ->
              runForPlayer(
                  uuid,
                  () -> {
                    Player current = Bukkit.getPlayer(uuid);
                    if (current != null && current.hasPermission("reportdesk.report")) {
                      openOwnDetailForm(current, reportId, returnPage);
                    }
                  }));
    }

    if (result.hasPrevious()) {
      final int prev = result.page() - 1;
      buttons.add(
          new ButtonSpec("prev", mm(player, "nativeform.btn-prev"), "", buttonWidth(cfg)));
      actions.put(
          "prev",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.report")) {
              openHistoryForm(current, prev);
            }
          }));
    }
    if (result.hasNext()) {
      final int next = result.page() + 1;
      buttons.add(
          new ButtonSpec("next", mm(player, "nativeform.btn-next"), "", buttonWidth(cfg)));
      actions.put(
          "next",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.report")) {
              openHistoryForm(current, next);
            }
          }));
    }

    List<String> body =
        result.items().isEmpty()
            ? List.of(mm(player, "nativeform.body-empty"))
            : List.of(
                mm(
                    player,
                    "nativeform.body-history",
                    Map.of(
                        "page", String.valueOf(result.page()),
                        "total", String.valueOf(result.totalPages()),
                        "count", String.valueOf(result.totalItems()))));

    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);
    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.menu(
            mm(
                player,
                "nativeform.title-history",
                Map.of(
                    "page", String.valueOf(result.page()),
                    "total", String.valueOf(result.totalPages()))),
            body,
            buttons,
            exit,
            cfg.menuColumns()),
        actions,
        cfg);
  }

  public boolean openOwnDetailForm(Player player, long reportId) {
    if (!enabled()) {
      return false;
    }
    return openOwnDetailForm(player, reportId, 1);
  }

  private boolean openOwnDetailForm(Player player, long reportId, int returnPage) {
    if (!enabled()) {
      return false;
    }
    if (player == null || !player.hasPermission("reportdesk.report")) {
      return false;
    }
    if (!bridge.supports(player, plugin.config().nativeForms().minClientProtocol())) {
      return false;
    }
    Report report = plugin.repository().get(reportId).orElse(null);
    if (report == null || !player.getUniqueId().equals(report.reporterId())) {
      sendReportNotFound(player, reportId);
      return true;
    }

    plugin.logPlayerView("REPORT_VIEW", player, report.id(), "native-form");
    plugin.reportService().markReporterRead(report);

    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    Messages m = plugin.messagesFor(player);

    List<String> body = new ArrayList<>();
    body.add(line(m.plain(MessageKeys.GENERAL_TARGET, Map.of()), report.targetName()));
    body.add(
        line(
            m.plain(MessageKeys.GENERAL_CATEGORY, Map.of()),
            plugin.categoryDisplay(report.category())));
    body.add(line(m.plain(MessageKeys.GENERAL_STATUS, Map.of()), statusLabel(m, report)));
    if (!report.verdict().isBlank()) {
      body.add(
          line(
              m.plain(MessageKeys.GENERAL_VERDICT, Map.of()),
              m.plain(NotificationService.verdictKey(report.verdict()), Map.of())));
    }
    if (!report.closeNote().isBlank()) {
      body.add(
          line(
              m.plain(MessageKeys.GENERAL_CLOSE_NOTE, Map.of()),
              NativeFormSupport.truncate(report.closeNote(), cfg.bodyMaxChars())));
    }
    body.add(line(m.plain(MessageKeys.GENERAL_CREATED, Map.of()), TimeText.absolute(report.createdAt(), m)));
    if (!report.detail().isBlank()) {
      body.add(
          line(
              m.plain(MessageKeys.GENERAL_DETAIL, Map.of()),
              NativeFormSupport.truncate(report.detail(), cfg.bodyMaxChars())));
    }

    List<ButtonSpec> buttons = new ArrayList<>();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    UUID uuid = player.getUniqueId();

    if (plugin.config().replies().enabled()
        && plugin.config().replies().allowPlayerReplies()) {
      buttons.add(
          new ButtonSpec("reply", mm(player, "nativeform.btn-reply"), "", buttonWidth(cfg)));
      actions.put(
          "reply",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.report")) {
              renderReplyForm(current, reportId, false, returnPage, "");
            }
          }));
    }

    buttons.add(new ButtonSpec("back", mm(player, "nativeform.btn-back"), "", buttonWidth(cfg)));
    actions.put(
        "back",
        values -> runForPlayer(uuid, () -> {
          Player current = Bukkit.getPlayer(uuid);
          if (current != null && current.hasPermission("reportdesk.report")) {
            openHistoryForm(current, returnPage);
          }
        }));

    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);
    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.menu(
            mm(player, "nativeform.title-own-detail", Map.of("id", String.valueOf(reportId))),
            body,
            buttons,
            exit,
            cfg.menuColumns()),
        actions,
        cfg);
  }

  // -------------------------------------------------------------------
  // Admin: queue, detail, close form, actions
  // -------------------------------------------------------------------

  public boolean openAdminQueueForm(Player player) {
    if (!enabled()) {
      return false;
    }
    return openAdminQueueForm(player, ReportFilter.unclosed(), 1);
  }

  public boolean openAdminQueueForm(Player player, ReportFilter filter, int page) {
    if (!enabled()) {
      return false;
    }
    if (player == null || !player.hasPermission("reportdesk.admin")) {
      return false;
    }
    if (!bridge.supports(player, plugin.config().nativeForms().minClientProtocol())) {
      return false;
    }
    if (!plugin.repository().isReady()) {
      player.sendMessage(plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_LOADING, Map.of()));
      return true;
    }

    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    UUID uuid = player.getUniqueId();
    ReportFilter effective = filter == null ? ReportFilter.unclosed() : filter;
    Page<Report> result =
        plugin.repository().page(effective, Math.max(1, page), cfg.listPageSize());

    List<ButtonSpec> buttons = new ArrayList<>();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    for (Report report : result.items()) {
      String buttonId = "item_" + report.id();
      buttons.add(reportEntryButton(player, cfg, report, buttonId));
      final long reportId = report.id();
      final int returnPage = result.page();
      actions.put(
          buttonId,
          values ->
              runForPlayer(
                  uuid,
                  () -> {
                    Player current = Bukkit.getPlayer(uuid);
                    if (current != null && current.hasPermission("reportdesk.admin")) {
                      openAdminDetailForm(current, reportId, returnPage);
                    }
                  }));
    }

    if (result.hasPrevious()) {
      final int prev = result.page() - 1;
      buttons.add(
          new ButtonSpec("prev", mm(player, "nativeform.btn-prev"), "", buttonWidth(cfg)));
      actions.put(
          "prev",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.admin")) {
              openAdminQueueForm(current, effective, prev);
            }
          }));
    }
    if (result.hasNext()) {
      final int next = result.page() + 1;
      buttons.add(
          new ButtonSpec("next", mm(player, "nativeform.btn-next"), "", buttonWidth(cfg)));
      actions.put(
          "next",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.admin")) {
              openAdminQueueForm(current, effective, next);
            }
          }));
    }

    List<String> body =
        result.items().isEmpty()
            ? List.of(mm(player, "nativeform.body-empty"))
            : List.of(
                mm(
                    player,
                    "nativeform.body-admin-queue",
                    Map.of(
                        "page", String.valueOf(result.page()),
                        "total", String.valueOf(result.totalPages()),
                        "count", String.valueOf(result.totalItems()))));

    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);
    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.menu(
            mm(
                player,
                "nativeform.title-admin-queue",
                Map.of(
                    "page", String.valueOf(result.page()),
                    "total", String.valueOf(result.totalPages()))),
            body,
            buttons,
            exit,
            cfg.menuColumns()),
        actions,
        cfg);
  }

  public boolean openAdminDetailForm(Player player, long reportId) {
    if (!enabled()) {
      return false;
    }
    return openAdminDetailForm(player, reportId, 1);
  }

  public boolean openAdminDetailForm(Player player, long reportId, int returnPage) {
    if (!enabled()) {
      return false;
    }
    if (player == null || !player.hasPermission("reportdesk.admin")) {
      return false;
    }
    if (!bridge.supports(player, plugin.config().nativeForms().minClientProtocol())) {
      return false;
    }
    Report report = plugin.repository().get(reportId).orElse(null);
    if (report == null) {
      sendReportNotFound(player, reportId);
      return true;
    }

    plugin.logPlayerView("REPORT_ADMIN_VIEW", player, report.id(), "native-form");

    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    Messages m = plugin.messagesFor(player);
    List<String> body = adminDetailBody(player, report);

    List<ButtonSpec> buttons = new ArrayList<>();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    UUID uuid = player.getUniqueId();

    if (report.status() == ReportStatus.OPEN) {
      buttons.add(
          new ButtonSpec("claim", mm(player, "nativeform.btn-claim"), "", buttonWidth(cfg)));
      actions.put(
          "claim",
          adminActionHandler(uuid, reportId, returnPage, "claim", "reportdesk.admin", (current, latest) -> {
            var result = plugin.reportService().claim(latest, current);
            sendOpResult(current, result, reportId);
          }));
    }
    if (report.status() == ReportStatus.CLAIMED) {
      buttons.add(
          new ButtonSpec("release", mm(player, "nativeform.btn-release"), "", buttonWidth(cfg)));
      actions.put(
          "release",
          adminActionHandler(uuid, reportId, returnPage, "release", "reportdesk.admin", (current, latest) -> {
            var result = plugin.reportService().release(latest, current);
            sendOpResult(current, result, reportId);
          }));
    }
    if (!report.isTerminal() && player.hasPermission("reportdesk.admin.close")) {
      buttons.add(
          new ButtonSpec("close", mm(player, "nativeform.btn-close-report"), "", buttonWidth(cfg)));
      actions.put(
          "close",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.admin.close")) {
              renderCloseForm(current, reportId, returnPage, "");
            }
          }));
    }
    if (report.isTerminal() && player.hasPermission("reportdesk.admin.close")) {
      buttons.add(
          new ButtonSpec("reopen", mm(player, "nativeform.btn-reopen"), "", buttonWidth(cfg)));
      actions.put(
          "reopen",
          adminActionHandler(uuid, reportId, returnPage, "reopen", "reportdesk.admin.close", (current, latest) -> {
            var result = plugin.reportService().reopen(latest, current);
            sendOpResult(current, result, reportId);
          }));
    }
    if (plugin.config().replies().enabled()) {
      buttons.add(
          new ButtonSpec("reply", mm(player, "nativeform.btn-reply"), "", buttonWidth(cfg)));
      actions.put(
          "reply",
          values -> runForPlayer(uuid, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current != null && current.hasPermission("reportdesk.admin")) {
              renderReplyForm(current, reportId, true, returnPage, "");
            }
          }));
    }

    buttons.add(
        new ButtonSpec("chat-info", mm(player, "nativeform.btn-chat-detail"), "", buttonWidth(cfg)));
    actions.put(
        "chat-info",
        values -> runForPlayer(uuid, () -> {
          Player current = Bukkit.getPlayer(uuid);
          if (current != null && current.hasPermission("reportdesk.admin")) {
            Report latest = plugin.repository().get(reportId).orElse(report);
            plugin.view().sendInfo(current, latest);
          }
        }));

    buttons.add(
        new ButtonSpec(
            "back-queue", mm(player, "nativeform.btn-back-queue"), "", buttonWidth(cfg)));
    actions.put(
        "back-queue",
        values -> runForPlayer(uuid, () -> {
          Player current = Bukkit.getPlayer(uuid);
          if (current != null && current.hasPermission("reportdesk.admin")) {
            openAdminQueueForm(current, ReportFilter.unclosed(), returnPage);
          }
        }));

    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);
    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.menu(
            mm(player, "nativeform.title-admin-detail", Map.of("id", String.valueOf(reportId))),
            body,
            buttons,
            exit,
            cfg.menuColumns()),
        actions,
        cfg);
  }

  private boolean renderCloseForm(
      Player player, long reportId, int returnPage, String savedNote) {
    if (!enabled() || !player.hasPermission("reportdesk.admin.close")) {
      return false;
    }
    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    Messages m = plugin.messagesFor(player);

    List<OptionSpec> options = new ArrayList<>();
    for (int i = 0; i < CLOSE_VERDICTS.length; i++) {
      Verdict v = CLOSE_VERDICTS[i];
      options.add(
          OptionSpec.of(
              v.name(),
              NativeFormSupport.escapeMm(m.plain(NotificationService.verdictKey(v.name()), Map.of())),
              i == 0));
    }

    int noteMax = Math.max(16, Math.min(cfg.inputMaxChars(), plugin.config().security().noteMaxLength()));
    List<InputSpec> inputs = new ArrayList<>();
    inputs.add(
        InputSpec.singleOption(
            "verdict", mm(player, "nativeform.label-verdict"), cfg.textInputWidth(), options));
    String initialNote = NativeFormSupport.truncate(savedNote, noteMax);
    if (cfg.multilineDetail()) {
      initialNote = limitLines(initialNote, cfg.detailMaxLines());
      inputs.add(
          InputSpec.multiline(
              "note",
              mm(player, "nativeform.label-close-note"),
              cfg.textInputWidth(),
              initialNote,
              noteMax,
              cfg.detailMaxLines(),
              cfg.detailHeight()));
    } else {
      inputs.add(
          InputSpec.text(
              "note",
              mm(player, "nativeform.label-close-note"),
              cfg.textInputWidth(),
              initialNote,
              noteMax));
    }

    List<ButtonSpec> buttons =
        List.of(
            new ButtonSpec(
                "confirm", mm(player, "nativeform.btn-confirm-close"), "", buttonWidth(cfg)),
            new ButtonSpec("back", mm(player, "nativeform.btn-back"), "", buttonWidth(cfg)));
    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);

    String formToken = newToken();
    UUID uuid = player.getUniqueId();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    actions.put(
        "confirm",
        values -> {
          String rawVerdict = str(values.get("verdict"));
          String note = str(values.get("note")).trim();
          runForPlayer(
              uuid,
              () -> {
                Player current = Bukkit.getPlayer(uuid);
                if (current == null || !current.hasPermission("reportdesk.admin.close")) {
                  return;
                }
                if (!guards.tryConsume(formToken + ":close")) {
                  return;
                }
                Report latest = plugin.repository().get(reportId).orElse(null);
                if (latest == null) {
                  sendReportNotFound(current, reportId);
                  return;
                }
                Verdict verdict = matchVerdict(rawVerdict);
                if (verdict == null) {
                  current.sendMessage(
                      plugin
                          .messagesFor(current)
                          .prefixed(MessageKeys.GENERAL_INVALID_VERDICT, Map.of()));
                  renderCloseForm(current, reportId, returnPage, note);
                  return;
                }
                var result = plugin.reportService().close(latest, verdict, current, note);
                Map<String, String> placeholders =
                    new LinkedHashMap<>(result.placeholders());
                placeholders.putIfAbsent("id", String.valueOf(latest.id()));
                placeholders.putIfAbsent(
                    "verdict",
                    plugin.messagesFor(current).plain(NotificationService.verdictKey(verdict.name()), Map.of()));
                current.sendMessage(
                    plugin.messagesFor(current).prefixed(result.messageKey(), placeholders));
                openAdminDetailForm(current, reportId, returnPage);
              });
        });
    actions.put(
        "back",
        values -> runForPlayer(uuid, () -> {
          Player current = Bukkit.getPlayer(uuid);
          if (current != null && current.hasPermission("reportdesk.admin")) {
            openAdminDetailForm(current, reportId, returnPage);
          }
        }));

    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.form(
            mm(player, "nativeform.title-close-report", Map.of("id", String.valueOf(reportId))),
            List.of(mm(player, "nativeform.body-close-report", Map.of("id", String.valueOf(reportId)))),
            inputs,
            buttons,
            exit),
        actions,
        cfg);
  }

  // -------------------------------------------------------------------
  // Shared reply form (reporter replies on own detail, staff replies on admin detail)
  // -------------------------------------------------------------------

  private boolean renderReplyForm(
      Player player, long reportId, boolean staff, int returnPage, String savedText) {
    if (!enabled()) {
      return false;
    }
    if (staff && !player.hasPermission("reportdesk.admin")) {
      return false;
    }
    if (!staff && (!player.hasPermission("reportdesk.report")
        || !plugin.config().replies().enabled()
        || !plugin.config().replies().allowPlayerReplies())) {
      return false;
    }
    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    int maxLength =
        Math.max(16, Math.min(cfg.inputMaxChars(), plugin.config().replies().maxLength()));
    String initial = NativeFormSupport.truncate(savedText, maxLength);
    if (cfg.multilineDetail()) {
      initial = limitLines(initial, cfg.detailMaxLines());
    }

    InputSpec input =
        cfg.multilineDetail()
            ? InputSpec.multiline(
                "reply",
                mm(player, "nativeform.label-reply"),
                cfg.textInputWidth(),
                initial,
                maxLength,
                cfg.detailMaxLines(),
                cfg.detailHeight())
            : InputSpec.text(
                "reply",
                mm(player, "nativeform.label-reply"),
                cfg.textInputWidth(),
                initial,
                maxLength);

    List<ButtonSpec> buttons =
        List.of(
            new ButtonSpec("send", mm(player, "nativeform.btn-send-reply"), "", buttonWidth(cfg)),
            new ButtonSpec("back", mm(player, "nativeform.btn-back"), "", buttonWidth(cfg)));
    ButtonSpec exit = new ButtonSpec(BTN_CLOSE_ID, mm(player, "nativeform.btn-close"), "", 120);

    String formToken = newToken();
    UUID uuid = player.getUniqueId();
    Map<String, NativeDialogBridge.ButtonHandler> actions = new LinkedHashMap<>();
    actions.put(
        "send",
        values -> {
          String text = str(values.get("reply"));
          runForPlayer(
              uuid,
              () -> {
                Player current = Bukkit.getPlayer(uuid);
                if (current == null) {
                  return;
                }
                if (staff && !current.hasPermission("reportdesk.admin")) {
                  return;
                }
                if (!staff && !current.hasPermission("reportdesk.report")) {
                  return;
                }
                if (!guards.tryConsume(formToken + ":reply")) {
                  return;
                }
                Report latest = plugin.repository().get(reportId).orElse(null);
                if (latest == null || (!staff && !uuid.equals(latest.reporterId()))) {
                  sendReportNotFound(current, reportId);
                  return;
                }
                var result = plugin.reportService().addReply(latest, current, text, staff);
                current.sendMessage(
                    plugin
                        .messagesFor(current)
                        .prefixed(result.messageKey(), result.placeholders()));
                if (result.success()) {
                  if (staff) {
                    openAdminDetailForm(current, reportId, returnPage);
                  } else {
                    openOwnDetailForm(current, reportId, returnPage);
                  }
                } else {
                  renderReplyForm(current, reportId, staff, returnPage, text);
                }
              });
        });
    actions.put(
        "back",
        values -> runForPlayer(uuid, () -> {
          Player current = Bukkit.getPlayer(uuid);
          if (current == null) {
            return;
          }
          if (staff && current.hasPermission("reportdesk.admin")) {
            openAdminDetailForm(current, reportId, returnPage);
          } else if (!staff && current.hasPermission("reportdesk.report")) {
            openOwnDetailForm(current, reportId, returnPage);
          }
        }));

    return bridge.show(
        player,
        NativeFormSpec.DialogSpec.form(
            mm(player, "nativeform.title-reply", Map.of("id", String.valueOf(reportId))),
            List.of(),
            List.of(input),
            buttons,
            exit),
        actions,
        cfg);
  }

  // -------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------

  @FunctionalInterface
  private interface ReportAction {
    void run(Player current, Report latest);
  }

  private NativeDialogBridge.ButtonHandler adminActionHandler(
      UUID staffUuid, long reportId, int returnPage, String actionId, String permission, ReportAction body) {
    String token = newToken() + ":" + actionId;
    return values ->
        runForPlayer(
            staffUuid,
            () -> {
              Player current = Bukkit.getPlayer(staffUuid);
              if (current == null || !current.hasPermission(permission)) {
                return;
              }
              if (!guards.tryConsume(token)) {
                return;
              }
              Report latest = plugin.repository().get(reportId).orElse(null);
              if (latest == null) {
                sendReportNotFound(current, reportId);
                return;
              }
              body.run(current, latest);
              openAdminDetailForm(current, reportId, returnPage);
            });
  }

  private void sendOpResult(Player player, ReportService.OpResult result, long reportId) {
    Map<String, String> placeholders = new LinkedHashMap<>(result.placeholders());
    placeholders.putIfAbsent("id", String.valueOf(reportId));
    player.sendMessage(plugin.messagesFor(player).prefixed(result.messageKey(), placeholders));
  }

  private void sendReportNotFound(Player player, long reportId) {
    player.sendMessage(
        plugin
            .messagesFor(player)
            .prefixed(
                MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId))));
  }

  private ButtonSpec reportEntryButton(
      Player player, PluginConfig.NativeForms cfg, Report report, String buttonId) {
    String status = statusLabel(plugin.messagesFor(player), report);
    String label =
        mm(
            player,
            "nativeform.btn-report-entry",
            Map.of(
                "id", String.valueOf(report.id()),
                "target", report.targetName(),
                "status", status));
    String tooltip =
        "<gray>"
            + NativeFormSupport.escapeMm(plugin.categoryDisplay(report.category()))
            + " · "
            + NativeFormSupport.escapeMm(report.targetName())
            + "</gray>";
    return new ButtonSpec(buttonId, label, tooltip, buttonWidth(cfg));
  }

  private List<String> adminDetailBody(Player player, Report report) {
    PluginConfig.NativeForms cfg = plugin.config().nativeForms();
    Messages m = plugin.messagesFor(player);
    List<String> lines = new ArrayList<>();
    lines.add(line(m.plain(MessageKeys.GENERAL_TARGET, Map.of()), report.targetName()));
    lines.add(line(m.plain(MessageKeys.GENERAL_REPORTER, Map.of()), report.reporterName()));
    lines.add(
        line(
            m.plain(MessageKeys.GENERAL_CATEGORY, Map.of()),
            plugin.categoryDisplay(report.category())));
    lines.add(line(m.plain(MessageKeys.GENERAL_STATUS, Map.of()), statusLabel(m, report)));
    lines.add(
        line(
            m.plain(MessageKeys.GENERAL_PRIORITY, Map.of()),
            m.plain(NotificationService.priorityKey(report.priority()), Map.of())));
    if (!report.claimedByName().isBlank()) {
      lines.add(line(m.plain("nativeform.label-claimed-by", Map.of()), report.claimedByName()));
    }
    if (!report.verdict().isBlank()) {
      lines.add(
          line(
              m.plain(MessageKeys.GENERAL_VERDICT, Map.of()),
              m.plain(NotificationService.verdictKey(report.verdict()), Map.of())));
    }
    if (!report.closeNote().isBlank()) {
      lines.add(
          line(
              m.plain(MessageKeys.GENERAL_CLOSE_NOTE, Map.of()),
              NativeFormSupport.truncate(report.closeNote(), cfg.bodyMaxChars())));
    }
    if (report.targetServer() != null && !report.targetServer().isBlank()) {
      lines.add(line(m.plain(MessageKeys.GENERAL_TARGET_SERVER, Map.of()), report.targetServer()));
    }
    lines.add(line(m.plain(MessageKeys.GENERAL_CREATED, Map.of()), TimeText.absolute(report.createdAt(), m)));
    if (!report.detail().isBlank()) {
      lines.add(
          line(
              m.plain(MessageKeys.GENERAL_DETAIL, Map.of()),
              NativeFormSupport.truncate(report.detail(), cfg.bodyMaxChars())));
    }
    return lines;
  }

  private String line(String label, String value) {
    return "<gray>"
        + NativeFormSupport.escapeMm(label)
        + ":</gray> <white>"
        + NativeFormSupport.escapeMm(value)
        + "</white>";
  }

  private String statusLabel(Messages m, Report report) {
    return m.plain(NotificationService.statusKey(report.status()), Map.of());
  }

  private List<String> enabledCategoryIds() {
    List<String> ids = new ArrayList<>();
    for (ReportCategory category :
        plugin.config().categories().stream()
            .filter(ReportCategory::enabled)
            .sorted(
                Comparator.comparingInt(ReportCategory::priority)
                    .reversed()
                    .thenComparing(ReportCategory::id))
            .toList()) {
      ids.add(category.id());
    }
    return ids;
  }

  private String resolveDefaultCategory(List<String> ids, String preferred) {
    if (preferred != null && !preferred.isBlank() && ids.contains(preferred)) {
      return preferred;
    }
    String configured = plugin.config().defaultCategory();
    if (ids.contains(configured)) {
      return configured;
    }
    return ids.isEmpty() ? configured : ids.get(0);
  }

  private static Verdict matchVerdict(String raw) {
    if (raw == null) {
      return null;
    }
    for (Verdict v : CLOSE_VERDICTS) {
      if (v.name().equals(raw)) {
        return v;
      }
    }
    return null;
  }

  private static String limitLines(String text, int maxLines) {
    if (text == null || maxLines <= 0) {
      return text == null ? "" : text;
    }
    int allowedBreaks = maxLines - 1;
    StringBuilder out = new StringBuilder(text.length());
    int breaks = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\n' || c == '\r') {
        if (breaks >= allowedBreaks) {
          out.append(' ');
          continue;
        }
        if (c == '\n' || i + 1 >= text.length() || text.charAt(i + 1) != '\n') {
          breaks++;
        }
      }
      out.append(c);
    }
    return out.toString();
  }

  /** Renders raw lang MiniMessage with MiniMessage-escaped placeholders (preserves tag styling). */
  private String mm(Player player, String key) {
    return mm(player, key, Map.of());
  }

  private String mm(Player player, String key, Map<String, String> placeholders) {
    Messages m = plugin.messagesFor(player);
    String template = m.raw(key);
    if (template == null || template.equals(key)) {
      return NativeFormSupport.escapeMm(m.plain(key, placeholders));
    }
    String result = template;
    for (Map.Entry<String, String> entry : placeholders.entrySet()) {
      String value = entry.getValue() == null ? "" : entry.getValue();
      result = result.replace("%" + entry.getKey() + "%", NativeFormSupport.escapeMm(value));
    }
    return result;
  }

  private static int buttonWidth(PluginConfig.NativeForms cfg) {
    return Math.min(400, Math.max(120, cfg.textInputWidth()));
  }

  private static String newToken() {
    return UUID.randomUUID().toString();
  }

  private static String str(Object value) {
    return value == null ? "" : String.valueOf(value);
  }

  private void runForPlayer(UUID uuid, Runnable body) {
    plugin.taskScheduler().forPlayer(uuid, body);
  }
}
