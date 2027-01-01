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

package com.reportdesk.gui;

import static com.reportdesk.gui.GuiService.*;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.service.NotificationService;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Player-owned report history, detail and reply panels plus their click handlers. */
final class PlayerHistoryGui {

  private final GuiService gui;

  PlayerHistoryGui(GuiService gui) {

    this.gui = gui;
  }

  // ---------------------------------------------------------------------

  // Player report history (view-only: players can never modify or delete
  // their own reports from these screens; only staff actions exist on the
  // admin side, all of which are permission-gated elsewhere)

  // ---------------------------------------------------------------------

  /** The filter every history screen works with: always restricted to one player's own reports. */
  ReportFilter ownBaseFilter(Player player) {
    gui.setViewer(player);

    return ReportFilter.all().withReporter(player.getUniqueId());
  }

  /** Opens the player's report history list with the given status/category/sort filter. */
  public void openHistory(Player player, ReportFilter filter, int requestedPage) {
    gui.setViewer(player);

    if (!gui.plugin.config().gui().enabled()) {

      gui.send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    if (!gui.plugin.repository().isReady()) {

      gui.send(player, MessageKeys.GENERAL_LOADING, Map.of());

      return;
    }

    renderHistoryList(player, (filter == null ? ReportFilter.all() : filter), requestedPage);
  }

  void renderHistoryList(Player player, ReportFilter filter, int requestedPage) {
    gui.setViewer(player);

    // The reporter restriction is forced here regardless of the incoming
    // filter, so a tampered or stale filter can never leak other players' data.
    ReportFilter effective = filter.withReporter(player.getUniqueId());

    HistoryState state =
        gui.historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    state.filter = effective;

    state.page = Math.max(1, requestedPage);

    int pageSize = Math.min(gui.plugin.config().reports().guiPageSize(), listCapacity());

    Page<Report> page = gui.plugin.repository().page(effective, state.page, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.historyList(effective, page.page());

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("page", String.valueOf(page.page()));

    placeholders.put("pages", String.valueOf(page.totalPages()));

    placeholders.put("total", String.valueOf(page.totalItems()));

    placeholders.put("filter", gui.plugin.view().filterLabel(effective, gui.currentMessages()));

    List<Report> own = gui.plugin.repository().byReporter(player.getUniqueId());

    int open = 0;

    int unread = 0;

    for (Report report : own) {

      if (report.isOpen()) {

        open++;
      }

      unread += report.unreadReplies();
    }

    placeholders.put("open", String.valueOf(open));

    placeholders.put("closed", String.valueOf(own.size() - open));

    placeholders.put("unread", String.valueOf(unread));

    Inventory inventory = gui.create(holder, MessageKeys.GUI_HISTORY_TITLE, Map.of("page", String.valueOf(page.page()), "pages", String.valueOf(page.totalPages()), "total", String.valueOf(page.totalItems())));

    gui.header(
        inventory,
        Material.BOOK,
        MessageKeys.GUI_HISTORY_HEADER_NAME,
        gui.currentMessages().components(MessageKeys.GUI_HISTORY_HEADER_LORE, placeholders));

    inventory.setItem(
        TOP_LEFT_SLOT,
        gui.item(
            Material.HOPPER,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_NAME, Map.of("status", gui.plugin.view().filterLabel(effective, gui.currentMessages()))),
            gui.currentMessages().components(MessageKeys.GUI_FILTER_LORE, Map.of("status", gui.plugin.view().filterLabel(effective, gui.currentMessages())))));

    inventory.setItem(
        TOP_RIGHT_SLOT,
        gui.item(
            Material.COMPASS,
            gui.currentMessages().component(MessageKeys.GUI_SEARCH_NAME),
            gui.currentMessages().components(MessageKeys.GUI_SEARCH_LORE)));

    int index = 0;

    for (Report report : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      holder.putReportId(slot, report.id());

      inventory.setItem(
          slot,
          gui.item(
              gui.statusMaterial(report.status()),
              gui.plugin
                  .messages()
                  .component(
                      MessageKeys.GUI_HISTORY_ITEM_NAME,
                      Map.of("id", String.valueOf(report.id()), "target", report.targetName())),
              gui.plugin
                  .messages()
                  .components(
                      MessageKeys.GUI_HISTORY_ITEM_LORE,
                      historyItemPlaceholders(report))));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(Material.PAPER, gui.currentMessages().component(MessageKeys.REPORT_OWN_EMPTY), List.of()));
    }

    gui.backButton(inventory);

    gui.refreshButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  Map<String, String> historyItemPlaceholders(Report report) {

    Messages messages = gui.currentMessages();

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put(
        "status", messages.plain(NotificationService.statusKey(report.status())));

    placeholders.put("category", gui.plugin.categoryDisplay(report.category()));

    placeholders.put("time", TimeText.absolute(report.createdAt(), messages));

    placeholders.put(
        "verdict",
        report.isTerminal()
            ? messages.plain(NotificationService.verdictKey(report.verdict()))
            : messages.plain(NotificationService.statusKey(report.status())));

    placeholders.put("replies", String.valueOf(report.replies().size()));

    placeholders.put("unread", String.valueOf(report.unreadReplies()));

    return placeholders;
  }

  void openHistoryFilter(Player player, int requestedPage) {
    gui.setViewer(player);

    HistoryState state =
        gui.historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    ReportFilter effective = state.filter == null ? ownBaseFilter(player) : state.filter;

    int pageSize = Math.min(gui.plugin.config().reports().guiPageSize(), listCapacity());

    Page<Report> page = gui.plugin.repository().page(effective, requestedPage, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.historyFilter(effective, page.page());

    Inventory inventory =
        gui.create(
            holder,
            MessageKeys.GUI_HISTORY_FILTER_TITLE,
            Map.of("page", String.valueOf(page.page()), "pages", String.valueOf(page.totalPages())));

    Map<String, String> filterPlaceholders =
        Map.of("status", gui.plugin.view().filterLabel(effective, gui.currentMessages()));

    inventory.setItem(
        TOP_LEFT_SLOT,
        gui.item(
            Material.BOOK,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_NAME, filterPlaceholders),
            gui.currentMessages().components(MessageKeys.GUI_FILTER_LORE, filterPlaceholders)));

    gui.header(
        inventory,
        Material.HOPPER,
        MessageKeys.GUI_HISTORY_HEADER_NAME,
        gui.currentMessages().components(MessageKeys.GUI_HISTORY_HEADER_LORE, historySummary(player)));

    for (int index = 0; index < FILTER_STATUSES.length; index++) {

      ReportStatus status = FILTER_STATUSES[index];

      int slot = FILTER_STATUS_START + index;

      boolean selected =
          status == null
              ? effective.statuses().isEmpty()
              : effective.statuses().contains(status);

      List<String> lore = new ArrayList<>(gui.components(MessageKeys.GUI_FILTER_STATUS_LORE));

      if (selected) {

        lore.add(gui.component(MessageKeys.GUI_FILTER_SELECTED));
      }

      inventory.setItem(
          slot,
          gui.item(
              status == null ? Material.NETHER_STAR : gui.statusMaterial(status),
              status == null
                  ? gui.component(MessageKeys.STATUS_ALL)
                  : gui.component(NotificationService.statusKey(status)),
              lore));
    }

    String category =
        effective.category().isBlank()
            ? gui.currentMessages().plain(MessageKeys.GUI_FILTER_ALL_CATEGORIES)
            : gui.plugin.categoryDisplay(effective.category());

    inventory.setItem(
        FILTER_CATEGORY_SLOT,
        gui.item(
            Material.CHEST,
            gui.plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_CATEGORY_NAME, Map.of("category", category)),
            gui.components(MessageKeys.GUI_FILTER_CATEGORY_LORE)));

    String sort =
        switch (effective.sort()) {
          case OLDEST -> gui.currentMessages().plain(MessageKeys.GUI_FILTER_SORT_OLDEST);

          case PRIORITY -> gui.currentMessages().plain(MessageKeys.GUI_FILTER_SORT_PRIORITY);

          case SMART -> gui.currentMessages().plain(MessageKeys.GUI_FILTER_SORT_SMART);

          default -> gui.currentMessages().plain(MessageKeys.GUI_FILTER_SORT_NEWEST);
        };

    inventory.setItem(
        FILTER_SORT_SLOT,
        gui.item(
            Material.CLOCK,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_SORT_NAME, Map.of("sort", sort)),
            gui.components(MessageKeys.GUI_FILTER_SORT_LORE)));

