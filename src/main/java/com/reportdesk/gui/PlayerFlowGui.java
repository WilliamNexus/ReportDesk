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

import com.reportdesk.core.ChatSample;
import com.reportdesk.core.Page;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportChatSelection;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Player report submission flow: target/category/chat selection, confirmation and submit. */
final class PlayerFlowGui {

  private final GuiService gui;

  PlayerFlowGui(GuiService gui) {

    this.gui = gui;
  }

  public void beginReport(Player player) {
    gui.setViewer(player);

    if (!gui.plugin.config().gui().enabled()) {

      gui.send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    FlowState flow = new FlowState();

    flow.category = gui.plugin.config().defaultCategory();

    gui.flows.put(player.getUniqueId(), flow);

    gui.plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, "gui");

    openPlayerSelect(player, 1);
  }

  public void beginReport(Player player, String target) {
    gui.setViewer(player);

    if (!gui.plugin.config().gui().enabled()) {

      gui.send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    FlowState flow = flow(player);

    flow.target = target == null ? "" : target.trim();

    flow.category = gui.plugin.config().defaultCategory();

    flow.detail = "";

    flow.resetChat();

    gui.flows.put(player.getUniqueId(), flow);

    gui.plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, flow.target + " | gui");

    openCategorySelect(player);
  }

  FlowState flow(Player player) {
    gui.setViewer(player);

    return gui.flows.computeIfAbsent(
        player.getUniqueId(),
        ignored -> {
          FlowState created = new FlowState();

          created.category = gui.plugin.config().defaultCategory();

          return created;
        });
  }

  public void openPlayerSelect(Player player, int requestedPage) {
    gui.setViewer(player);

    FlowState flow = flow(player);

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    String query = flow.query.toLowerCase(Locale.ROOT);

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (gui.plugin.config().limits().blockSelfReport()
          && online.getUniqueId().equals(player.getUniqueId())) {

        continue;
      }

      if (query.isEmpty() || online.getName().toLowerCase(Locale.ROOT).contains(query)) {

        names.add(online.getName());
      }
    }

    names.sort(String.CASE_INSENSITIVE_ORDER);

    Page<String> page = Page.of(names, requestedPage, pageSize);

    flow.page = page.page();

    ReportDeskHolder holder =
        ReportDeskHolder.paged(ReportDeskHolder.Type.PLAYER_SELECT, page.page());

    Inventory inventory = gui.create(holder, MessageKeys.REPORT_MENU_TITLE_PLAYERS, Map.of());

    int index = 0;

    for (String name : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      holder.putValue(slot, name);

      inventory.setItem(
          slot,
          gui.item(
              Material.PLAYER_HEAD,
              gui.plugin
                  .messages()
                  .component(MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", name)),
              gui.plugin
                  .messages()
                  .components(
                      MessageKeys.REPORT_PLAYER_ITEM_LORE,
                      Map.of(
                          "player",
                          name,
                          "online",
                          String.valueOf(Bukkit.getOnlinePlayers().size())))));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(Material.PAPER, gui.currentMessages().component(MessageKeys.GUI_EMPTY), List.of()));
    }

    inventory.setItem(
        ACTION_RIGHT_SLOT,
        gui.item(
            Material.COMPASS,
            gui.component(MessageKeys.GUI_SEARCH_NAME),
            gui.components(MessageKeys.GUI_SEARCH_LORE)));

    inventory.setItem(
        HUB_SLOT,
        gui.item(
            Material.BOOK,
            gui.component(MessageKeys.GUI_HISTORY_ENTRY_NAME),
            gui.components(MessageKeys.GUI_HISTORY_ENTRY_LORE)));

