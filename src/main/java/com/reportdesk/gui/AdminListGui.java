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

import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.NotificationService;
import com.reportdesk.service.ReportService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Admin queue and filter panels plus their click handlers. */
final class AdminListGui {

  private final GuiService gui;

  AdminListGui(GuiService gui) {

    this.gui = gui;
  }

  public void openAdminList(Player player, ReportFilter filter, int requestedPage) {
    gui.setViewer(player);

    AdminState state =
        gui.adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = filter == null ? ReportFilter.all() : filter;

    state.page = Math.max(1, requestedPage);

    renderAdminList(player, state);
  }

  public void openAdminList(Player player) {
    gui.setViewer(player);

    AdminState state =
        gui.adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    renderAdminList(player, state);
  }

  void renderAdminList(Player player, AdminState state) {
    gui.setViewer(player);

    if (!gui.plugin.config().gui().enabled()) {

      gui.send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<Report> page = gui.plugin.repository().page(state.filter, state.page, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.list(state.filter, page.page());

    // One revision-keyed cached pass feeds both the stats and the overdue count; the
    // full breakdown maps are not shown on this screen but cost nothing after the first
    // computation while the repository is unchanged.
    ReportStats stats = gui.plugin.view().cachedStats();

    String filterLabel = gui.plugin.view().filterLabel(state.filter, gui.currentMessages());

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("total", String.valueOf(stats.total()));

    placeholders.put("open", String.valueOf(stats.open()));

    placeholders.put("claimed", String.valueOf(stats.claimed()));

    placeholders.put("closed", String.valueOf(stats.total() - stats.open() - stats.claimed()));

    placeholders.put("overdue", String.valueOf(gui.plugin.view().overdue()));

    placeholders.put("filter", filterLabel);

    placeholders.put("query", state.filter.query().isBlank() ? "-" : state.filter.query());

    placeholders.put("page", String.valueOf(page.page()));

    placeholders.put("pages", String.valueOf(page.totalPages()));

    Inventory inventory = gui.create(holder, MessageKeys.ADMIN_GUI_QUEUE_TITLE, placeholders);

    gui.header(
        inventory,
        Material.BELL,
        MessageKeys.ADMIN_GUI_QUEUE_HEADER_NAME,
        gui.currentMessages().components(MessageKeys.ADMIN_GUI_QUEUE_HEADER_LORE, placeholders));

    Map<String, String> filterPlaceholders = Map.of("status", filterLabel);

    inventory.setItem(
        TOOLBAR_FILTER_SLOT,
        gui.item(
            Material.HOPPER,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_NAME, filterPlaceholders),
            gui.currentMessages().components(MessageKeys.GUI_FILTER_LORE, filterPlaceholders)));

    String overdueState =
        gui.plugin
            .messages()
            .plain(
                state.filter.overdueOnly()
                    ? MessageKeys.GENERAL_ENABLED
                    : MessageKeys.GENERAL_DISABLED);

    inventory.setItem(
        TOOLBAR_OVERDUE_SLOT,
        gui.item(
            Material.CLOCK,
            gui.plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_OVERDUE_NAME, Map.of("state", overdueState)),
            gui.plugin
                .messages()
                .components(MessageKeys.GUI_FILTER_OVERDUE_LORE, Map.of("state", overdueState))));

    inventory.setItem(
        TOOLBAR_STATS_SLOT,
        gui.item(
            Material.BOOK,
            gui.currentMessages().component(MessageKeys.GUI_STATS_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_STATS_LORE,
                    Map.of(
                        "total", String.valueOf(stats.total()),
                        "open", String.valueOf(stats.open()),
                        "claimed", String.valueOf(stats.claimed()),
                        "closed",
                            String.valueOf(stats.total() - stats.open() - stats.claimed())))));

    inventory.setItem(
        TOOLBAR_SEARCH_SLOT,
        gui.item(
            Material.COMPASS,
            gui.currentMessages().component(MessageKeys.GUI_SEARCH_NAME),
            gui.currentMessages().components(MessageKeys.GUI_SEARCH_LORE)));

    // The "next pending" shortcut is only actionable while at least one report is open; with an
    // empty queue it is rendered as a greyed card with the localized reason instead of a live
    // button that would send a chat message (dismissing the open container on some clients).
    inventory.setItem(
        TOOLBAR_NEXT_SLOT,
        hasNextPending(gui.plugin.repository().openCount())
            ? gui.item(
                Material.SPECTRAL_ARROW,
                gui.currentMessages().component(MessageKeys.ADMIN_GUI_QUICK_NEXT_NAME),
                gui.currentMessages().components(MessageKeys.ADMIN_GUI_QUICK_NEXT_LORE))
            : gui.mutedItem(MessageKeys.ADMIN_GUI_QUICK_NEXT_NAME, MessageKeys.ADMIN_GUI_NO_OPEN));

    int index = 0;

    long now = System.currentTimeMillis();

    for (Report report : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = contentSlot(index);

      holder.putReportId(slot, report.id());

      Map<String, String> itemPlaceholders = gui.plugin.notification().placeholders(report);

      // Queue entries are built from three layers: the priority word keeps its
      // status color, the gray id/target structure follows, and open reports
      // that passed their SLA gain a red overdue flag.
      String name =
          gui.currentMessages().component(NotificationService.priorityKey(report.priority()))
              + gui.currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_NAME, itemPlaceholders);

      boolean overdue =
          report.status() == ReportStatus.OPEN && report.isOverdue(now);

      if (overdue) {

        name =
            name + gui.currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_OVERDUE, Map.of());
      }