    inventory.setItem(
        FILTER_RESET_SLOT,
        gui.item(
            Material.BARRIER,
            gui.component(MessageKeys.GUI_FILTER_RESET_NAME),
            gui.components(MessageKeys.GUI_FILTER_RESET_LORE)));

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  Map<String, String> historySummary(Player player) {
    gui.setViewer(player);

    List<Report> own = gui.plugin.repository().byReporter(player.getUniqueId());

    int open = 0;

    int unread = 0;

    for (Report report : own) {

      if (report.isOpen()) {

        open++;
      }

      unread += report.unreadReplies();
    }

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("total", String.valueOf(own.size()));

    placeholders.put("open", String.valueOf(open));

    placeholders.put("closed", String.valueOf(own.size() - open));

    placeholders.put("unread", String.valueOf(unread));

    return placeholders;
  }

  /**
   * Player-safe detail view of one of the player's own reports. Ownership is
   *
   * <p>re-checked on every open; the screens expose no modification actions at all.
   */
  public void openHistoryDetail(Player player, long reportId) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    gui.plugin.reportService().markReporterRead(report);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.HISTORY_DETAIL, report.id());

    Map<String, String> placeholders = gui.plugin.notification().placeholders(report);

    placeholders.put(
        "targetOpen", String.valueOf(gui.plugin.repository().countOpenForTarget(report.targetName())));

    placeholders.put(
        "targetTotal", String.valueOf(gui.plugin.repository().countForTarget(report.targetName())));

    Inventory inventory =
        gui.create(
            holder,
            MessageKeys.GUI_HISTORY_DETAIL_TITLE,
            Map.of("id", String.valueOf(report.id()), "target", report.targetName()));

    inventory.setItem(
        4,
        gui.item(
            Material.BOOK,
            gui.currentMessages().component(MessageKeys.GUI_HISTORY_INFO_NAME, placeholders),
            gui.currentMessages().components(MessageKeys.GUI_HISTORY_INFO_LORE, placeholders)));

    inventory.setItem(
        10,
        gui.item(
            Material.WRITABLE_BOOK,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_DETAIL_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_DETAIL_LORE,
                    Map.of(
                        "detail",
                        report.detail().isBlank()
                            ? gui.currentMessages().plain(MessageKeys.GENERAL_NONE)
                            : report.detail()))));

    List<String> resultLore = new ArrayList<>();

    Messages messages = gui.currentMessages();

    if (report.isTerminal()) {

      resultLore.add(
          messages.component(
              MessageKeys.GUI_HISTORY_RESULT_VERDICT,
              Map.of("verdict", messages.plain(NotificationService.verdictKey(report.verdict())))));

      if (!report.closedByName().isBlank()) {

        resultLore.add(
            messages.component(
                MessageKeys.GUI_HISTORY_RESULT_CLOSED_BY,
                Map.of(
                    "closedBy", report.closedByName(),
                    "closedAt", TimeText.absolute(report.closedAt(), messages))));
      }

      if (!report.closeNote().isBlank()) {

        resultLore.add(
            messages.component(
                MessageKeys.GUI_HISTORY_RESULT_NOTE, Map.of("note", report.closeNote())));
      }

    } else {

      if (report.isClaimed()) {

        resultLore.add(
            messages.component(
                MessageKeys.GUI_HISTORY_RESULT_CLAIMED,
                Map.of(
                    "claimedBy", report.claimedByName(),
                    "claimedAt", TimeText.absolute(report.claimedAt(), messages))));
      }

      resultLore.add(
          messages.component(
              MessageKeys.GUI_HISTORY_RESULT_PENDING,
              Map.of(
                  "priority",
                  messages.plain(NotificationService.priorityKey(report.priority())),
                  "sla", slaValue(report))));
    }

    resultLore.add(
        messages.component(
            MessageKeys.GUI_HISTORY_RESULT_TARGET,
            Map.of(
                "open", placeholders.getOrDefault("targetOpen", "0"),
                "total", placeholders.getOrDefault("targetTotal", "0"))));

    inventory.setItem(
        12,
        gui.item(
            Material.SPYGLASS,
            gui.currentMessages().component(MessageKeys.GUI_HISTORY_RESULT_NAME, placeholders),
            resultLore));

    inventory.setItem(
        14,
        gui.item(
            Material.CHEST,
            gui.currentMessages().component(MessageKeys.GUI_HISTORY_EVIDENCE_NAME, placeholders),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_HISTORY_EVIDENCE_LORE,
                    Map.of(
                        "state",
                        messages.plain(
                            report.evidence().present()
                                ? MessageKeys.GENERAL_YES
                                : MessageKeys.GENERAL_NO),
                        "summary", report.evidence().shortSummary()))));

    Map<String, String> repliesPlaceholders =
        Map.of(
            "count", String.valueOf(report.replies().size()),
            "unread", String.valueOf(report.unreadReplies()),
            "lastReply",
                report.lastReply()
                    .map(
                        reply ->
                            reply.authorName()
                                + ": "
                                + (reply.text().length() > 48
                                    ? reply.text().substring(0, 48) + "…"
                                    : reply.text()))
                    .orElseGet(() -> messages.plain(MessageKeys.GENERAL_NONE)));

    inventory.setItem(
        28,
        gui.item(
            Material.WRITABLE_BOOK,
            gui.currentMessages().component(MessageKeys.GUI_HISTORY_REPLIES_NAME, repliesPlaceholders),
            gui.currentMessages().components(
                MessageKeys.GUI_HISTORY_REPLIES_LORE, repliesPlaceholders)));

    if (playerRepliesAllowed()) {

      inventory.setItem(
          29,
          gui.item(
              Material.LIME_DYE,
              gui.component(MessageKeys.GUI_HISTORY_REPLY_NAME),
              gui.components(MessageKeys.GUI_HISTORY_REPLY_LORE)));

    } else {

      inventory.setItem(
          29,
          gui.item(
              Material.GRAY_DYE,
              gui.component(MessageKeys.GUI_HISTORY_REPLY_DISABLED),
              List.of()));
    }

    gui.backButton(inventory);

    gui.refreshButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  String slaValue(Report report) {

    return report.slaDueAt() <= 0L
        ? gui.currentMessages().plain(MessageKeys.GENERAL_SLA_NONE)
        : TimeText.absolute(report.slaDueAt(), gui.currentMessages());
  }

  boolean playerRepliesAllowed() {

    PluginConfig.Replies settings = gui.plugin.config().replies();

    return settings.enabled() && settings.allowPlayerReplies();
  }

  public void openHistoryReplies(Player player, long reportId, int requestedPage) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportReply> page = Page.of(report.replies(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.HISTORY_REPLIES, report.id(), page.page());

    Inventory inventory =
        gui.create(
            holder,
            MessageKeys.GUI_HISTORY_REPLIES_TITLE,
            Map.of("id", String.valueOf(report.id()), "target", report.targetName()));

    int index = 0;

    for (ReportReply reply : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      Map<String, String> placeholders =
          Map.of(
              "author", reply.authorName(),
              "time", TimeText.absolute(reply.createdAt(), gui.currentMessages()),
              "text", reply.text(),
              "role",
                  gui.plugin
                      .messages()
                      .plain(
                          reply.staff()
                              ? MessageKeys.GENERAL_STAFF
                              : MessageKeys.GENERAL_REPORTER));

      inventory.setItem(
          slot,
          gui.item(
              reply.staff() ? Material.WRITTEN_BOOK : Material.PAPER,
              gui.currentMessages().component(MessageKeys.GUI_REPLIES_ITEM_NAME, placeholders),
              gui.currentMessages().components(MessageKeys.GUI_REPLIES_ITEM_LORE, placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(
              Material.PAPER,
              gui.currentMessages().component(MessageKeys.GUI_REPLIES_EMPTY),
              List.of()));
    }

    if (playerRepliesAllowed()) {

      inventory.setItem(
          ACTION_MIDDLE_SLOT,
          gui.item(
              Material.EMERALD,
              gui.component(MessageKeys.GUI_HISTORY_REPLY_NAME),
              gui.components(MessageKeys.GUI_HISTORY_REPLY_LORE)));
    }

    gui.backButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  void clickHistoryList(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT || slot == BACK_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == REFRESH_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderHistoryList(player, holder.filter(), holder.page());

      return;
    }

    if (slot == TOP_LEFT_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryFilter(player, holder.page());

      return;
    }

    if (slot == TOP_RIGHT_SLOT) {

      player.closeInventory();

      gui.plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_SEARCH_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                if (!gui.plugin.validator().validateQuery(text).valid()) {

                  gui.send(
                      player,
                      MessageKeys.GENERAL_INVALID_INPUT,
                      Map.of("reason", "illegal_characters"));

                  return;
                }

                HistoryState state =
                    gui.historyStates.computeIfAbsent(
                        player.getUniqueId(), ignored -> new HistoryState());

                state.filter =
                    state.filter == null
                        ? ownBaseFilter(player)
                        : state.filter.withQuery(text.trim());

                renderHistoryList(player, state.filter, 1);
              });

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      renderHistoryList(player, holder.filter(), holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      renderHistoryList(player, holder.filter(), holder.page() + 1);

      return;
    }

    Long reportId = holder.reportId(slot);

    if (reportId != null) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryDetail(player, reportId);
    }
  }

  void clickHistoryFilter(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    HistoryState state =
        gui.historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    ReportFilter current = holder.filter();

    if (slot == BACK_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderHistoryList(player, current, state.page);

      return;
    }

    if (slot == FILTER_CATEGORY_SLOT) {

      List<String> ids = gui.enabledCategories().stream().map(ReportCategory::id).toList();

      int index = ids.indexOf(current.category());

      String next;

      if (index < 0) {

        next = ids.isEmpty() ? "" : ids.get(0);

      } else if (index + 1 >= ids.size()) {

        next = "";

      } else {

        next = ids.get(index + 1);
      }

      state.filter = current.withCategory(next);

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryFilter(player, 1);

      return;
    }

    if (slot == FILTER_SORT_SLOT) {

      state.filter =
          current.withSort(
              switch (current.sort()) {
                case NEWEST -> ReportFilter.SortOrder.PRIORITY;

                case PRIORITY -> ReportFilter.SortOrder.SMART;

                case SMART -> ReportFilter.SortOrder.OLDEST;

                default -> ReportFilter.SortOrder.NEWEST;
              });

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryFilter(player, 1);

      return;
    }

    if (slot == FILTER_RESET_SLOT) {

      state.filter = ownBaseFilter(player);

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryFilter(player, 1);

      return;
    }

    int index = slot - FILTER_STATUS_START;

    if (index < 0 || index >= FILTER_STATUSES.length) {

      return;
    }

    state.filter = current.withStatus(FILTER_STATUSES[index]);

    state.page = 1;

    gui.play(player, gui.plugin.config().gui().soundClick());

    openHistoryFilter(player, 1);
  }

  void clickHistoryDetail(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    Report report = ownHistoryReport(player, holder.reportId());

    if (report == null) {

      player.closeInventory();

      return;
    }

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case BACK_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        renderHistoryList(player, ownBaseFilter(player), 1);
      }

      case REFRESH_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openHistoryDetail(player, holder.reportId());
      }

      case 28 -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openHistoryReplies(player, holder.reportId(), 1);
      }

      case 29 -> {
        if (!playerRepliesAllowed()) {

          return;
        }

        if (!allowPlayerReply(player)) {

          return;
        }

        player.closeInventory();

        gui.plugin
            .chatInput()
            .request(
                player,
                MessageKeys.GUI_HISTORY_REPLY_PROMPT,
                Map.of(),
                text -> {
                  if (!player.isOnline()) {

                    return;
                  }

                  Report current =
                      gui.plugin.repository().get(holder.reportId()).orElse(null);

                  if (current == null
                      || !player.getUniqueId().equals(current.reporterId())) {

                    return;
                  }

                  ReportService.OpResult result =
                      gui.plugin.reportService().addReply(current, player, text, false);

                  gui.notifyResult(player, result);

                  if (result.success()) {

                    openHistoryDetail(player, holder.reportId());
                  }
                });
      }

      default -> {

        // Read-only screen; every other slot is decorative.

      }
    }
  }

  /** Re-checks ownership before any history screen work; null when the report is not the player's. */
  Report ownHistoryReport(Player player, long reportId) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return null;
    }

    return report;
  }

  /** Reuses the command-level cooldown so history replies cannot be flooded either. */
  boolean allowPlayerReply(Player player) {
    gui.setViewer(player);

    long cooldown = gui.plugin.config().limits().commandCooldownMillis();

    if (cooldown <= 0 || player.hasPermission(gui.plugin.config().limits().bypassPermission())) {

      return true;
    }

    long now = System.currentTimeMillis();

    Map<UUID, Long> lastUse = gui.lastPlayerReply;

    Long last = lastUse.get(player.getUniqueId());

    if (last != null && now - last < cooldown) {

      gui.send(player, MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of());

      return false;
    }

    lastUse.put(player.getUniqueId(), now);

    return true;
  }

  void clickHistoryReplies(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    Report report = ownHistoryReport(player, holder.reportId());

    if (report == null) {

      player.closeInventory();

      return;
    }

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openHistoryDetail(player, holder.reportId());

      return;
    }

    if (slot == ACTION_MIDDLE_SLOT) {

      if (!playerRepliesAllowed() || !allowPlayerReply(player)) {

        return;
      }

      player.closeInventory();

      gui.plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_HISTORY_REPLY_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                Report current =
                    gui.plugin.repository().get(holder.reportId()).orElse(null);

                if (current == null || !player.getUniqueId().equals(current.reporterId())) {

                  return;
                }

                ReportService.OpResult result =
                    gui.plugin.reportService().addReply(current, player, text, false);

                gui.notifyResult(player, result);

                if (result.success()) {

                  openHistoryReplies(player, holder.reportId(), holder.page());
                }
              });

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      openHistoryReplies(player, holder.reportId(), holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      openHistoryReplies(player, holder.reportId(), holder.page() + 1);
    }
  }
}