    gui.backButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openCategorySelect(Player player) {
    gui.setViewer(player);

    FlowState flow = flow(player);

    if (flow.target.isBlank()) {

      gui.send(player, MessageKeys.REPORT_TARGET_REQUIRED, Map.of());

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.CATEGORY_SELECT);

    Inventory inventory = gui.create(holder, MessageKeys.REPORT_MENU_TITLE_CATEGORIES, Map.of());

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    int index = 0;

    for (ReportCategory category :
        gui.plugin.config().categories().stream()
            .filter(ReportCategory::enabled)
            .sorted(
                java.util.Comparator.comparingInt(ReportCategory::priority)
                    .reversed()
                    .thenComparing(ReportCategory::id))
            .toList()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      holder.putValue(slot, category.id());

      List<String> lore = new ArrayList<>();

      List<String> descriptionLines =
          gui.currentMessages().categoryDescription(category.id());

      for (String line : descriptionLines.isEmpty() ? category.description() : descriptionLines) {

        lore.add(gui.currentMessages().render(line, Map.of()));
      }

      inventory.setItem(
          slot,
          gui.item(
              gui.material(category.icon(), Material.PAPER),
              gui.plugin
                  .messages()
                  .render(gui.plugin.categoryDisplay(category.id()), Map.of()),
              lore));

      index++;
    }

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Freezes the target's captured chat history for this report flow and
   *
   * <p>opens the multi-select page. Chat capture itself is read from the bounded
   *
   * <p>in-memory buffer only; no IO happens here.
   */
  void beginChatSelect(Player player) {
    gui.setViewer(player);

    FlowState flow = flow(player);

    if (!chatPickerEnabled(flow)) {

      openConfirm(player);

      return;
    }

    List<ChatSample> history = gui.plugin.evidence().chatHistory(flow.target);

    flow.chatSamples = history;

    flow.selectedChat.clear();

    flow.chatFlow = true;

    if (history.isEmpty()) {

      flow.chatFlow = false;

      gui.play(player, gui.plugin.config().gui().soundError());

      gui.send(player, MessageKeys.REPORT_CHAT_EMPTY, Map.of("target", flow.target));

      openConfirm(player);

      return;
    }

    renderChatSelect(player, 1);
  }

  void renderChatSelect(Player player, int requestedPage) {
    gui.setViewer(player);

    FlowState flow = flow(player);

    if (!flow.chatFlow || !chatPickerEnabled(flow)) {

      openConfirm(player);

      return;
    }

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ChatSample> page = Page.of(flow.chatSamples, requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.paged(ReportDeskHolder.Type.CHAT_SELECT, page.page());

    Inventory inventory =
        gui.create(
            holder,
            MessageKeys.REPORT_CHAT_TITLE,
            Map.of("target", flow.target, "page", String.valueOf(page.page())));

    int base = (page.page() - 1) * pageSize;

    int position = 0;

    for (ChatSample sample : page.items()) {

      if (position >= pageSize) {

        break;
      }

      int slot = listSlot(position);

      int sampleIndex = base + position;

      boolean selected = flow.selectedChat.contains(sampleIndex);

      holder.putValue(slot, String.valueOf(sampleIndex));

      Map<String, String> placeholders =
          Map.of(
              "player", sample.playerName(),
              "time", TimeText.absolute(sample.createdAt(), gui.currentMessages()),
              "message", sample.message(),
              "state",
                  gui.plugin
                      .messages()
                      .plain(
                          selected
                              ? MessageKeys.REPORT_CHAT_STATE_SELECTED
                              : MessageKeys.REPORT_CHAT_STATE_UNSELECTED));

      inventory.setItem(
          slot,
          gui.item(
              selected ? Material.WRITTEN_BOOK : Material.PAPER,
              gui.currentMessages().component(MessageKeys.REPORT_CHAT_ITEM_NAME, placeholders),
              gui.currentMessages().components(MessageKeys.REPORT_CHAT_ITEM_LORE, placeholders)));

      position++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(
              Material.PAPER,
              gui.currentMessages().component(MessageKeys.REPORT_CHAT_EMPTY, Map.of()),
              List.of()));
    }

    gui.backButton(inventory);

    gui.pageNavigation(inventory, page);

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        gui.item(
            Material.BARRIER,
            gui.component(MessageKeys.REPORT_CHAT_CLEAR_NAME),
            gui.components(MessageKeys.REPORT_CHAT_CLEAR_LORE)));

    inventory.setItem(
        ACTION_RIGHT_SLOT,
        gui.item(
            Material.LIME_CONCRETE,
            gui.plugin
                .messages()
                .component(
                    MessageKeys.REPORT_CHAT_CONTINUE,
                    Map.of(
                        "count", String.valueOf(flow.selectedChat.size()),
                        "max",
                            String.valueOf(gui.plugin.config().reports().chatReport().maxSelected()))),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.REPORT_CHAT_CONTINUE_LORE,
                    Map.of(
                        "max",
                        String.valueOf(gui.plugin.config().reports().chatReport().maxSelected())))));

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  void clickChatSelect(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    FlowState flow = flow(player);

    if (slot == BACK_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openCategorySelect(player);

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      renderChatSelect(player, holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      renderChatSelect(player, holder.page() + 1);

      return;
    }

    if (slot == ACTION_MIDDLE_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      flow.selectedChat.clear();

      renderChatSelect(player, holder.page());

      return;
    }

    if (slot == ACTION_RIGHT_SLOT) {

      if (flow.selectedChat.isEmpty()) {

        gui.play(player, gui.plugin.config().gui().soundError());

        gui.send(player, MessageKeys.REPORT_CHAT_SELECT_NONE, Map.of());

        return;
      }

      gui.play(player, gui.plugin.config().gui().soundClick());

      openConfirm(player);

      return;
    }

    String raw = holder.value(slot);

    if (raw == null) {

      return;
    }

    int index;

    try {

      index = Integer.parseInt(raw);

    } catch (NumberFormatException exception) {

      return;
    }

    if (index < 0 || index >= flow.chatSamples.size()) {

      return;
    }

    if (flow.selectedChat.contains(index)) {

      flow.selectedChat.remove(index);

      gui.play(player, gui.plugin.config().gui().soundClick());

    } else {

      int max = gui.plugin.config().reports().chatReport().maxSelected();

      if (flow.selectedChat.size() >= max) {

        gui.play(player, gui.plugin.config().gui().soundError());

        gui.send(player, MessageKeys.REPORT_CHAT_LIMIT, Map.of("limit", String.valueOf(max)));

        return;
      }

      flow.selectedChat.add(index);

      gui.play(player, gui.plugin.config().gui().soundSuccess());
    }

    renderChatSelect(player, holder.page());
  }

  boolean chatPickerEnabled(FlowState flow) {

    if (flow == null || !gui.plugin.config().chatReportAvailable()) {

      return false;
    }

    String configured = gui.plugin.config().reports().chatReport().category();

    return flow.category != null && flow.category.equalsIgnoreCase(configured);
  }

  public void openConfirm(Player player) {
    gui.setViewer(player);

    FlowState flow = gui.flows.get(player.getUniqueId());

    if (flow == null || flow.target.isBlank()) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.CONFIRM);

    Inventory inventory = gui.create(holder, MessageKeys.REPORT_MENU_TITLE_CONFIRM, Map.of());

    // Overview strip: the target / category / detail (and, in the chat flow, the
    // chat + edit) cards sit centered in the card body so the framed top border and
    // its corner bevels stay clean; the whole submission is still visible at a
    // glance above the action row.
    boolean targetOnline = Bukkit.getPlayerExact(flow.target) != null;

    List<String> targetLore =
        new ArrayList<>(
            gui.currentMessages().components(
                MessageKeys.REPORT_CONFIRM_TARGET, Map.of("target", flow.target)));

    targetLore.add(gui.currentMessages().component(targetOnline ? MessageKeys.ADMIN_GUI_ONLINE : MessageKeys.ADMIN_GUI_OFFLINE));

    inventory.setItem(
        20,
        gui.item(
            Material.PLAYER_HEAD,
            gui.currentMessages().component(MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", flow.target)),
            targetLore));

    ReportCategory category =
        gui.plugin
            .config()
            .category(flow.category)
            .orElseGet(
                () ->
                    gui.plugin
                        .config()
                        .category(gui.plugin.config().defaultCategory())
                        .orElse(
                            new ReportCategory(
                                "other", "Other", "PAPER", List.of(), true, 0, List.of())));

    inventory.setItem(
        22,
        gui.item(
            gui.material(category.icon(), Material.PAPER),
            gui.plugin
                .messages()
                .render(gui.plugin.categoryDisplay(category.id()), Map.of()),
            List.of(
                gui.plugin
                    .messages()
                    .component(
                        MessageKeys.REPORT_CONFIRM_CATEGORY,
                        Map.of("category", gui.plugin.categoryDisplay(category.id()))))));

    List<String> detailLore = new ArrayList<>();

    if (flow.detail.isBlank()) {

      detailLore.add(gui.currentMessages().component(MessageKeys.REPORT_CONFIRM_DETAIL_EMPTY));

    } else {

      detailLore.add(
          gui.plugin
              .messages()
              .component(MessageKeys.REPORT_CONFIRM_DETAIL, Map.of("detail", flow.detail)));
    }

    inventory.setItem(24, gui.item(Material.BOOK, gui.component(MessageKeys.GENERAL_DETAIL), detailLore));

    if (flow.chatFlow) {

      List<ReportChatSelection> selections = flow.selectedChatSelections();

      List<String> chatLore = new ArrayList<>(gui.components(MessageKeys.REPORT_CONFIRM_CHAT_LORE));

      if (selections.isEmpty()) {

        chatLore.add(gui.component(MessageKeys.REPORT_CONFIRM_CHAT_EMPTY));

      } else {

        for (ReportChatSelection selection : selections) {

          chatLore.add(
              gui.plugin
                  .messages()
                  .component(
                      MessageKeys.REPORT_CONFIRM_CHAT_LINE,
                      Map.of(
                          "time", TimeText.absolute(selection.createdAt(), gui.currentMessages()),
                          "player", selection.playerName(),
                          "message", selection.message())));
        }
      }

      inventory.setItem(
          28,
          gui.item(
              Material.WRITTEN_BOOK,
              gui.plugin
                  .messages()
                  .component(
                      MessageKeys.REPORT_CONFIRM_CHAT_NAME,
                      Map.of("count", String.valueOf(selections.size()))),
              chatLore));

      inventory.setItem(
          30,
          gui.item(
              Material.PAPER,
              gui.component(MessageKeys.REPORT_CONFIRM_CHAT_EDIT_NAME),
              gui.components(MessageKeys.REPORT_CONFIRM_CHAT_EDIT_LORE)));
    }

    inventory.setItem(
        44,
        gui.accentItem(
            Material.LIME_CONCRETE,
            gui.component(MessageKeys.REPORT_CONFIRM_SUBMIT),
            List.of(gui.currentMessages().component(MessageKeys.GENERAL_CONFIRM)),
            Accent.PRIMARY));

    inventory.setItem(
        46,
        gui.item(
            Material.WRITABLE_BOOK,
            gui.component(MessageKeys.REPORT_CONFIRM_EDIT),
            List.of(gui.currentMessages().component(MessageKeys.REPORT_DETAIL_PROMPT))));

    inventory.setItem(
        48,
        gui.item(
            Material.OAK_DOOR,
            gui.component(MessageKeys.GENERAL_BACK),
            List.of()));

    inventory.setItem(
        49,
        gui.item(
            Material.SUNFLOWER,
            gui.component(MessageKeys.ADMIN_GUI_REFRESH_NAME),
            gui.components(MessageKeys.ADMIN_GUI_REFRESH_LORE)));

    inventory.setItem(
        52,
        gui.item(
            Material.RED_CONCRETE,
            gui.component(MessageKeys.REPORT_CONFIRM_CANCEL),
            List.of(gui.currentMessages().component(MessageKeys.GENERAL_CANCEL))));

    inventory.setItem(
        53,
        gui.item(
            Material.BOOK,
            gui.component(MessageKeys.GUI_HISTORY_ENTRY_NAME),
            gui.components(MessageKeys.GUI_HISTORY_ENTRY_LORE)));

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  void clickPlayerSelect(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      player.closeInventory();

      gui.send(player, MessageKeys.GENERAL_CANCELLED, Map.of());

      return;
    }

    FlowState flow = flow(player);

    if (slot == HUB_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      gui.openHistory(player, null, 1);

      return;
    }

    if (slot == ACTION_RIGHT_SLOT) {

      player.closeInventory();

      gui.plugin
          .chatInput()
          .request(
              player,
              MessageKeys.REPORT_SEARCH_PROMPT,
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

                flow.query = text.trim();

                flow.page = 1;

                openPlayerSelect(player, 1);
              });

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      openPlayerSelect(player, holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      openPlayerSelect(player, holder.page() + 1);

      return;
    }

    String target = holder.value(slot);

    if (target == null) {

      return;
    }

    gui.play(player, gui.plugin.config().gui().soundClick());

    flow.target = target;

    flow.category = gui.plugin.config().defaultCategory();

    flow.detail = "";

    flow.resetChat();

    openCategorySelect(player);
  }

  void clickCategorySelect(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openPlayerSelect(player, flow(player).page);

      return;
    }

    String category = holder.value(slot);

    if (category == null) {

      return;
    }

    gui.play(player, gui.plugin.config().gui().soundClick());

    FlowState flow = flow(player);

    flow.category = category;

    flow.resetChat();

    if (chatPickerEnabled(flow)) {

      beginChatSelect(player);

    } else {

      openConfirm(player);
    }
  }