      List<String> lore =
          new ArrayList<>(
              gui.currentMessages().components(MessageKeys.GUI_LIST_ITEM_LORE, itemPlaceholders));

      if (report.smartScore() > 0) {

        lore.add(
            gui.plugin
                .messages()
                .component(
                    MessageKeys.ADMIN_GUI_STATS_LINE,
                    Map.of(
                        "key", gui.currentMessages().plain(MessageKeys.GENERAL_SMART_SCORE),
                        "value", String.valueOf(report.smartScore()))));
      }

      if (report.status() == ReportStatus.OPEN) {

        lore.add(gui.currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_QUICK_CLAIM, Map.of()));
      }

      // Overdue and urgent entries get a subtle glow so they stand out in a crowded queue
      // without changing their status colour or any of the existing text.
      boolean highlight = overdue || report.priority() == ReportPriority.URGENT;

      inventory.setItem(
          slot,
          gui.accentItem(
              gui.statusMaterial(report.status()), name, lore, highlight ? Accent.PRIMARY : Accent.NONE));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(Material.PAPER, gui.currentMessages().component(MessageKeys.GUI_EMPTY), List.of()));
    }

    gui.backButton(inventory);

    gui.hubButton(inventory);

    gui.refreshButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Filter menu used by the admin list. Every click updates the working filter
   *
   * <p>in {@link AdminState} and re-renders this inventory; the back button
   *
   * <p>applies it to the list.
   */
  public void openFilter(Player player, ReportFilter filter, int page) {
    gui.setViewer(player);

    AdminState state =
        gui.adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = filter == null ? ReportFilter.all() : filter;

    state.page = Math.max(1, page);

    renderFilter(player, state);
  }

  void renderFilter(Player player, AdminState state) {
    gui.setViewer(player);

    if (!gui.plugin.config().gui().enabled()) {

      gui.send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.filter(state.filter, state.page);

    ReportStats stats = gui.plugin.view().cachedStats();

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("total", String.valueOf(stats.total()));

    placeholders.put("open", String.valueOf(stats.open()));

    placeholders.put("claimed", String.valueOf(stats.claimed()));

    placeholders.put("overdue", String.valueOf(gui.plugin.view().overdue()));

    placeholders.put("filter", gui.plugin.view().filterLabel(state.filter, gui.currentMessages()));

    Inventory inventory = gui.create(holder, MessageKeys.GUI_FILTER_MENU_TITLE, placeholders);

    gui.header(
        inventory,
        Material.HOPPER,
        MessageKeys.ADMIN_GUI_FILTER_HEADER_NAME,
        gui.currentMessages().components(MessageKeys.ADMIN_GUI_FILTER_HEADER_LORE, placeholders));

    for (int index = 0; index < FILTER_STATUSES.length; index++) {

      ReportStatus status = FILTER_STATUSES[index];

      int slot = FILTER_STATUS_START + index;

      boolean selected =
          status == null
              ? state.filter.statuses().isEmpty()
              : state.filter.statuses().contains(status);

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
        state.filter.category().isBlank()
            ? gui.currentMessages().plain(MessageKeys.GUI_FILTER_ALL_CATEGORIES)
            : gui.plugin.categoryDisplay(state.filter.category());

    inventory.setItem(
        FILTER_CATEGORY_SLOT,
        gui.item(
            Material.CHEST,
            gui.plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_CATEGORY_NAME, Map.of("category", category)),
            gui.components(MessageKeys.GUI_FILTER_CATEGORY_LORE)));

    String mine =
        state.filter.claimedBy() == null
            ? gui.currentMessages().plain(MessageKeys.GENERAL_DISABLED)
            : gui.currentMessages().plain(MessageKeys.GENERAL_ENABLED);

    inventory.setItem(
        FILTER_MINE_SLOT,
        gui.item(
            Material.PLAYER_HEAD,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_MINE_NAME, Map.of("state", mine)),
            gui.components(MessageKeys.GUI_FILTER_MINE_LORE)));

    String sort =
        switch (state.filter.sort()) {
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

    String priority =
        state.filter.priorities().isEmpty()
            ? gui.currentMessages().plain(MessageKeys.GUI_FILTER_ALL_PRIORITIES)
            : gui.plugin
                .messages()
                .plain(
                    NotificationService.priorityKey(state.filter.priorities().iterator().next()));

    inventory.setItem(
        FILTER_PRIORITY_SLOT,
        gui.item(
            Material.EXPERIENCE_BOTTLE,
            gui.plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_PRIORITY_NAME, Map.of("priority", priority)),
            gui.components(MessageKeys.GUI_FILTER_PRIORITY_LORE)));

    inventory.setItem(
        FILTER_OVERDUE_SLOT,
        gui.item(
            Material.CLOCK,
            gui.currentMessages().component(MessageKeys.GUI_FILTER_OVERDUE_NAME),
            gui.components(
                MessageKeys.GUI_FILTER_OVERDUE_LORE,
                Map.of(
                    "state",
                    gui.plugin
                        .messages()
                        .plain(
                            state.filter.overdueOnly()
                                ? MessageKeys.GENERAL_ENABLED
                                : MessageKeys.GENERAL_DISABLED)))));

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

  public void showStats(Player player) {
    gui.setViewer(player);

    if (player == null) {

      return;
    }

    player.closeInventory();

    gui.plugin.view().sendStats(player);
  }

  void clickAdminList(
      Player player, ReportDeskHolder holder, int slot, boolean rightClick) {
    gui.setViewer(player);

    AdminState state =
        gui.adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = holder.filter();

    state.page = holder.page();

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case TOOLBAR_FILTER_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openFilter(player, state.filter, state.page);
      }

      case TOOLBAR_OVERDUE_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        state.filter = state.filter.withOverdueOnly(!state.filter.overdueOnly());

        state.page = 1;

        renderAdminList(player, state);
      }

      case TOOLBAR_STATS_SLOT -> showStats(player);

      case TOOLBAR_SEARCH_SLOT -> {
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

                  state.filter = state.filter.withQuery(text.trim());

                  state.page = 1;

                  renderAdminList(player, state);
                });
      }

      case TOOLBAR_NEXT_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        Report next =
            gui.plugin
                .repository()
                .filter(
                    ReportFilter.ofStatus(ReportStatus.OPEN)
                        .withSort(ReportFilter.SortOrder.OLDEST))
                .stream()
                .findFirst()
                .orElseGet(
                    () ->
                        gui.plugin
                            .repository()
                            .filter(
                                ReportFilter.ofStatus(ReportStatus.CLAIMED)
                                    .withSort(ReportFilter.SortOrder.OLDEST))
                            .stream()
                            .findFirst()
                            .orElse(null));

        if (next == null) {

          // Empty queue: keep the list open and signal with the error tone. A chat message here
          // would dismiss the open container on clients that close inventories on chat.
          gui.play(player, gui.plugin.config().gui().soundError());

        } else {

          gui.openDetail(player, next.id());
        }
      }

      case BACK_SLOT, HUB_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        gui.adminGui.openHub(player);
      }

      case REFRESH_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        renderAdminList(player, state);
      }

      case PREVIOUS_SLOT -> {
        state.page = Math.max(1, state.page - 1);

        renderAdminList(player, state);
      }

      case NEXT_SLOT -> {
        state.page = state.page + 1;

        renderAdminList(player, state);
      }

      default -> {
        Long reportId = holder.reportId(slot);

        if (reportId == null) {

          return;
        }

        Report report = gui.plugin.repository().get(reportId).orElse(null);

        if (report == null) {

          renderAdminList(player, state);

          return;
        }

        if (rightClick && report.status() == ReportStatus.OPEN) {

          // Quick claim: same permission, rate limit and audit path as the
          // detail page claim button; left click still opens the details.

          if (!gui.adminActionAllowed(player)) {

            return;
          }

          ReportService.OpResult result = gui.plugin.reportService().claim(report, player);

          gui.notifyResult(player, result);

          renderAdminList(player, state);

          return;
        }

        gui.play(player, gui.plugin.config().gui().soundClick());

        gui.openDetail(player, reportId);
      }
    }
  }

  void clickAdminFilter(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    AdminState state =
        gui.adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = holder.filter();

    state.page = holder.page();

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openAdminList(player, state.filter, state.page);

      return;
    }

    if (slot == FILTER_CATEGORY_SLOT) {

      List<String> ids = gui.enabledCategories().stream().map(ReportCategory::id).toList();

      int current = ids.indexOf(state.filter.category());

      String next;

      if (current < 0) {

        next = ids.isEmpty() ? "" : ids.get(0);

      } else if (current + 1 >= ids.size()) {

        next = "";

      } else {

        next = ids.get(current + 1);
      }

      state.filter = state.filter.withCategory(next);

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_MINE_SLOT) {

      state.filter =
          state.filter.claimedBy() == null
              ? state.filter.withClaimedBy(player.getUniqueId())
              : state.filter.withClaimedBy(null);

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_SORT_SLOT) {

      state.filter =
          state.filter.withSort(
              switch (state.filter.sort()) {
                case NEWEST -> ReportFilter.SortOrder.PRIORITY;

                case PRIORITY -> ReportFilter.SortOrder.SMART;

                case SMART -> ReportFilter.SortOrder.OLDEST;

                default -> ReportFilter.SortOrder.NEWEST;
              });

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_PRIORITY_SLOT) {

      state.filter = state.filter.cyclePriority();

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_OVERDUE_SLOT) {

      state.filter = state.filter.withOverdueOnly(!state.filter.overdueOnly());

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_RESET_SLOT) {

      state.filter = ReportFilter.all();

      state.page = 1;

      gui.play(player, gui.plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    int index = slot - FILTER_STATUS_START;

    if (index < 0 || index >= FILTER_STATUSES.length) {

      return;
    }

    state.filter = state.filter.withStatus(FILTER_STATUSES[index]);

    state.page = 1;

    gui.play(player, gui.plugin.config().gui().soundClick());

    renderFilter(player, state);
  }
}