  void clickConfirm(Player player, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    FlowState flow = flow(player);

    switch (slot) {
      case 30 -> {
        if (flow.chatFlow) {

          gui.play(player, gui.plugin.config().gui().soundClick());

          renderChatSelect(player, 1);
        }
      }

      case 44 -> submitFlow(player, flow);

      case 46 -> {
        player.closeInventory();

        gui.plugin
            .chatInput()
            .request(
                player,
                MessageKeys.REPORT_DETAIL_PROMPT,
                Map.of(),
                text -> {
                  if (!player.isOnline()) {

                    return;
                  }

                  FlowState current = flow(player);

                  current.detail = text;

                  openConfirm(player);
                });
      }

      case 48 -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openCategorySelect(player);
      }

      case 49 -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openConfirm(player);
      }

      case 52 -> {
        gui.flows.remove(player.getUniqueId());

        player.closeInventory();

        gui.send(player, MessageKeys.GENERAL_CANCELLED, Map.of());
      }

      case 53 -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        gui.openHistory(player, null, 1);
      }

      default -> {

        // Decorative slot.

      }
    }
  }

  void submitFlow(Player player, FlowState flow) {
    gui.setViewer(player);

    if (flow.target.isBlank()) {

      gui.send(player, MessageKeys.REPORT_TARGET_REQUIRED, Map.of());

      return;
    }

    boolean bypass = player.hasPermission(gui.plugin.config().limits().bypassPermission());

    List<ReportChatSelection> selections =
        flow.chatFlow ? flow.selectedChatSelections() : List.of();

    var result =
        gui.plugin
            .reportService()
            .submit(
                player,
                flow.target,
                flow.category,
                flow.detail,
                bypass,
                selections,
                flow.chatFlow ? "chat" : "gui");

    String key = ReportService.messageKey(result.reason());

    Map<String, String> placeholders = new LinkedHashMap<>(result.placeholders());

    placeholders.put("player", flow.target);

    placeholders.put("target", flow.target);

    placeholders.put("category", gui.plugin.categoryDisplay(flow.category));

    if (!result.success() && MessageKeys.GENERAL_INVALID_INPUT.equals(key)) {

      placeholders.putIfAbsent("reason", "illegal_characters");
    }

    if (result.success()) {

      gui.flows.remove(player.getUniqueId());

      gui.play(player, gui.plugin.config().gui().soundSuccess());

      player.closeInventory();

    } else {

      gui.play(player, gui.plugin.config().gui().soundError());
    }

    gui.send(player, key, placeholders);
  }
}
