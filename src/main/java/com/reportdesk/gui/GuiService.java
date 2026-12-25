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

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.BreakSample;
import com.reportdesk.core.ChatSample;
import com.reportdesk.core.ChatSelectionSupport;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.MoveSample;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportChatSelection;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportNote;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.ReportStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.service.NotificationService;
import com.reportdesk.service.PostProcessService;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Inventory rendering and actions. All methods run on the main thread except {@link #loadEvidence},
 * which reads the snapshot asynchronously and then returns to the main thread before touching an
 * inventory.
 */
public final class GuiService {

  private static final int SIZE = 54;

  /**
   * Bottom navigation bar, mirroring the layout used by similar admin menus:
   *
   * <p>slot 45 previous page, 48 back, 49 refresh, 50 close, 52 hub, 53 next page.
   */
  private static final int PREVIOUS_SLOT = 45;

  private static final int BACK_SLOT = 48;

  private static final int REFRESH_SLOT = 49;

  private static final int CLOSE_SLOT = 50;

  private static final int HUB_SLOT = 52;

  private static final int NEXT_SLOT = 53;

  /** Page counter in the bottom bar, between the arrows and the back button. */
  private static final int PAGE_SLOT = 46;

  /** Row above the navigation bar, used for menu-specific action buttons. */
  private static final int ACTION_LEFT_SLOT = 38;

  private static final int ACTION_MIDDLE_SLOT = 40;

  private static final int ACTION_RIGHT_SLOT = 42;

  /**
   * Report detail layout. Renderers and click handlers both use these constants so moving a card
   * can never silently move its action. The four rows read top to bottom as identity, content,
   * primary actions and secondary actions.
   */
  static final int DETAIL_PRIORITY_SLOT = 10;

  static final int DETAIL_STATUS_SLOT = 12;

  static final int DETAIL_TARGET_SLOT = 14;

  static final int DETAIL_CLOSE_NOTE_SLOT = 16;

  static final int DETAIL_REPORT_SLOT = 19;

  static final int DETAIL_EVIDENCE_SLOT = 21;

  static final int DETAIL_NOTES_SLOT = 23;

  static final int DETAIL_CHAT_SLOT = 25;

  static final int DETAIL_CLAIM_SLOT = 28;

  static final int DETAIL_RELEASE_SLOT = 29;

  static final int DETAIL_TELEPORT_SLOT = 30;

  static final int DETAIL_VERDICT_SLOT = 32;

  static final int DETAIL_REOPEN_SLOT = 34;

  static final int DETAIL_NEXT_SLOT = 37;

  /** Reply shortcut, on the secondary action row rather than beside the report content. */
  static final int REPLIES_SLOT = 39;

  static final int DETAIL_DELETE_SLOT = 41;

  private static final int EMPTY_SLOT = 22;

  /** Header card slot, matching the reference layout used by the admin menus. */
  static final int HEADER_SLOT = 4;

  /** Utility slots on the top border row. */
  static final int TOP_LEFT_SLOT = 0;

  /** Overdue toggle badge on the top border row, next to the filter button. */
  static final int OVERDUE_BADGE_SLOT = 1;

  static final int TOP_MIDDLE_SLOT = 2;

  static final int TOP_RIGHT_SLOT = 6;

  static final int TOP_FAR_SLOT = 8;

  /**
   * 7 x 4 content grid (28 entries) framed by one row of decoration on each
   *
   * <p>side; used by every paged admin list so the layout stays identical.
   */
  static final int[] LIST_GRID = {
    10, 11, 12, 13, 14, 15, 16,
    19, 20, 21, 22, 23, 24, 25,
    28, 29, 30, 31, 32, 33, 34,
    37, 38, 39, 40, 41, 42, 43
  };

  /**
   * Dedicated toolbar row for the main queue screen. Keeping these controls inside the card
   * instead of on the frame makes the border read as one continuous shape and gives every tool a
   * predictable position.
   */
  static final int TOOLBAR_FILTER_SLOT = 10;

  static final int TOOLBAR_OVERDUE_SLOT = 11;

  static final int TOOLBAR_STATS_SLOT = 12;

  static final int TOOLBAR_SEARCH_SLOT = 14;

  static final int TOOLBAR_NEXT_SLOT = 16;

  /** Three-row content area used when row 1 is reserved for the toolbar. */
  private static final int[] CONTENT_GRID = {
    19, 20, 21, 22, 23, 24, 25,
    28, 29, 30, 31, 32, 33, 34,
    37, 38, 39, 40, 41, 42, 43
  };

  static int contentSlot(int index) {
    return CONTENT_GRID[Math.max(0, Math.min(index, CONTENT_GRID.length - 1))];
  }

  /** Capacity of the three-row content area below the queue toolbar. */
  static int contentCapacity() {
    return CONTENT_GRID.length;
  }

  /**
   * Three-tier menu frame. The four outer corners carry a crisp bright accent that bevels the
   * card edge; the outer perimeter (first/last row and column) carries the brand accent in light
   * blue so every panel reads as one cohesive bordered card; the interior background stays a
   * soft light gray. This replaces the old uniform dark-gray glass, which made each menu look
   * like a flat sea of identical panes.
   */
  private static final Material FRAME_BORDER_GLASS = Material.LIGHT_BLUE_STAINED_GLASS_PANE;

  private static final Material FRAME_PANEL_GLASS = Material.LIGHT_GRAY_STAINED_GLASS_PANE;

  /** Crisp four-corner accent: the brightest tier of the frame, beveling the card edge. */
  private static final Material FRAME_CORNER_GLASS = Material.WHITE_STAINED_GLASS_PANE;

  private static final int FILTER_STATUS_START = 10;

  private static final int FILTER_CATEGORY_SLOT = 28;

  private static final int FILTER_MINE_SLOT = 30;

  private static final int FILTER_SORT_SLOT = 32;

  private static final int FILTER_PRIORITY_SLOT = 34;

  private static final int FILTER_OVERDUE_SLOT = 36;

  private static final int FILTER_RESET_SLOT = 38;

  private static final ReportStatus[] FILTER_STATUSES = {
    null,
    ReportStatus.OPEN,
    ReportStatus.CLAIMED,
    ReportStatus.RESOLVED,
    ReportStatus.REJECTED,
    ReportStatus.DUPLICATE,
    ReportStatus.AUTO_CLOSED
  };

  private static final class FlowState {

    private String target = "";

    private String category = "";

    private String detail = "";

    private int page = 1;

    private String query = "";

    private List<ChatSample> chatSamples = List.of();

    private final Set<Integer> selectedChat = new LinkedHashSet<>();

    private boolean chatFlow;

    private void resetChat() {

      chatSamples = List.of();

      selectedChat.clear();

      chatFlow = false;
    }

    private List<ReportChatSelection> selectedChatSelections() {

      return ChatSelectionSupport.fromSamples(chatSamples, selectedChat);
    }
  }

  private static final class ChatReviewState {

    private long reportId;

    private List<ChatSample> samples = List.of();
  }

  private static final class AdminState {

    private ReportFilter filter = ReportFilter.all();

    private int page = 1;
  }

  /** Working filter + page of the player's own report history view. */
  private static final class HistoryState {

    private ReportFilter filter = ReportFilter.all();

    private int page = 1;
  }

  private final ReportDeskPlugin plugin;

  private final AdminGuiService adminGui;

  private final Map<UUID, FlowState> flows = new ConcurrentHashMap<>();

  private final Map<UUID, AdminState> adminStates = new ConcurrentHashMap<>();

  private final Map<UUID, HistoryState> historyStates = new ConcurrentHashMap<>();

  private final Map<UUID, ChatReviewState> chatReviews = new ConcurrentHashMap<>();

  private final Map<UUID, Long> lastAdminAction = new ConcurrentHashMap<>();

  /** Per-player reply cooldown, separate from the admin action map so a player's history reply
   * cannot be blocked by their own (or anyone's) admin GUI action timestamps. */
  private final Map<UUID, Long> lastPlayerReply = new ConcurrentHashMap<>();

  /** Live config instance the frame materials were last resolved from; a change triggers re-resolution. */
  private PluginConfig frameConfig;

  /** Resolved outer-perimeter frame material (defaults to the brand light-blue accent). */
  private Material frameBorderMaterial = FRAME_BORDER_GLASS;

  /** Resolved interior background material (defaults to a soft light gray). */
  private Material framePanelMaterial = FRAME_PANEL_GLASS;

  /** Resolved four-corner accent material (defaults to a crisp white bevel). */
  private Material frameCornerMaterial = FRAME_CORNER_GLASS;

  /**
   * Pre-built base stack for each frame tier, rebuilt only when the live config changes. The
   * frame fill clones one of these per empty slot instead of constructing a fresh ItemStack and
   * ItemMeta for ~50 slots on every panel open / page turn; the cloned stacks are behaviour-
   * identical (same material, display name and empty lore).
   */
  private ItemStack frameBorderStack;

  private ItemStack framePanelStack;

  private ItemStack frameCornerStack;

  /**
   * The player whose client language is rendering the current panel interaction. Every GUI entry
   * point resets this from its {@code Player} argument before rendering, and all panel work runs
   * on the main thread, so one shared field cannot mix two players' languages within a render.
   */
  private Player activeViewer;

  /** Messages in the active viewer's language, falling back to the server default. */
  Messages currentMessages() {

    return activeViewer != null ? plugin.messagesFor(activeViewer) : plugin.messages();
  }

  /** Binds the language used by {@link #currentMessages()} for the current interaction. */
  void setViewer(Player player) {

    this.activeViewer = player;
  }

  public GuiService(ReportDeskPlugin plugin) {

    this.plugin = plugin;

    this.adminGui = new AdminGuiService(plugin, this);
  }

  public AdminGuiService adminGui() {

    return adminGui;
  }

  public void forget(UUID playerId) {

    if (playerId == null) {

      return;
    }

    flows.remove(playerId);

    adminStates.remove(playerId);

    historyStates.remove(playerId);

    chatReviews.remove(playerId);

    lastAdminAction.remove(playerId);

    lastPlayerReply.remove(playerId);

    adminGui.forget(playerId);
  }

  // ---------------------------------------------------------------------

  // Player report flow

  // ---------------------------------------------------------------------

  public void beginReport(Player player) {
    setViewer(player);

    if (!plugin.config().gui().enabled()) {

      send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    FlowState flow = new FlowState();

    flow.category = plugin.config().defaultCategory();

    flows.put(player.getUniqueId(), flow);

    plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, "gui");

    openPlayerSelect(player, 1);
  }

  public void beginReport(Player player, String target) {
    setViewer(player);

    if (!plugin.config().gui().enabled()) {

      send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    FlowState flow = flow(player);

    flow.target = target == null ? "" : target.trim();

    flow.category = plugin.config().defaultCategory();

    flow.detail = "";

    flow.resetChat();

    flows.put(player.getUniqueId(), flow);

    plugin.logPlayer("REPORT_FORM_OPEN", player, 0L, flow.target + " | gui");

    openCategorySelect(player);
  }

  private FlowState flow(Player player) {
    setViewer(player);

    return flows.computeIfAbsent(
        player.getUniqueId(),
        ignored -> {
          FlowState created = new FlowState();

          created.category = plugin.config().defaultCategory();

          return created;
        });
  }

  public void openPlayerSelect(Player player, int requestedPage) {
    setViewer(player);

    FlowState flow = flow(player);

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    String query = flow.query.toLowerCase(Locale.ROOT);

    List<String> names = new ArrayList<>();

    for (Player online : Bukkit.getOnlinePlayers()) {

      if (plugin.config().limits().blockSelfReport()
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

    Inventory inventory = create(holder, MessageKeys.REPORT_MENU_TITLE_PLAYERS, Map.of());

    int index = 0;

    for (String name : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      holder.putValue(slot, name);

      inventory.setItem(
          slot,
          item(
              Material.PLAYER_HEAD,
              plugin
                  .messages()
                  .component(MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", name)),
              plugin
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
          item(Material.PAPER, currentMessages().component(MessageKeys.GUI_EMPTY), List.of()));
    }

    inventory.setItem(
        ACTION_RIGHT_SLOT,
        item(
            Material.COMPASS,
            component(MessageKeys.GUI_SEARCH_NAME),
            components(MessageKeys.GUI_SEARCH_LORE)));

    inventory.setItem(
        HUB_SLOT,
        item(
            Material.BOOK,
            component(MessageKeys.GUI_HISTORY_ENTRY_NAME),
            components(MessageKeys.GUI_HISTORY_ENTRY_LORE)));

    backButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openCategorySelect(Player player) {
    setViewer(player);

    FlowState flow = flow(player);

    if (flow.target.isBlank()) {

      send(player, MessageKeys.REPORT_TARGET_REQUIRED, Map.of());

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.CATEGORY_SELECT);

    Inventory inventory = create(holder, MessageKeys.REPORT_MENU_TITLE_CATEGORIES, Map.of());

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    int index = 0;

    for (ReportCategory category :
        plugin.config().categories().stream()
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
          currentMessages().categoryDescription(category.id());

      for (String line : descriptionLines.isEmpty() ? category.description() : descriptionLines) {

        lore.add(currentMessages().render(line, Map.of()));
      }

      inventory.setItem(
          slot,
          item(
              material(category.icon(), Material.PAPER),
              plugin
                  .messages()
                  .render(plugin.categoryDisplay(category.id()), Map.of()),
              lore));

      index++;
    }

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Freezes the target's captured chat history for this report flow and
   *
   * <p>opens the multi-select page. Chat capture itself is read from the bounded
   *
   * <p>in-memory buffer only; no IO happens here.
   */
  private void beginChatSelect(Player player) {
    setViewer(player);

    FlowState flow = flow(player);

    if (!chatPickerEnabled(flow)) {

      openConfirm(player);

      return;
    }

    List<ChatSample> history = plugin.evidence().chatHistory(flow.target);

    flow.chatSamples = history;

    flow.selectedChat.clear();

    flow.chatFlow = true;

    if (history.isEmpty()) {

      flow.chatFlow = false;

      play(player, plugin.config().gui().soundError());

      send(player, MessageKeys.REPORT_CHAT_EMPTY, Map.of("target", flow.target));

      openConfirm(player);

      return;
    }

    renderChatSelect(player, 1);
  }

  private void renderChatSelect(Player player, int requestedPage) {
    setViewer(player);

    FlowState flow = flow(player);

    if (!flow.chatFlow || !chatPickerEnabled(flow)) {

      openConfirm(player);

      return;
    }

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ChatSample> page = Page.of(flow.chatSamples, requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.paged(ReportDeskHolder.Type.CHAT_SELECT, page.page());

    Inventory inventory =
        create(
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
              "time", TimeText.absolute(sample.createdAt(), currentMessages()),
              "message", sample.message(),
              "state",
                  plugin
                      .messages()
                      .plain(
                          selected
                              ? MessageKeys.REPORT_CHAT_STATE_SELECTED
                              : MessageKeys.REPORT_CHAT_STATE_UNSELECTED));

      inventory.setItem(
          slot,
          item(
              selected ? Material.WRITTEN_BOOK : Material.PAPER,
              currentMessages().component(MessageKeys.REPORT_CHAT_ITEM_NAME, placeholders),
              currentMessages().components(MessageKeys.REPORT_CHAT_ITEM_LORE, placeholders)));

      position++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.REPORT_CHAT_EMPTY, Map.of()),
              List.of()));
    }

    backButton(inventory);

    pageNavigation(inventory, page);

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        item(
            Material.BARRIER,
            component(MessageKeys.REPORT_CHAT_CLEAR_NAME),
            components(MessageKeys.REPORT_CHAT_CLEAR_LORE)));

    inventory.setItem(
        ACTION_RIGHT_SLOT,
        item(
            Material.LIME_CONCRETE,
            plugin
                .messages()
                .component(
                    MessageKeys.REPORT_CHAT_CONTINUE,
                    Map.of(
                        "count", String.valueOf(flow.selectedChat.size()),
                        "max",
                            String.valueOf(plugin.config().reports().chatReport().maxSelected()))),
            plugin
                .messages()
                .components(
                    MessageKeys.REPORT_CHAT_CONTINUE_LORE,
                    Map.of(
                        "max",
                        String.valueOf(plugin.config().reports().chatReport().maxSelected())))));

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  private void clickChatSelect(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    FlowState flow = flow(player);

    if (slot == BACK_SLOT) {

      play(player, plugin.config().gui().soundClick());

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

      play(player, plugin.config().gui().soundClick());

      flow.selectedChat.clear();

      renderChatSelect(player, holder.page());

      return;
    }

    if (slot == ACTION_RIGHT_SLOT) {

      if (flow.selectedChat.isEmpty()) {

        play(player, plugin.config().gui().soundError());

        send(player, MessageKeys.REPORT_CHAT_SELECT_NONE, Map.of());

        return;
      }

      play(player, plugin.config().gui().soundClick());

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

      play(player, plugin.config().gui().soundClick());

    } else {

      int max = plugin.config().reports().chatReport().maxSelected();

      if (flow.selectedChat.size() >= max) {

        play(player, plugin.config().gui().soundError());

        send(player, MessageKeys.REPORT_CHAT_LIMIT, Map.of("limit", String.valueOf(max)));

        return;
      }

      flow.selectedChat.add(index);

      play(player, plugin.config().gui().soundSuccess());
    }

    renderChatSelect(player, holder.page());
  }

  private boolean chatPickerEnabled(FlowState flow) {

    if (flow == null || !plugin.config().chatReportAvailable()) {

      return false;
    }

    String configured = plugin.config().reports().chatReport().category();

    return flow.category != null && flow.category.equalsIgnoreCase(configured);
  }

  public void openConfirm(Player player) {
    setViewer(player);

    FlowState flow = flows.get(player.getUniqueId());

    if (flow == null || flow.target.isBlank()) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.CONFIRM);

    Inventory inventory = create(holder, MessageKeys.REPORT_MENU_TITLE_CONFIRM, Map.of());

    // Overview strip: the target / category / detail (and, in the chat flow, the
    // chat + edit) cards sit centered in the card body so the framed top border and
    // its corner bevels stay clean; the whole submission is still visible at a
    // glance above the action row.
    boolean targetOnline = Bukkit.getPlayerExact(flow.target) != null;

    List<String> targetLore =
        new ArrayList<>(
            currentMessages().components(
                MessageKeys.REPORT_CONFIRM_TARGET, Map.of("target", flow.target)));

    targetLore.add(currentMessages().component(targetOnline ? MessageKeys.ADMIN_GUI_ONLINE : MessageKeys.ADMIN_GUI_OFFLINE));

    inventory.setItem(
        20,
        item(
            Material.PLAYER_HEAD,
            currentMessages().component(MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", flow.target)),
            targetLore));

    ReportCategory category =
        plugin
            .config()
            .category(flow.category)
            .orElseGet(
                () ->
                    plugin
                        .config()
                        .category(plugin.config().defaultCategory())
                        .orElse(
                            new ReportCategory(
                                "other", "Other", "PAPER", List.of(), true, 0, List.of())));

    inventory.setItem(
        22,
        item(
            material(category.icon(), Material.PAPER),
            plugin
                .messages()
                .render(plugin.categoryDisplay(category.id()), Map.of()),
            List.of(
                plugin
                    .messages()
                    .component(
                        MessageKeys.REPORT_CONFIRM_CATEGORY,
                        Map.of("category", plugin.categoryDisplay(category.id()))))));

    List<String> detailLore = new ArrayList<>();

    if (flow.detail.isBlank()) {

      detailLore.add(currentMessages().component(MessageKeys.REPORT_CONFIRM_DETAIL_EMPTY));

    } else {

      detailLore.add(
          plugin
              .messages()
              .component(MessageKeys.REPORT_CONFIRM_DETAIL, Map.of("detail", flow.detail)));
    }

    inventory.setItem(24, item(Material.BOOK, component(MessageKeys.GENERAL_DETAIL), detailLore));

    if (flow.chatFlow) {

      List<ReportChatSelection> selections = flow.selectedChatSelections();

      List<String> chatLore = new ArrayList<>(components(MessageKeys.REPORT_CONFIRM_CHAT_LORE));

      if (selections.isEmpty()) {

        chatLore.add(component(MessageKeys.REPORT_CONFIRM_CHAT_EMPTY));

      } else {

        for (ReportChatSelection selection : selections) {

          chatLore.add(
              plugin
                  .messages()
                  .component(
                      MessageKeys.REPORT_CONFIRM_CHAT_LINE,
                      Map.of(
                          "time", TimeText.absolute(selection.createdAt(), currentMessages()),
                          "player", selection.playerName(),
                          "message", selection.message())));
        }
      }

      inventory.setItem(
          28,
          item(
              Material.WRITTEN_BOOK,
              plugin
                  .messages()
                  .component(
                      MessageKeys.REPORT_CONFIRM_CHAT_NAME,
                      Map.of("count", String.valueOf(selections.size()))),
              chatLore));

      inventory.setItem(
          30,
          item(
              Material.PAPER,
              component(MessageKeys.REPORT_CONFIRM_CHAT_EDIT_NAME),
              components(MessageKeys.REPORT_CONFIRM_CHAT_EDIT_LORE)));
    }

    inventory.setItem(
        44,
        accentItem(
            Material.LIME_CONCRETE,
            component(MessageKeys.REPORT_CONFIRM_SUBMIT),
            List.of(currentMessages().component(MessageKeys.GENERAL_CONFIRM)),
            Accent.PRIMARY));

    inventory.setItem(
        46,
        item(
            Material.WRITABLE_BOOK,
            component(MessageKeys.REPORT_CONFIRM_EDIT),
            List.of(currentMessages().component(MessageKeys.REPORT_DETAIL_PROMPT))));

    inventory.setItem(
        48,
        item(
            Material.OAK_DOOR,
            component(MessageKeys.GENERAL_BACK),
            List.of()));

    inventory.setItem(
        49,
        item(
            Material.SUNFLOWER,
            component(MessageKeys.ADMIN_GUI_REFRESH_NAME),
            components(MessageKeys.ADMIN_GUI_REFRESH_LORE)));

    inventory.setItem(
        52,
        item(
            Material.RED_CONCRETE,
            component(MessageKeys.REPORT_CONFIRM_CANCEL),
            List.of(currentMessages().component(MessageKeys.GENERAL_CANCEL))));

    inventory.setItem(
        53,
        item(
            Material.BOOK,
            component(MessageKeys.GUI_HISTORY_ENTRY_NAME),
            components(MessageKeys.GUI_HISTORY_ENTRY_LORE)));

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  // ---------------------------------------------------------------------

  // Admin list / detail

  // ---------------------------------------------------------------------

  public void openAdminList(Player player, ReportFilter filter, int requestedPage) {
    setViewer(player);

    AdminState state =
        adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = filter == null ? ReportFilter.all() : filter;

    state.page = Math.max(1, requestedPage);

    renderAdminList(player, state);
  }

  public void openAdminList(Player player) {
    setViewer(player);

    AdminState state =
        adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    renderAdminList(player, state);
  }

  private void renderAdminList(Player player, AdminState state) {
    setViewer(player);

    if (!plugin.config().gui().enabled()) {

      send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<Report> page = plugin.repository().page(state.filter, state.page, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.list(state.filter, page.page());

    // One unsorted snapshot feeds both the stats and the overdue count; the
    // full breakdown maps are not shown on this screen, so only the counts
    // are computed (no per-category/target/staff map merges or sorts).
    List<Report> snapshot = plugin.repository().snapshot();

    ReportStats stats = ReportStats.computeCounts(snapshot);

    String filterLabel = plugin.view().filterLabel(state.filter, currentMessages());

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("total", String.valueOf(stats.total()));

    placeholders.put("open", String.valueOf(stats.open()));

    placeholders.put("claimed", String.valueOf(stats.claimed()));

    placeholders.put("closed", String.valueOf(stats.total() - stats.open() - stats.claimed()));

    placeholders.put("overdue", String.valueOf(overdueCount(snapshot)));

    placeholders.put("filter", filterLabel);

    placeholders.put("query", state.filter.query().isBlank() ? "-" : state.filter.query());

    placeholders.put("page", String.valueOf(page.page()));

    placeholders.put("pages", String.valueOf(page.totalPages()));

    Inventory inventory = create(holder, MessageKeys.ADMIN_GUI_QUEUE_TITLE, placeholders);

    header(
        inventory,
        Material.BELL,
        MessageKeys.ADMIN_GUI_QUEUE_HEADER_NAME,
        currentMessages().components(MessageKeys.ADMIN_GUI_QUEUE_HEADER_LORE, placeholders));

    Map<String, String> filterPlaceholders = Map.of("status", filterLabel);

    inventory.setItem(
        TOOLBAR_FILTER_SLOT,
        item(
            Material.HOPPER,
            currentMessages().component(MessageKeys.GUI_FILTER_NAME, filterPlaceholders),
            currentMessages().components(MessageKeys.GUI_FILTER_LORE, filterPlaceholders)));

    String overdueState =
        plugin
            .messages()
            .plain(
                state.filter.overdueOnly()
                    ? MessageKeys.GENERAL_ENABLED
                    : MessageKeys.GENERAL_DISABLED);

    inventory.setItem(
        TOOLBAR_OVERDUE_SLOT,
        item(
            Material.CLOCK,
            plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_OVERDUE_NAME, Map.of("state", overdueState)),
            plugin
                .messages()
                .components(MessageKeys.GUI_FILTER_OVERDUE_LORE, Map.of("state", overdueState))));

    inventory.setItem(
        TOOLBAR_STATS_SLOT,
        item(
            Material.BOOK,
            currentMessages().component(MessageKeys.GUI_STATS_NAME),
            plugin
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
        item(
            Material.COMPASS,
            currentMessages().component(MessageKeys.GUI_SEARCH_NAME),
            currentMessages().components(MessageKeys.GUI_SEARCH_LORE)));

    // The "next pending" shortcut is only actionable while at least one report is open; with an
    // empty queue it is rendered as a greyed card with the localized reason instead of a live
    // button that would send a chat message (dismissing the open container on some clients).
    inventory.setItem(
        TOOLBAR_NEXT_SLOT,
        hasNextPending(plugin.repository().openCount())
            ? item(
                Material.SPECTRAL_ARROW,
                currentMessages().component(MessageKeys.ADMIN_GUI_QUICK_NEXT_NAME),
                currentMessages().components(MessageKeys.ADMIN_GUI_QUICK_NEXT_LORE))
            : mutedItem(MessageKeys.ADMIN_GUI_QUICK_NEXT_NAME, MessageKeys.ADMIN_GUI_NO_OPEN));

    int index = 0;

    long now = System.currentTimeMillis();

    for (Report report : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = contentSlot(index);

      holder.putReportId(slot, report.id());

      Map<String, String> itemPlaceholders = plugin.notification().placeholders(report);

      // Queue entries are built from three layers: the priority word keeps its
      // status color, the gray id/target structure follows, and open reports
      // that passed their SLA gain a red overdue flag.
      String name =
          currentMessages().component(NotificationService.priorityKey(report.priority()))
              + currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_NAME, itemPlaceholders);

      boolean overdue =
          report.status() == ReportStatus.OPEN && report.isOverdue(now);

      if (overdue) {

        name =
            name + currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_OVERDUE, Map.of());
      }

      List<String> lore =
          new ArrayList<>(
              currentMessages().components(MessageKeys.GUI_LIST_ITEM_LORE, itemPlaceholders));

      if (report.smartScore() > 0) {

        lore.add(
            plugin
                .messages()
                .component(
                    MessageKeys.ADMIN_GUI_STATS_LINE,
                    Map.of(
                        "key", currentMessages().plain(MessageKeys.GENERAL_SMART_SCORE),
                        "value", String.valueOf(report.smartScore()))));
      }

      if (report.status() == ReportStatus.OPEN) {

        lore.add(currentMessages().component(MessageKeys.ADMIN_GUI_QUEUE_ITEM_QUICK_CLAIM, Map.of()));
      }

      // Overdue and urgent entries get a subtle glow so they stand out in a crowded queue
      // without changing their status colour or any of the existing text.
      boolean highlight = overdue || report.priority() == ReportPriority.URGENT;

      inventory.setItem(
          slot,
          accentItem(
              statusMaterial(report.status()), name, lore, highlight ? Accent.PRIMARY : Accent.NONE));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(Material.PAPER, currentMessages().component(MessageKeys.GUI_EMPTY), List.of()));
    }

    backButton(inventory);

    hubButton(inventory);

    refreshButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  /** Counts overdue reports within a single snapshot instead of re-copying the whole map. */
  private static int overdueCount(Collection<Report> reports) {

    long now = System.currentTimeMillis();

    int count = 0;

    for (Report report : reports) {

      if (report.isOverdue(now)) {

        count++;
      }
    }

    return count;
  }

  /**
   * Filter menu used by the admin list. Every click updates the working filter
   *
   * <p>in {@link AdminState} and re-renders this inventory; the back button
   *
   * <p>applies it to the list.
   */
  public void openFilter(Player player, ReportFilter filter, int page) {
    setViewer(player);

    AdminState state =
        adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = filter == null ? ReportFilter.all() : filter;

    state.page = Math.max(1, page);

    renderFilter(player, state);
  }

  private void renderFilter(Player player, AdminState state) {
    setViewer(player);

    if (!plugin.config().gui().enabled()) {

      send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.filter(state.filter, state.page);

    List<Report> snapshot = plugin.repository().snapshot();

    ReportStats stats = ReportStats.computeCounts(snapshot);

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("total", String.valueOf(stats.total()));

    placeholders.put("open", String.valueOf(stats.open()));

    placeholders.put("claimed", String.valueOf(stats.claimed()));

    placeholders.put("overdue", String.valueOf(overdueCount(snapshot)));

    placeholders.put("filter", plugin.view().filterLabel(state.filter, currentMessages()));

    Inventory inventory = create(holder, MessageKeys.GUI_FILTER_MENU_TITLE, placeholders);

    header(
        inventory,
        Material.HOPPER,
        MessageKeys.ADMIN_GUI_FILTER_HEADER_NAME,
        currentMessages().components(MessageKeys.ADMIN_GUI_FILTER_HEADER_LORE, placeholders));

    for (int index = 0; index < FILTER_STATUSES.length; index++) {

      ReportStatus status = FILTER_STATUSES[index];

      int slot = FILTER_STATUS_START + index;

      boolean selected =
          status == null
              ? state.filter.statuses().isEmpty()
              : state.filter.statuses().contains(status);

      List<String> lore = new ArrayList<>(components(MessageKeys.GUI_FILTER_STATUS_LORE));

      if (selected) {

        lore.add(component(MessageKeys.GUI_FILTER_SELECTED));
      }

      inventory.setItem(
          slot,
          item(
              status == null ? Material.NETHER_STAR : statusMaterial(status),
              status == null
                  ? component(MessageKeys.STATUS_ALL)
                  : component(NotificationService.statusKey(status)),
              lore));
    }

    String category =
        state.filter.category().isBlank()
            ? currentMessages().plain(MessageKeys.GUI_FILTER_ALL_CATEGORIES)
            : plugin.categoryDisplay(state.filter.category());

    inventory.setItem(
        FILTER_CATEGORY_SLOT,
        item(
            Material.CHEST,
            plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_CATEGORY_NAME, Map.of("category", category)),
            components(MessageKeys.GUI_FILTER_CATEGORY_LORE)));

    String mine =
        state.filter.claimedBy() == null
            ? currentMessages().plain(MessageKeys.GENERAL_DISABLED)
            : currentMessages().plain(MessageKeys.GENERAL_ENABLED);

    inventory.setItem(
        FILTER_MINE_SLOT,
        item(
            Material.PLAYER_HEAD,
            currentMessages().component(MessageKeys.GUI_FILTER_MINE_NAME, Map.of("state", mine)),
            components(MessageKeys.GUI_FILTER_MINE_LORE)));

    String sort =
        switch (state.filter.sort()) {
          case OLDEST -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_OLDEST);

          case PRIORITY -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_PRIORITY);

          case SMART -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_SMART);

          default -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_NEWEST);
        };

    inventory.setItem(
        FILTER_SORT_SLOT,
        item(
            Material.CLOCK,
            currentMessages().component(MessageKeys.GUI_FILTER_SORT_NAME, Map.of("sort", sort)),
            components(MessageKeys.GUI_FILTER_SORT_LORE)));

    String priority =
        state.filter.priorities().isEmpty()
            ? currentMessages().plain(MessageKeys.GUI_FILTER_ALL_PRIORITIES)
            : plugin
                .messages()
                .plain(
                    NotificationService.priorityKey(state.filter.priorities().iterator().next()));

    inventory.setItem(
        FILTER_PRIORITY_SLOT,
        item(
            Material.EXPERIENCE_BOTTLE,
            plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_PRIORITY_NAME, Map.of("priority", priority)),
            components(MessageKeys.GUI_FILTER_PRIORITY_LORE)));

    inventory.setItem(
        FILTER_OVERDUE_SLOT,
        item(
            Material.CLOCK,
            currentMessages().component(MessageKeys.GUI_FILTER_OVERDUE_NAME),
            components(
                MessageKeys.GUI_FILTER_OVERDUE_LORE,
                Map.of(
                    "state",
                    plugin
                        .messages()
                        .plain(
                            state.filter.overdueOnly()
                                ? MessageKeys.GENERAL_ENABLED
                                : MessageKeys.GENERAL_DISABLED)))));

    inventory.setItem(
        FILTER_RESET_SLOT,
        item(
            Material.BARRIER,
            component(MessageKeys.GUI_FILTER_RESET_NAME),
            components(MessageKeys.GUI_FILTER_RESET_LORE)));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openDetail(Player player, long reportId) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    openDetail(player, report);
  }

  public void openDetail(Player player, Report report) {
    setViewer(player);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.ADMIN_DETAIL, report.id());

    Map<String, String> placeholders = plugin.notification().placeholders(report);

    placeholders.put(
        "targetOpen", String.valueOf(plugin.repository().countOpenForTarget(report.targetName())));

    placeholders.put(
        "targetTotal", String.valueOf(plugin.repository().countForTarget(report.targetName())));

    // Resolve each permission once so every action button can be laid out with a consistent
    // available / muted treatment instead of looking clickable and failing only on click.
    boolean canAdmin = player.hasPermission("reportdesk.admin");
    boolean canClose = player.hasPermission("reportdesk.admin.close");
    boolean canDelete = player.hasPermission("reportdesk.admin.delete");
    boolean targetOnline = Bukkit.getPlayerExact(report.targetName()) != null;
    boolean hasNext = plugin.repository().openCount() > (report.isOpen() ? 1 : 0);

    Inventory inventory = create(holder, MessageKeys.GUI_DETAIL_TITLE, placeholders);

    // Top strip: priority card, status-colored banner and target card.
    Material priorityMaterial =
        switch (report.priority()) {
          case URGENT -> Material.NETHER_STAR;

          case HIGH -> Material.GOLD_INGOT;

          case NORMAL -> Material.IRON_INGOT;

          case LOW -> Material.STONE;
        };

    List<String> priorityLore = new ArrayList<>();

    priorityLore.add(
        plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", currentMessages().plain(MessageKeys.GENERAL_PRIORITY),
                    "value",
                        plugin
                            .messages()
                            .plain(NotificationService.priorityKey(report.priority())))));

    priorityLore.add(
        plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", currentMessages().plain(MessageKeys.GENERAL_SLA),
                    "value", placeholders.get("sla"))));

    if (report.smartScore() > 0) {

      priorityLore.add(
          plugin
              .messages()
              .component(
                  MessageKeys.ADMIN_GUI_STATS_LINE,
                  Map.of(
                      "key", currentMessages().plain(MessageKeys.GENERAL_SMART_SCORE),
                      "value", String.valueOf(report.smartScore()))));
    }

    inventory.setItem(
        DETAIL_PRIORITY_SLOT,
        item(
            priorityMaterial,
            currentMessages().component(NotificationService.priorityKey(report.priority())),
            priorityLore));

    inventory.setItem(
        DETAIL_STATUS_SLOT,
        item(
            statusMaterial(report.status()),
            currentMessages().component(MessageKeys.GUI_DETAIL_INFO_NAME, placeholders),
            currentMessages().components(MessageKeys.GUI_DETAIL_INFO_LORE, placeholders)));

    List<String> targetLore = new ArrayList<>();

    targetLore.add(
        plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", currentMessages().plain(MessageKeys.GENERAL_TARGET),
                    "value", report.targetName())));

    targetLore.add(
        plugin
            .messages()
            .component(
                targetOnline ? MessageKeys.ADMIN_GUI_ONLINE : MessageKeys.ADMIN_GUI_OFFLINE));

    targetLore.add(
        plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", currentMessages().plain(MessageKeys.GENERAL_TARGET_HISTORY),
                    "value",
                        plugin
                            .messages()
                            .plain(
                                MessageKeys.GENERAL_TARGET_HISTORY_VALUE,
                                Map.of(
                                    "open", placeholders.get("targetOpen"),
                                    "total", placeholders.get("targetTotal"))))));

    inventory.setItem(
        DETAIL_TARGET_SLOT,
        item(
            Material.PLAYER_HEAD,
            plugin
                .messages()
                .component(
                    MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", report.targetName())),
            targetLore));

    inventory.setItem(
        DETAIL_REPORT_SLOT,
        item(
            Material.WRITABLE_BOOK,
            currentMessages().component(MessageKeys.GUI_DETAIL_DETAIL_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_DETAIL_LORE,
                    Map.of(
                        "detail",
                        report.detail().isBlank()
                            ? currentMessages().plain(MessageKeys.GENERAL_NONE)
                            : report.detail()))));

    inventory.setItem(
        DETAIL_EVIDENCE_SLOT,
        item(
            Material.SPYGLASS,
            currentMessages().component(MessageKeys.GUI_DETAIL_EVIDENCE_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_EVIDENCE_LORE,
                    Map.of(
                        "state",
                        plugin
                            .messages()
                            .plain(
                                plugin.config().evidence().enabled()
                                    ? MessageKeys.GENERAL_ENABLED
                                    : MessageKeys.GENERAL_DISABLED)))));

    inventory.setItem(
        DETAIL_NOTES_SLOT,
        item(
            Material.PAPER,
            currentMessages().component(MessageKeys.GUI_DETAIL_NOTES_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_NOTES_LORE,
                    Map.of("count", String.valueOf(report.notes().size())))));

    inventory.setItem(
        DETAIL_CLOSE_NOTE_SLOT,
        item(
            Material.NAME_TAG,
            currentMessages().component(MessageKeys.GUI_DETAIL_CLOSE_NOTE_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_CLOSE_NOTE_LORE,
                    Map.of(
                        "note",
                        report.closeNote().isBlank()
                            ? currentMessages().plain(MessageKeys.GENERAL_NONE)
                            : report.closeNote()))));

    if (!report.chatSelections().isEmpty()) {

      inventory.setItem(
          DETAIL_CHAT_SLOT,
          item(
              Material.WRITTEN_BOOK,
              plugin
                  .messages()
                  .component(
                      MessageKeys.ADMIN_GUI_CHAT_REVIEW_NAME,
                      Map.of("count", String.valueOf(report.chatSelections().size()))),
              plugin
                  .messages()
                  .components(
                      MessageKeys.ADMIN_GUI_CHAT_REVIEW_LORE,
                      Map.of("count", String.valueOf(report.chatSelections().size())))));
    }

    inventory.setItem(
        DETAIL_CLAIM_SLOT,
        actionItem(
            "claim",
            Material.LIME_DYE,
            MessageKeys.GUI_DETAIL_CLAIM_NAME,
            MessageKeys.GUI_DETAIL_CLAIM_LORE,
            detailActionState(
                "claim", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.PRIMARY));

    inventory.setItem(
        DETAIL_RELEASE_SLOT,
        actionItem(
            "release",
            Material.GRAY_DYE,
            MessageKeys.GUI_DETAIL_RELEASE_NAME,
            MessageKeys.GUI_DETAIL_RELEASE_LORE,
            detailActionState(
                "release", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_TELEPORT_SLOT,
        actionItem(
            "teleport",
            Material.ENDER_PEARL,
            MessageKeys.GUI_DETAIL_TELEPORT_NAME,
            MessageKeys.GUI_DETAIL_TELEPORT_LORE,
            detailActionState(
                "teleport", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_VERDICT_SLOT,
        actionItem(
            "close",
            Material.REDSTONE,
            MessageKeys.GUI_DETAIL_CLOSE_NAME,
            MessageKeys.GUI_DETAIL_CLOSE_LORE,
            detailActionState(
                "close", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.PRIMARY));

    inventory.setItem(
        DETAIL_REOPEN_SLOT,
        actionItem(
            "reopen",
            Material.GREEN_DYE,
            MessageKeys.GUI_DETAIL_REOPEN_NAME,
            MessageKeys.GUI_DETAIL_REOPEN_LORE,
            detailActionState(
                "reopen", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_NEXT_SLOT,
        actionItem(
            "next",
            Material.SPECTRAL_ARROW,
            MessageKeys.GUI_DETAIL_NEXT_NAME,
            MessageKeys.GUI_DETAIL_NEXT_LORE,
            detailActionState(
                "next", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.PRIMARY,
            placeholders));

    inventory.setItem(
        DETAIL_DELETE_SLOT,
        actionItem(
            "delete",
            Material.BARRIER,
            MessageKeys.GUI_DETAIL_DELETE_NAME,
            MessageKeys.GUI_DETAIL_DELETE_LORE,
            detailActionState(
                "delete", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.DANGER));

    inventory.setItem(
        REPLIES_SLOT,
        item(
            Material.WRITABLE_BOOK,
            currentMessages().component(MessageKeys.GUI_DETAIL_REPLIES_NAME, placeholders),
            currentMessages().components(MessageKeys.GUI_DETAIL_REPLIES_LORE, placeholders)));

    inventory.setItem(
        REFRESH_SLOT,
        item(
            Material.SUNFLOWER,
            component(MessageKeys.ADMIN_GUI_REFRESH_NAME),
            components(MessageKeys.ADMIN_GUI_REFRESH_LORE)));

    backButton(inventory);

    hubButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openVerdict(Player player, long reportId) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.VERDICT, report.id());

    Map<String, String> summaryPlaceholders = plugin.notification().placeholders(report);

    summaryPlaceholders.put(
        "targetOpen", String.valueOf(plugin.repository().countOpenForTarget(report.targetName())));

    summaryPlaceholders.put(
        "targetTotal", String.valueOf(plugin.repository().countForTarget(report.targetName())));

    Inventory inventory =
        create(holder, MessageKeys.GUI_VERDICT_TITLE, Map.of("id", String.valueOf(report.id())));

    // Summary card so the judge always sees which report is on the table.
    inventory.setItem(
        4,
        item(
            Material.BOOK,
            currentMessages().component(MessageKeys.GUI_DETAIL_INFO_NAME, summaryPlaceholders),
            plugin
                .messages()
                .components(MessageKeys.GUI_DETAIL_INFO_LORE, summaryPlaceholders)));

    inventory.setItem(
        11,
        accentItem(
            Material.LIME_CONCRETE,
            component(MessageKeys.GUI_VERDICT_RESOLVED_NAME),
            components(MessageKeys.GUI_VERDICT_RESOLVED_LORE),
            Accent.PRIMARY));

    inventory.setItem(
        13,
        item(
            Material.RED_CONCRETE,
            component(MessageKeys.GUI_VERDICT_REJECTED_NAME),
            components(MessageKeys.GUI_VERDICT_REJECTED_LORE)));

    inventory.setItem(
        15,
        item(
            Material.GRAY_CONCRETE,
            component(MessageKeys.GUI_VERDICT_DUPLICATE_NAME),
            components(MessageKeys.GUI_VERDICT_DUPLICATE_LORE)));

    inventory.setItem(
        17,
        item(
            Material.YELLOW_CONCRETE,
            component(MessageKeys.GUI_VERDICT_INSUFFICIENT_NAME),
            components(MessageKeys.GUI_VERDICT_INSUFFICIENT_LORE)));

    inventory.setItem(
        45,
        item(
            Material.SPECTRAL_ARROW,
            currentMessages().component(MessageKeys.GUI_DETAIL_NEXT_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_NEXT_LORE,
                    Map.of("count", String.valueOf(plugin.repository().openCount())))));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openDelete(Player player, long reportId) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.DELETE, report.id());

    Inventory inventory =
        create(holder, MessageKeys.GUI_DELETE_TITLE, Map.of("id", String.valueOf(report.id())));

    inventory.setItem(
        11,
        accentItem(
            Material.BARRIER,
            component(MessageKeys.GUI_DELETE_YES_NAME),
            components(MessageKeys.GUI_DELETE_YES_LORE),
            Accent.DANGER));

    inventory.setItem(
        15,
        accentItem(
            Material.LIME_DYE,
            component(MessageKeys.GUI_DELETE_NO_NAME),
            components(MessageKeys.GUI_DELETE_NO_LORE),
            Accent.PRIMARY));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openNotes(Player player, long reportId, int requestedPage) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportNote> page = Page.of(report.notes(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.NOTES, report.id(), page.page());

    Inventory inventory =
        create(holder, MessageKeys.GUI_NOTES_TITLE, Map.of("id", String.valueOf(report.id())));

    int index = 0;

    for (ReportNote note : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      Map<String, String> placeholders =
          Map.of(
              "author", note.authorName(),
              "time", TimeText.absolute(note.createdAt(), currentMessages()),
              "text", note.text());

      inventory.setItem(
          slot,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.GUI_NOTES_ITEM_NAME, placeholders),
              currentMessages().components(MessageKeys.GUI_NOTES_ITEM_LORE, placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER, currentMessages().component(MessageKeys.GUI_NOTES_EMPTY), List.of()));
    }

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        item(
            Material.EMERALD,
            component(MessageKeys.GUI_NOTES_ADD_NAME),
            components(MessageKeys.GUI_NOTES_ADD_LORE)));

    backButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openReplies(Player player, long reportId, int requestedPage) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportReply> page = Page.of(report.replies(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.REPLIES, report.id(), page.page());

    Map<String, String> title =
        Map.of(
            "id", String.valueOf(report.id()),
            "target", report.targetName());

    Inventory inventory = create(holder, MessageKeys.GUI_REPLIES_TITLE, title);

    int index = 0;

    for (ReportReply reply : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      Map<String, String> placeholders =
          Map.of(
              "author", reply.authorName(),
              "time", TimeText.absolute(reply.createdAt(), currentMessages()),
              "text", reply.text(),
              "role",
                  plugin
                      .messages()
                      .plain(
                          reply.staff()
                              ? MessageKeys.GENERAL_STAFF
                              : MessageKeys.GENERAL_REPORTER));

      inventory.setItem(
          slot,
          item(
              reply.staff() ? Material.WRITTEN_BOOK : Material.PAPER,
              currentMessages().component(MessageKeys.GUI_REPLIES_ITEM_NAME, placeholders),
              currentMessages().components(MessageKeys.GUI_REPLIES_ITEM_LORE, placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.GUI_REPLIES_EMPTY),
              List.of()));
    }

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        item(
            Material.EMERALD,
            component(MessageKeys.GUI_REPLIES_ADD_NAME),
            components(MessageKeys.GUI_REPLIES_ADD_LORE)));

    backButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openEvidence(Player player, Report report, Evidence evidence) {
    setViewer(player);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.EVIDENCE, report == null ? 0L : report.id());

    Map<String, String> titlePlaceholders =
        report == null
            ? Map.of("id", "?", "target", "")
            : plugin.notification().placeholders(report);

    Inventory inventory = create(holder, MessageKeys.GUI_DETAIL_TITLE, titlePlaceholders);

    if (evidence == null) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.EVIDENCE_NOT_CAPTURED),
              List.of()));

      closeButton(inventory);

      fill(inventory, holder);

      player.openInventory(inventory);

      return;
    }

    inventory.setItem(
        4,
        item(
            Material.PLAYER_HEAD,
            currentMessages().component(MessageKeys.GENERAL_EVIDENCE),
            plugin.view().evidenceSummary(evidence, currentMessages())));

    if (!evidence.world().isBlank()) {

      inventory.setItem(
          10,
          item(
              Material.GRASS_BLOCK,
              plugin
                  .messages()
                  .component(
                      MessageKeys.EVIDENCE_LOCATION,
                      Map.of(
                          "world", evidence.world(),
                          "x", format(evidence.x()),
                          "y", format(evidence.y()),
                          "z", format(evidence.z()))),
              List.of()));
    }

    if (!evidence.gameMode().isBlank()) {

      inventory.setItem(
          12,
          item(
              Material.COMMAND_BLOCK,
              plugin
                  .messages()
                  .component(MessageKeys.EVIDENCE_GAME_MODE, Map.of("mode", evidence.gameMode())),
              List.of()));
    }

    inventory.setItem(
        14,
        item(
            Material.GOLDEN_APPLE,
            plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_HEALTH,
                    Map.of(
                        "health", format(evidence.health()),
                        "food", String.valueOf(evidence.foodLevel()),
                        "level", String.valueOf(evidence.expLevel()),
                        "ping", String.valueOf(evidence.ping()))),
            List.of()));

    List<String> inventoryLore = new ArrayList<>();

    for (String line : evidence.inventory()) {

      inventoryLore.add(line);
    }

    if (inventoryLore.isEmpty()) {

      inventoryLore.add(currentMessages().component(MessageKeys.EVIDENCE_INVENTORY_EMPTY));
    }

    inventory.setItem(
        20,
        item(
            Material.CHEST,
            plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_INVENTORY,
                    Map.of("count", String.valueOf(evidence.inventory().size()), "items", "")),
            inventoryLore));

    if (!evidence.armor().isEmpty()) {

      List<String> armorLore = new ArrayList<>();

      for (String line : evidence.armor()) {

        armorLore.add(line);
      }

      inventory.setItem(
          22,
          item(
              Material.IRON_CHESTPLATE,
              currentMessages().component(MessageKeys.EVIDENCE_ARMOR, Map.of("items", "")),
              armorLore));
    }

    List<String> chatLore = new ArrayList<>();

    for (ChatSample sample : evidence.chat()) {

      chatLore.add(
          plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_CHAT_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), currentMessages()),
                      "player", sample.playerName(),
                      "message", sample.message())));
    }

    if (chatLore.isEmpty()) {

      chatLore.add(currentMessages().component(MessageKeys.EVIDENCE_CHAT_EMPTY));
    }

    inventory.setItem(
        24,
        item(
            Material.WRITABLE_BOOK,
            currentMessages().component(MessageKeys.EVIDENCE_CHAT),
            chatLore));

    List<String> breakLore = new ArrayList<>();

    for (BreakSample sample : evidence.blockBreaks()) {

      breakLore.add(
          plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_BLOCK_BREAK_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), currentMessages()),
                      "world", sample.world(),
                      "x", String.valueOf(sample.x()),
                      "y", String.valueOf(sample.y()),
                      "z", String.valueOf(sample.z()),
                      "material", sample.material())));
    }

    inventory.setItem(
        30,
        item(
            Material.IRON_PICKAXE,
            plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_BLOCK_BREAK,
                    Map.of("count", String.valueOf(evidence.blockBreaks().size()))),
            breakLore));

    List<String> moveLore = new ArrayList<>();

    for (MoveSample sample : evidence.movement()) {

      moveLore.add(
          plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_MOVEMENT_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), currentMessages()),
                      "world", sample.world(),
                      "x", format(sample.x()),
                      "y", format(sample.y()),
                      "z", format(sample.z()),
                      "ground",
                          plugin
                              .messages()
                              .plain(
                                  sample.onGround()
                                      ? MessageKeys.GENERAL_YES
                                      : MessageKeys.GENERAL_NO))));
    }

    inventory.setItem(
        32,
        item(
            Material.FEATHER,
            plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_MOVEMENT,
                    Map.of("count", String.valueOf(evidence.movement().size()))),
            moveLore));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Reads evidence off the main thread and only opens the inventory once the
   *
   * <p>snapshot has been loaded.
   */
  public void loadEvidence(Player player, Report report) {
    setViewer(player);

    if (!plugin.config().evidence().enabled()) {

      send(player, MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of());

      return;
    }

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    if (!report.evidence().present()) {

      send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", String.valueOf(report.id())));

      return;
    }

    send(player, MessageKeys.GUI_EVIDENCE_LOADING, Map.of());

    plugin
        .evidence()
        .load(report.id())
        .whenComplete(
            (loaded, throwable) ->
                runSync(
                    player,
                    () -> {
                      if (!player.isOnline()) {

                        return;
                      }

                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning(
                                "Failed to load evidence #"
                                    + report.id()
                                    + ": "
                                    + throwable.getMessage());

                        send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      if (loaded.isEmpty()) {

                        send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      openEvidence(player, report, loaded.get());
                    }));
  }

  /**
   * Loads the persisted evidence snapshot off the main thread, then shows the
   *
   * <p>full target chat history with the reporter's selections highlighted.
   */
  public void loadChatReview(Player player, Report report) {
    setViewer(player);

    if (!plugin.config().evidence().enabled()) {

      send(player, MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of());

      return;
    }

    if (report == null) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    if (report.chatSelections().isEmpty()) {

      send(player, MessageKeys.ADMIN_GUI_CHAT_EMPTY, Map.of());

      return;
    }

    if (!report.evidence().present()) {

      send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", String.valueOf(report.id())));

      return;
    }

    send(player, MessageKeys.GUI_EVIDENCE_LOADING, Map.of());

    plugin
        .evidence()
        .load(report.id())
        .whenComplete(
            (loaded, throwable) ->
                runSync(
                    player,
                    () -> {
                      if (!player.isOnline()) {

                        return;
                      }

                      if (throwable != null) {

                        plugin
                            .getLogger()
                            .warning(
                                "Failed to load chat evidence #"
                                    + report.id()
                                    + ": "
                                    + throwable.getMessage());

                        send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      if (loaded.isEmpty()) {

                        send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      openChatReview(player, report, loaded.get(), 1);
                    }));
  }

  public void openChatReview(Player player, Report report, Evidence evidence, int requestedPage) {
    setViewer(player);

    if (report == null || evidence == null) {

      send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", "?"));

      return;
    }

    List<ChatSample> history =
        ChatSelectionSupport.chronological(evidence.chat(), report.targetName());

    ChatReviewState state =
        chatReviews.computeIfAbsent(player.getUniqueId(), ignored -> new ChatReviewState());

    state.reportId = report.id();

    state.samples = history;

    renderChatReview(player, report, state, requestedPage);
  }

  private void renderChatReview(
      Player player, Report report, ChatReviewState state, int requestedPage) {
    setViewer(player);

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ChatSample> page = Page.of(state.samples, requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.ADMIN_CHAT, report.id(), page.page());

    Map<String, String> title =
        Map.of(
            "target", report.targetName(),
            "page", String.valueOf(page.page()),
            "pages", String.valueOf(page.totalPages()));

    Inventory inventory = create(holder, MessageKeys.ADMIN_GUI_CHAT_TITLE, title);

    Map<String, String> summary =
        Map.of(
            "total", String.valueOf(state.samples.size()),
            "selected", String.valueOf(report.chatSelections().size()),
            "page", String.valueOf(page.page()),
            "pages", String.valueOf(page.totalPages()));

    inventory.setItem(
        4,
        item(
            Material.WRITTEN_BOOK,
            currentMessages().component(MessageKeys.ADMIN_GUI_CHAT_SUMMARY_NAME, summary),
            currentMessages().components(MessageKeys.ADMIN_GUI_CHAT_SUMMARY_LORE, summary)));

    int index = 0;

    for (ChatSample sample : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      boolean selected = ChatSelectionSupport.isSelected(report.chatSelections(), sample);

      Map<String, String> placeholders =
          Map.of(
              "player", sample.playerName(),
              "time", TimeText.absolute(sample.createdAt(), currentMessages()),
              "message", sample.message());

      inventory.setItem(
          slot,
          item(
              selected ? Material.WRITTEN_BOOK : Material.PAPER,
              plugin
                  .messages()
                  .component(
                      selected
                          ? MessageKeys.ADMIN_GUI_CHAT_SELECTED_NAME
                          : MessageKeys.ADMIN_GUI_CHAT_ITEM_NAME,
                      placeholders),
              plugin
                  .messages()
                  .components(
                      selected
                          ? MessageKeys.ADMIN_GUI_CHAT_SELECTED_LORE
                          : MessageKeys.ADMIN_GUI_CHAT_ITEM_LORE,
                      placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.ADMIN_GUI_CHAT_EMPTY),
              List.of()));
    }

    pageNavigation(inventory, page);

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  private void clickAdminChat(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      play(player, plugin.config().gui().soundClick());

      openDetail(player, holder.reportId());

      return;
    }

    if (slot != PREVIOUS_SLOT && slot != NEXT_SLOT) {

      return;
    }

    Report report = plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      send(
          player,
          MessageKeys.GENERAL_REPORT_NOT_FOUND,
          Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    ChatReviewState state = chatReviews.get(player.getUniqueId());

    if (state == null || state.reportId != report.id() || state.samples.isEmpty()) {

      loadChatReview(player, report);

      return;
    }

    int target = slot == PREVIOUS_SLOT ? holder.page() - 1 : holder.page() + 1;

    renderChatReview(player, report, state, target);
  }

  public void showStats(Player player) {
    setViewer(player);

    if (player == null) {

      return;
    }

    player.closeInventory();

    plugin.view().sendStats(player);
  }

  // ---------------------------------------------------------------------

  // Player report history (view-only: players can never modify or delete
  // their own reports from these screens; only staff actions exist on the
  // admin side, all of which are permission-gated elsewhere)

  // ---------------------------------------------------------------------

  /** The filter every history screen works with: always restricted to one player's own reports. */
  private ReportFilter ownBaseFilter(Player player) {
    setViewer(player);

    return ReportFilter.all().withReporter(player.getUniqueId());
  }

  /** Opens the player's report history list with the given status/category/sort filter. */
  public void openHistory(Player player, ReportFilter filter, int requestedPage) {
    setViewer(player);

    if (!plugin.config().gui().enabled()) {

      send(player, MessageKeys.REPORT_GUI_DISABLED, Map.of());

      return;
    }

    if (!plugin.repository().isReady()) {

      send(player, MessageKeys.GENERAL_LOADING, Map.of());

      return;
    }

    renderHistoryList(player, (filter == null ? ReportFilter.all() : filter), requestedPage);
  }

  private void renderHistoryList(Player player, ReportFilter filter, int requestedPage) {
    setViewer(player);

    // The reporter restriction is forced here regardless of the incoming
    // filter, so a tampered or stale filter can never leak other players' data.
    ReportFilter effective = filter.withReporter(player.getUniqueId());

    HistoryState state =
        historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    state.filter = effective;

    state.page = Math.max(1, requestedPage);

    int pageSize = Math.min(plugin.config().reports().guiPageSize(), listCapacity());

    Page<Report> page = plugin.repository().page(effective, state.page, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.historyList(effective, page.page());

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put("page", String.valueOf(page.page()));

    placeholders.put("pages", String.valueOf(page.totalPages()));

    placeholders.put("total", String.valueOf(page.totalItems()));

    placeholders.put("filter", plugin.view().filterLabel(effective, currentMessages()));

    List<Report> own = plugin.repository().byReporter(player.getUniqueId());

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

    Inventory inventory = create(holder, MessageKeys.GUI_HISTORY_TITLE, Map.of("page", String.valueOf(page.page()), "pages", String.valueOf(page.totalPages()), "total", String.valueOf(page.totalItems())));

    header(
        inventory,
        Material.BOOK,
        MessageKeys.GUI_HISTORY_HEADER_NAME,
        currentMessages().components(MessageKeys.GUI_HISTORY_HEADER_LORE, placeholders));

    inventory.setItem(
        TOP_LEFT_SLOT,
        item(
            Material.HOPPER,
            currentMessages().component(MessageKeys.GUI_FILTER_NAME, Map.of("status", plugin.view().filterLabel(effective, currentMessages()))),
            currentMessages().components(MessageKeys.GUI_FILTER_LORE, Map.of("status", plugin.view().filterLabel(effective, currentMessages())))));

    inventory.setItem(
        TOP_RIGHT_SLOT,
        item(
            Material.COMPASS,
            currentMessages().component(MessageKeys.GUI_SEARCH_NAME),
            currentMessages().components(MessageKeys.GUI_SEARCH_LORE)));

    int index = 0;

    for (Report report : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      holder.putReportId(slot, report.id());

      inventory.setItem(
          slot,
          item(
              statusMaterial(report.status()),
              plugin
                  .messages()
                  .component(
                      MessageKeys.GUI_HISTORY_ITEM_NAME,
                      Map.of("id", String.valueOf(report.id()), "target", report.targetName())),
              plugin
                  .messages()
                  .components(
                      MessageKeys.GUI_HISTORY_ITEM_LORE,
                      historyItemPlaceholders(report))));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(Material.PAPER, currentMessages().component(MessageKeys.REPORT_OWN_EMPTY), List.of()));
    }

    backButton(inventory);

    refreshButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  private Map<String, String> historyItemPlaceholders(Report report) {

    Messages messages = currentMessages();

    Map<String, String> placeholders = new LinkedHashMap<>();

    placeholders.put(
        "status", messages.plain(NotificationService.statusKey(report.status())));

    placeholders.put("category", plugin.categoryDisplay(report.category()));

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

  private void openHistoryFilter(Player player, int requestedPage) {
    setViewer(player);

    HistoryState state =
        historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    ReportFilter effective = state.filter == null ? ownBaseFilter(player) : state.filter;

    int pageSize = Math.min(plugin.config().reports().guiPageSize(), listCapacity());

    Page<Report> page = plugin.repository().page(effective, requestedPage, pageSize);

    state.page = page.page();

    ReportDeskHolder holder = ReportDeskHolder.historyFilter(effective, page.page());

    Inventory inventory =
        create(
            holder,
            MessageKeys.GUI_HISTORY_FILTER_TITLE,
            Map.of("page", String.valueOf(page.page()), "pages", String.valueOf(page.totalPages())));

    Map<String, String> filterPlaceholders =
        Map.of("status", plugin.view().filterLabel(effective, currentMessages()));

    inventory.setItem(
        TOP_LEFT_SLOT,
        item(
            Material.BOOK,
            currentMessages().component(MessageKeys.GUI_FILTER_NAME, filterPlaceholders),
            currentMessages().components(MessageKeys.GUI_FILTER_LORE, filterPlaceholders)));

    header(
        inventory,
        Material.HOPPER,
        MessageKeys.GUI_HISTORY_HEADER_NAME,
        currentMessages().components(MessageKeys.GUI_HISTORY_HEADER_LORE, historySummary(player)));

    for (int index = 0; index < FILTER_STATUSES.length; index++) {

      ReportStatus status = FILTER_STATUSES[index];

      int slot = FILTER_STATUS_START + index;

      boolean selected =
          status == null
              ? effective.statuses().isEmpty()
              : effective.statuses().contains(status);

      List<String> lore = new ArrayList<>(components(MessageKeys.GUI_FILTER_STATUS_LORE));

      if (selected) {

        lore.add(component(MessageKeys.GUI_FILTER_SELECTED));
      }

      inventory.setItem(
          slot,
          item(
              status == null ? Material.NETHER_STAR : statusMaterial(status),
              status == null
                  ? component(MessageKeys.STATUS_ALL)
                  : component(NotificationService.statusKey(status)),
              lore));
    }

    String category =
        effective.category().isBlank()
            ? currentMessages().plain(MessageKeys.GUI_FILTER_ALL_CATEGORIES)
            : plugin.categoryDisplay(effective.category());

    inventory.setItem(
        FILTER_CATEGORY_SLOT,
        item(
            Material.CHEST,
            plugin
                .messages()
                .component(MessageKeys.GUI_FILTER_CATEGORY_NAME, Map.of("category", category)),
            components(MessageKeys.GUI_FILTER_CATEGORY_LORE)));

    String sort =
        switch (effective.sort()) {
          case OLDEST -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_OLDEST);

          case PRIORITY -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_PRIORITY);

          case SMART -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_SMART);

          default -> currentMessages().plain(MessageKeys.GUI_FILTER_SORT_NEWEST);
        };

    inventory.setItem(
        FILTER_SORT_SLOT,
        item(
            Material.CLOCK,
            currentMessages().component(MessageKeys.GUI_FILTER_SORT_NAME, Map.of("sort", sort)),
            components(MessageKeys.GUI_FILTER_SORT_LORE)));

    inventory.setItem(
        FILTER_RESET_SLOT,
        item(
            Material.BARRIER,
            component(MessageKeys.GUI_FILTER_RESET_NAME),
            components(MessageKeys.GUI_FILTER_RESET_LORE)));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  private Map<String, String> historySummary(Player player) {
    setViewer(player);

    List<Report> own = plugin.repository().byReporter(player.getUniqueId());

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
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    plugin.reportService().markReporterRead(report);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.HISTORY_DETAIL, report.id());

    Map<String, String> placeholders = plugin.notification().placeholders(report);

    placeholders.put(
        "targetOpen", String.valueOf(plugin.repository().countOpenForTarget(report.targetName())));

    placeholders.put(
        "targetTotal", String.valueOf(plugin.repository().countForTarget(report.targetName())));

    Inventory inventory =
        create(
            holder,
            MessageKeys.GUI_HISTORY_DETAIL_TITLE,
            Map.of("id", String.valueOf(report.id()), "target", report.targetName()));

    inventory.setItem(
        4,
        item(
            Material.BOOK,
            currentMessages().component(MessageKeys.GUI_HISTORY_INFO_NAME, placeholders),
            currentMessages().components(MessageKeys.GUI_HISTORY_INFO_LORE, placeholders)));

    inventory.setItem(
        10,
        item(
            Material.WRITABLE_BOOK,
            currentMessages().component(MessageKeys.GUI_DETAIL_DETAIL_NAME),
            plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_DETAIL_LORE,
                    Map.of(
                        "detail",
                        report.detail().isBlank()
                            ? currentMessages().plain(MessageKeys.GENERAL_NONE)
                            : report.detail()))));

    List<String> resultLore = new ArrayList<>();

    Messages messages = currentMessages();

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
        item(
            Material.SPYGLASS,
            currentMessages().component(MessageKeys.GUI_HISTORY_RESULT_NAME, placeholders),
            resultLore));

    inventory.setItem(
        14,
        item(
            Material.CHEST,
            currentMessages().component(MessageKeys.GUI_HISTORY_EVIDENCE_NAME, placeholders),
            plugin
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
        item(
            Material.WRITABLE_BOOK,
            currentMessages().component(MessageKeys.GUI_HISTORY_REPLIES_NAME, repliesPlaceholders),
            currentMessages().components(
                MessageKeys.GUI_HISTORY_REPLIES_LORE, repliesPlaceholders)));

    if (playerRepliesAllowed()) {

      inventory.setItem(
          29,
          item(
              Material.LIME_DYE,
              component(MessageKeys.GUI_HISTORY_REPLY_NAME),
              components(MessageKeys.GUI_HISTORY_REPLY_LORE)));

    } else {

      inventory.setItem(
          29,
          item(
              Material.GRAY_DYE,
              component(MessageKeys.GUI_HISTORY_REPLY_DISABLED),
              List.of()));
    }

    backButton(inventory);

    refreshButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  private String slaValue(Report report) {

    return report.slaDueAt() <= 0L
        ? currentMessages().plain(MessageKeys.GENERAL_SLA_NONE)
        : TimeText.absolute(report.slaDueAt(), currentMessages());
  }

  private boolean playerRepliesAllowed() {

    PluginConfig.Replies settings = plugin.config().replies();

    return settings.enabled() && settings.allowPlayerReplies();
  }

  public void openHistoryReplies(Player player, long reportId, int requestedPage) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportReply> page = Page.of(report.replies(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.HISTORY_REPLIES, report.id(), page.page());

    Inventory inventory =
        create(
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
              "time", TimeText.absolute(reply.createdAt(), currentMessages()),
              "text", reply.text(),
              "role",
                  plugin
                      .messages()
                      .plain(
                          reply.staff()
                              ? MessageKeys.GENERAL_STAFF
                              : MessageKeys.GENERAL_REPORTER));

      inventory.setItem(
          slot,
          item(
              reply.staff() ? Material.WRITTEN_BOOK : Material.PAPER,
              currentMessages().component(MessageKeys.GUI_REPLIES_ITEM_NAME, placeholders),
              currentMessages().components(MessageKeys.GUI_REPLIES_ITEM_LORE, placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          item(
              Material.PAPER,
              currentMessages().component(MessageKeys.GUI_REPLIES_EMPTY),
              List.of()));
    }

    if (playerRepliesAllowed()) {

      inventory.setItem(
          ACTION_MIDDLE_SLOT,
          item(
              Material.EMERALD,
              component(MessageKeys.GUI_HISTORY_REPLY_NAME),
              components(MessageKeys.GUI_HISTORY_REPLY_LORE)));
    }

    backButton(inventory);

    pageNavigation(inventory, page);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  // ---------------------------------------------------------------------

  // Click handling

  // ---------------------------------------------------------------------

  public void handleClick(InventoryClickEvent event) {

    if (!(event.getInventory().getHolder() instanceof ReportDeskHolder holder)) {

      return;
    }

    event.setCancelled(true);

    if (!(event.getWhoClicked() instanceof Player player)) {

      return;
    }

    setViewer(player);

    if (event.getClickedInventory() == null
        || !event.getClickedInventory().equals(event.getInventory())) {

      return;
    }

    int slot = event.getRawSlot();

    if (slot < 0 || slot >= SIZE) {

      return;
    }

    if (isAdminType(holder.type()) && !player.hasPermission("reportdesk.admin")) {

      player.closeInventory();

      send(player, MessageKeys.GENERAL_NO_PERMISSION, Map.of());

      return;
    }

    switch (holder.type()) {
      case PLAYER_SELECT -> clickPlayerSelect(player, holder, slot);

      case CATEGORY_SELECT -> clickCategorySelect(player, holder, slot);

      case CHAT_SELECT -> clickChatSelect(player, holder, slot);

      case CONFIRM -> clickConfirm(player, slot);

      case ADMIN_LIST -> clickAdminList(player, holder, slot, event.isRightClick());

      case ADMIN_FILTER -> clickAdminFilter(player, holder, slot);

      case ADMIN_DETAIL -> clickAdminDetail(player, holder, slot);

      case VERDICT -> clickVerdict(player, holder, slot);

      case POST_PROCESS -> clickPostProcess(player, holder, slot);

      case DELETE -> clickDelete(player, holder, slot);

      case NOTES -> clickNotes(player, holder, slot);

      case EVIDENCE -> clickEvidence(player, holder, slot);

      case REPLIES -> clickReplies(player, holder, slot);

      case ADMIN_CHAT -> clickAdminChat(player, holder, slot);

      case HISTORY_LIST -> clickHistoryList(player, holder, slot);

      case HISTORY_FILTER -> clickHistoryFilter(player, holder, slot);

      case HISTORY_DETAIL -> clickHistoryDetail(player, holder, slot);

      case HISTORY_REPLIES -> clickHistoryReplies(player, holder, slot);

      case ADMIN_HUB,
              ADMIN_PLAYERS,
              ADMIN_PLAYER,
              ADMIN_PLAYER_REPORTS,
              ADMIN_STATS,
              ADMIN_WATCHLIST,
              ADMIN_CONFIG_SECTIONS,
              ADMIN_CONFIG_KEYS,
              ADMIN_CONFIG_KEY,
              ADMIN_MISC,
              ADMIN_AUDIT,
              ADMIN_CONFIRM ->
          adminGui.handleClick(player, holder, slot, event.isRightClick(), event.isShiftClick());
    }
  }

  private void clickPlayerSelect(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      player.closeInventory();

      send(player, MessageKeys.GENERAL_CANCELLED, Map.of());

      return;
    }

    FlowState flow = flow(player);

    if (slot == HUB_SLOT) {

      play(player, plugin.config().gui().soundClick());

      openHistory(player, null, 1);

      return;
    }

    if (slot == ACTION_RIGHT_SLOT) {

      player.closeInventory();

      plugin
          .chatInput()
          .request(
              player,
              MessageKeys.REPORT_SEARCH_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                if (!plugin.validator().validateQuery(text).valid()) {

                  send(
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

    play(player, plugin.config().gui().soundClick());

    flow.target = target;

    flow.category = plugin.config().defaultCategory();

    flow.detail = "";

    flow.resetChat();

    openCategorySelect(player);
  }

  private void clickCategorySelect(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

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

    play(player, plugin.config().gui().soundClick());

    FlowState flow = flow(player);

    flow.category = category;

    flow.resetChat();

    if (chatPickerEnabled(flow)) {

      beginChatSelect(player);

    } else {

      openConfirm(player);
    }
  }

  private void clickConfirm(Player player, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    FlowState flow = flow(player);

    switch (slot) {
      case 30 -> {
        if (flow.chatFlow) {

          play(player, plugin.config().gui().soundClick());

          renderChatSelect(player, 1);
        }
      }

      case 44 -> submitFlow(player, flow);

      case 46 -> {
        player.closeInventory();

        plugin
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
        play(player, plugin.config().gui().soundClick());

        openCategorySelect(player);
      }

      case 49 -> {
        play(player, plugin.config().gui().soundClick());

        openConfirm(player);
      }

      case 52 -> {
        flows.remove(player.getUniqueId());

        player.closeInventory();

        send(player, MessageKeys.GENERAL_CANCELLED, Map.of());
      }

      case 53 -> {
        play(player, plugin.config().gui().soundClick());

        openHistory(player, null, 1);
      }

      default -> {

        // Decorative slot.

      }
    }
  }

  private void submitFlow(Player player, FlowState flow) {
    setViewer(player);

    if (flow.target.isBlank()) {

      send(player, MessageKeys.REPORT_TARGET_REQUIRED, Map.of());

      return;
    }

    boolean bypass = player.hasPermission(plugin.config().limits().bypassPermission());

    List<ReportChatSelection> selections =
        flow.chatFlow ? flow.selectedChatSelections() : List.of();

    var result =
        plugin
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

    placeholders.put("category", plugin.categoryDisplay(flow.category));

    if (!result.success() && MessageKeys.GENERAL_INVALID_INPUT.equals(key)) {

      placeholders.putIfAbsent("reason", "illegal_characters");
    }

    if (result.success()) {

      flows.remove(player.getUniqueId());

      play(player, plugin.config().gui().soundSuccess());

      player.closeInventory();

    } else {

      play(player, plugin.config().gui().soundError());
    }

    send(player, key, placeholders);
  }

  private void clickAdminList(
      Player player, ReportDeskHolder holder, int slot, boolean rightClick) {
    setViewer(player);

    AdminState state =
        adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = holder.filter();

    state.page = holder.page();

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case TOOLBAR_FILTER_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openFilter(player, state.filter, state.page);
      }

      case TOOLBAR_OVERDUE_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        state.filter = state.filter.withOverdueOnly(!state.filter.overdueOnly());

        state.page = 1;

        renderAdminList(player, state);
      }

      case TOOLBAR_STATS_SLOT -> showStats(player);

      case TOOLBAR_SEARCH_SLOT -> {
        player.closeInventory();

        plugin
            .chatInput()
            .request(
                player,
                MessageKeys.GUI_SEARCH_PROMPT,
                Map.of(),
                text -> {
                  if (!player.isOnline()) {

                    return;
                  }

                  if (!plugin.validator().validateQuery(text).valid()) {

                    send(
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
        play(player, plugin.config().gui().soundClick());

        Report next =
            plugin
                .repository()
                .filter(
                    ReportFilter.ofStatus(ReportStatus.OPEN)
                        .withSort(ReportFilter.SortOrder.OLDEST))
                .stream()
                .findFirst()
                .orElseGet(
                    () ->
                        plugin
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
          play(player, plugin.config().gui().soundError());

        } else {

          openDetail(player, next.id());
        }
      }

      case BACK_SLOT, HUB_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        adminGui.openHub(player);
      }

      case REFRESH_SLOT -> {
        play(player, plugin.config().gui().soundClick());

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

        Report report = plugin.repository().get(reportId).orElse(null);

        if (report == null) {

          renderAdminList(player, state);

          return;
        }

        if (rightClick && report.status() == ReportStatus.OPEN) {

          // Quick claim: same permission, rate limit and audit path as the
          // detail page claim button; left click still opens the details.

          if (!adminActionAllowed(player)) {

            return;
          }

          ReportService.OpResult result = plugin.reportService().claim(report, player);

          notifyResult(player, result);

          renderAdminList(player, state);

          return;
        }

        play(player, plugin.config().gui().soundClick());

        openDetail(player, reportId);
      }
    }
  }

  private void clickAdminFilter(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    AdminState state =
        adminStates.computeIfAbsent(player.getUniqueId(), ignored -> new AdminState());

    state.filter = holder.filter();

    state.page = holder.page();

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      play(player, plugin.config().gui().soundClick());

      openAdminList(player, state.filter, state.page);

      return;
    }

    if (slot == FILTER_CATEGORY_SLOT) {

      List<String> ids = enabledCategories().stream().map(ReportCategory::id).toList();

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

      play(player, plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_MINE_SLOT) {

      state.filter =
          state.filter.claimedBy() == null
              ? state.filter.withClaimedBy(player.getUniqueId())
              : state.filter.withClaimedBy(null);

      state.page = 1;

      play(player, plugin.config().gui().soundClick());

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

      play(player, plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_PRIORITY_SLOT) {

      state.filter = state.filter.cyclePriority();

      state.page = 1;

      play(player, plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_OVERDUE_SLOT) {

      state.filter = state.filter.withOverdueOnly(!state.filter.overdueOnly());

      state.page = 1;

      play(player, plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    if (slot == FILTER_RESET_SLOT) {

      state.filter = ReportFilter.all();

      state.page = 1;

      play(player, plugin.config().gui().soundClick());

      renderFilter(player, state);

      return;
    }

    int index = slot - FILTER_STATUS_START;

    if (index < 0 || index >= FILTER_STATUSES.length) {

      return;
    }

    state.filter = state.filter.withStatus(FILTER_STATUSES[index]);

    state.page = 1;

    play(player, plugin.config().gui().soundClick());

    renderFilter(player, state);
  }

  private void clickAdminDetail(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    Report report = plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      send(
          player,
          MessageKeys.GENERAL_REPORT_NOT_FOUND,
          Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case BACK_SLOT -> openAdminList(player);

      case DETAIL_CLAIM_SLOT -> {
        if (!adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = plugin.reportService().claim(report, player);

        notifyResult(player, result);

        afterDetailAction(player, result);
      }

      case DETAIL_RELEASE_SLOT -> {
        if (!adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = plugin.reportService().release(report, player);

        notifyResult(player, result);

        afterDetailAction(player, result);
      }

      case DETAIL_TELEPORT_SLOT -> {
        if (!requirePermission(player, "reportdesk.admin")) {

          return;
        }

        if (!adminActionAllowed(player)) {

          return;
        }

        Player target = Bukkit.getPlayerExact(report.targetName());

        if (target == null) {

          play(player, plugin.config().gui().soundError());

          send(player, MessageKeys.ADMIN_TARGET_NOT_ONLINE, Map.of());

          return;
        }

        if (plugin.taskScheduler().isFolia()) {

          // Folia: reading the target's location and teleporting the admin are both
          // region-bound, so read the location on the target's region, then run the
          // teleport and the follow-up feedback on the admin's own region. Folia's
          // teleport machinery handles the cross-region placement.
          plugin
              .taskScheduler()
              .forEntity(
                  target,
                  () -> {
                    final org.bukkit.Location location = target.getLocation();
                    final String targetName = target.getName();

                    plugin
                        .taskScheduler()
                        .forEntity(
                            player,
                            () -> {
                              if (!player.isOnline()) {

                                return;
                              }

                              player.teleport(location);

                              play(player, plugin.config().gui().soundSuccess());

                              send(
                                  player,
                                  MessageKeys.ADMIN_TELEPORTED,
                                  Map.of("target", targetName));

                              plugin.audit("TELEPORT", player, report, targetName);
                            });
                  });

          return;
        }

        player.teleport(target.getLocation());

        play(player, plugin.config().gui().soundSuccess());

        send(player, MessageKeys.ADMIN_TELEPORTED, Map.of("target", target.getName()));

        plugin.audit("TELEPORT", player, report, target.getName());
      }

      case DETAIL_VERDICT_SLOT -> {
        if (!requirePermission(player, "reportdesk.admin.close")) {

          return;
        }

        play(player, plugin.config().gui().soundClick());

        openVerdict(player, report.id());
      }

      case DETAIL_REOPEN_SLOT -> {
        if (!requirePermission(player, "reportdesk.admin.close")) {

          return;
        }

        if (!adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = plugin.reportService().reopen(report, player);

        notifyResult(player, result);

        afterDetailAction(player, result);
      }

      case DETAIL_DELETE_SLOT -> {
        if (!requirePermission(player, "reportdesk.admin.delete")) {

          return;
        }

        play(player, plugin.config().gui().soundClick());

        openDelete(player, report.id());
      }

      case DETAIL_EVIDENCE_SLOT -> {
        if (!requirePermission(player, "reportdesk.evidence")) {

          return;
        }

        if (!adminActionAllowed(player)) {

          return;
        }

        plugin.audit("VIEW_EVIDENCE", player, report, "");

        loadEvidence(player, report);
      }

      case DETAIL_NOTES_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openNotes(player, report.id(), 1);
      }

      case DETAIL_CHAT_SLOT -> {
        if (!requirePermission(player, "reportdesk.evidence")) {

          return;
        }

        if (!adminActionAllowed(player)) {

          return;
        }

        plugin.audit("VIEW_CHAT", player, report, "");

        loadChatReview(player, report);
      }

      case DETAIL_NEXT_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openNextOpenReport(player, report.id());
      }

      case REPLIES_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openReplies(player, report.id(), 1);
      }

      case REFRESH_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openDetail(player, report.id());
      }

      case HUB_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        adminGui.openHub(player);
      }

      default -> {

        // Decorative slot.

      }
    }
  }

  private void openNextOpenReport(Player player, long currentId) {
    setViewer(player);

    Report next = firstOpenReport(ReportStatus.OPEN, currentId);

    if (next == null) {

      next = firstOpenReport(ReportStatus.CLAIMED, currentId);
    }

    if (next == null) {

      // No further open report: keep the current detail panel on screen and signal with the error
      // tone instead of a chat message that would dismiss the container on some clients.
      play(player, plugin.config().gui().soundError());

      return;
    }

    openDetail(player, next);
  }

  private Report firstOpenReport(ReportStatus status, long excludeId) {

    return plugin
        .repository()
        .filter(ReportFilter.ofStatus(status).withSort(ReportFilter.SortOrder.OLDEST))
        .stream()
        .filter(report -> report.id() != excludeId)
        .findFirst()
        .orElse(null);
  }

  private List<ReportCategory> enabledCategories() {

    return plugin.config().categories().stream()
        .filter(ReportCategory::enabled)
        .sorted(
            java.util.Comparator.comparingInt(ReportCategory::priority)
                .reversed()
                .thenComparing(ReportCategory::id))
        .toList();
  }

  private void clickVerdict(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot == 45) {

      play(player, plugin.config().gui().soundClick());

      openNextOpenReport(player, holder.reportId());

      return;
    }

    Verdict verdict =
        switch (slot) {
          case 11 -> Verdict.RESOLVED;

          case 13 -> Verdict.REJECTED;

          case 15 -> Verdict.DUPLICATE;

          case 17 -> Verdict.INSUFFICIENT;

          default -> null;
        };

    if (verdict == null) {

      return;
    }

    if (!requirePermission(player, "reportdesk.admin.close")) {

      return;
    }

    if (!adminActionAllowed(player)) {

      return;
    }

    Report report = plugin.repository().get(holder.reportId()).orElse(null);

    ReportService.OpResult result = plugin.reportService().close(report, verdict, player, "");

    notifyResult(player, result);

    if (result.success() && verdict == Verdict.RESOLVED && postProcessAvailable()) {

      openPostProcess(player, result.report(), verdict, player.getName(), false, false);

      return;
    }

    afterDetailAction(player, result);
  }

  /**
   * Gate for the post-processing action layer: a single boolean check (enhancement layer, off by
   *
   * <p>default; AGENTS rule 5). True only when the layer is enabled <em>and</em> at least one
   *
   * <p>punishment or reward template is configured, so an empty layer never opens an empty panel.
   */
  boolean postProcessAvailable() {

    return plugin.postProcess().enabled() && plugin.postProcess().hasAny();
  }

  // ---------------------------------------------------------------------

  // Post-processing action layer (P2#21): after a RESOLVED close, let staff one-click run the
  // configured punishment templates against the reported player and/or reward templates against
  // the reporter, or skip. Enhancement layer, off by default.

  // ---------------------------------------------------------------------

  /** Punishment template display slots, top-left row of the card (slots 11-15). */
  static final int POST_PROCESS_PUNISH_LABEL = 10;

  static final int[] POST_PROCESS_PUNISH_SLOTS = {11, 12, 13, 14, 15};

  /** Reward template display slots, middle row of the card (slots 20-24). */
  static final int POST_PROCESS_REWARD_LABEL = 19;

  static final int[] POST_PROCESS_REWARD_SLOTS = {20, 21, 22, 23, 24};

  /** "Execute all punishments" button, above the nav bar. */
  static final int POST_PROCESS_PUNISH_ALL = 38;

  /** "Execute all rewards" button, above the nav bar. */
  static final int POST_PROCESS_REWARD_ALL = 42;

  /** "Skip" button, above the nav bar. */
  static final int POST_PROCESS_SKIP = 40;

  /**
   * Opens the post-processing panel for a freshly RESOLVED report. Only called when
   * {@link #postProcessAvailable()} is true, so a missing/empty layer never shows an empty panel.
   */
  public void openPostProcess(
      Player player,
      Report report,
      Verdict verdict,
      String staffName,
      boolean punishDone,
      boolean rewardDone) {
    setViewer(player);

    if (report == null) {

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.POST_PROCESS, report.id());

    holder.putAttribute("verdict", verdict.name());

    // Execution state is carried on the holder so a re-open after a click keeps the "done"
    // flags; the layer itself is stateless, so this is the guard against re-running commands.
    holder.putAttribute("punish-done", String.valueOf(punishDone));

    holder.putAttribute("reward-done", String.valueOf(rewardDone));

    Inventory inventory =
        create(
            holder,
            MessageKeys.GUI_POST_PROCESS_TITLE,
            Map.of("id", String.valueOf(report.id())));

    Map<String, String> info =
        Map.of(
            "id", String.valueOf(report.id()),
            "target", report.targetName(),
            "reporter", report.reporterName());

    inventory.setItem(
        HEADER_SLOT,
        item(
            Material.BOOK,
            currentMessages().component(MessageKeys.GUI_POST_PROCESS_INFO_NAME, info),
            currentMessages().components(MessageKeys.GUI_POST_PROCESS_INFO_LORE, info)));

    PostProcessService pp = plugin.postProcess();

    List<String> punish = pp.commands(PostProcessService.Role.PUNISH);

    List<String> reward = pp.commands(PostProcessService.Role.REWARD);

    renderPostProcessRole(inventory, punish, POST_PROCESS_PUNISH_LABEL, POST_PROCESS_PUNISH_SLOTS,
        MessageKeys.GUI_POST_PROCESS_PUNISH_LABEL,
        MessageKeys.GUI_POST_PROCESS_PUNISH_NAME,
        MessageKeys.GUI_POST_PROCESS_PUNISH_LORE,
        POST_PROCESS_PUNISH_ALL,
        MessageKeys.GUI_POST_PROCESS_PUNISH_ALL_NAME,
        MessageKeys.GUI_POST_PROCESS_PUNISH_ALL_LORE,
        punishDone,
        info);

    renderPostProcessRole(inventory, reward, POST_PROCESS_REWARD_LABEL, POST_PROCESS_REWARD_SLOTS,
        MessageKeys.GUI_POST_PROCESS_REWARD_LABEL,
        MessageKeys.GUI_POST_PROCESS_REWARD_NAME,
        MessageKeys.GUI_POST_PROCESS_REWARD_LORE,
        POST_PROCESS_REWARD_ALL,
        MessageKeys.GUI_POST_PROCESS_REWARD_ALL_NAME,
        MessageKeys.GUI_POST_PROCESS_REWARD_ALL_LORE,
        rewardDone,
        info);

    inventory.setItem(
        POST_PROCESS_SKIP,
        item(
            Material.ENDER_EYE,
            component(MessageKeys.GUI_POST_PROCESS_SKIP_NAME),
            components(MessageKeys.GUI_POST_PROCESS_SKIP_LORE)));

    backButton(inventory);

    closeButton(inventory);

    fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Renders one role block (label + up to five visible templates + an "execute all" button). The
   * whole block is omitted when the role has no configured commands.
   */
  private void renderPostProcessRole(
      Inventory inventory,
      List<String> commands,
      int labelSlot,
      int[] slots,
      String labelNameKey,
      String nameKey,
      String loreKey,
      int allSlot,
      String allNameKey,
      String allLoreKey,
      boolean done,
      Map<String, String> info) {

    if (commands.isEmpty()) {

      return;
    }

    inventory.setItem(
        labelSlot,
        item(Material.COMPARATOR, component(labelNameKey), List.of()));

    int count = Math.min(commands.size(), slots.length);

    for (int i = 0; i < count; i++) {

      String command = commands.get(i);

      List<String> lore =
          new ArrayList<>(components(loreKey, info));

      lore.add(currentMessages().component(MessageKeys.GUI_POST_PROCESS_COMMAND_LINE, Map.of("text", command)));

      inventory.setItem(slots[i], item(Material.PAPER, component(nameKey), lore));
    }

    int remaining = commands.size() - count;

    List<String> allLoreList = components(allLoreKey);

    if (remaining > 0) {

      allLoreList.add(
          currentMessages()
              .component(
                  MessageKeys.GUI_POST_PROCESS_COMMAND_MORE, Map.of("count", String.valueOf(remaining))));
    }

    // A finished role shows a dimmed, non-actionable marker instead of the live "run all" button,
    // so the panel re-open after a click cannot be clicked into a second execution.
    if (done) {

      allLoreList.add(currentMessages().component(MessageKeys.GUI_POST_PROCESS_ALREADY_EXECUTED));

      inventory.setItem(
          allSlot,
          item(Material.GRAY_DYE, component(allNameKey), allLoreList));

      return;
    }

    inventory.setItem(
        allSlot,
        item(Material.GLOWSTONE_DUST, component(allNameKey), allLoreList));
  }

  private void clickPostProcess(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT || slot == POST_PROCESS_SKIP) {

      player.closeInventory();

      if (slot == POST_PROCESS_SKIP) {

        send(player, MessageKeys.GUI_POST_PROCESS_SKIPPED, Map.of("id", String.valueOf(holder.reportId())));
      }

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot != POST_PROCESS_PUNISH_ALL && slot != POST_PROCESS_REWARD_ALL) {

      return;
    }

    if (!requirePermission(player, "reportdesk.admin.close")) {

      return;
    }

    if (!adminActionAllowed(player)) {

      return;
    }

    PostProcessService.Role role =
        slot == POST_PROCESS_PUNISH_ALL
            ? PostProcessService.Role.PUNISH
            : PostProcessService.Role.REWARD;

    boolean punishDone = "true".equals(holder.attribute("punish-done"));

    boolean rewardDone = "true".equals(holder.attribute("reward-done"));

    // Guard against re-running: once a role has been executed in this panel session its button is
    // dimmed (see renderPostProcessRole) and clicking it again must not dispatch commands a second
    // time. The layer itself is stateless, so this flag on the holder is the only memory.
    boolean alreadyDone = role == PostProcessService.Role.PUNISH ? punishDone : rewardDone;

    Report report = plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    if (alreadyDone) {

      play(player, plugin.config().gui().soundClick());

      send(player, MessageKeys.GUI_POST_PROCESS_ALREADY_EXECUTED, Map.of("id", String.valueOf(report.id())));

      openPostProcess(player, report, verdictOf(holder), player.getName(), punishDone, rewardDone);

      return;
    }

    Verdict verdict = verdictOf(holder);

    int executed = plugin.postProcess().execute(role, report, verdict, player);

    play(player, executed > 0 ? plugin.config().gui().soundSuccess() : plugin.config().gui().soundError());

    send(
        player,
        role == PostProcessService.Role.PUNISH
            ? MessageKeys.GUI_POST_PROCESS_PUNISH_DONE
            : MessageKeys.GUI_POST_PROCESS_REWARD_DONE,
        Map.of(
            "id", String.valueOf(report.id()),
            "count", String.valueOf(executed)));

    // Mark the executed role as done so the re-opened panel dims its button and a second click
    // cannot re-run the commands.
    if (role == PostProcessService.Role.PUNISH) {

      punishDone = true;

    } else {

      rewardDone = true;
    }

    openPostProcess(player, report, verdict, player.getName(), punishDone, rewardDone);
  }

  private static Verdict verdictOf(ReportDeskHolder holder) {

    return Verdict.parse(holder.attribute("verdict", Verdict.RESOLVED.name()));
  }

  private void clickDelete(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT || slot == 15) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot != 11) {

      return;
    }

    if (!requirePermission(player, "reportdesk.admin.delete")) {

      return;
    }

    if (!adminActionAllowed(player)) {

      return;
    }

    Report report = plugin.repository().get(holder.reportId()).orElse(null);

    ReportService.OpResult result = plugin.reportService().delete(report, player);

    notifyResult(player, result);

    if (result.success()) {

      player.closeInventory();
    }
  }

  private void clickNotes(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot == ACTION_MIDDLE_SLOT) {

      player.closeInventory();

      plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_NOTES_ADD_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                if (!adminActionAllowed(player)) {

                  return;
                }

                Report report = plugin.repository().get(holder.reportId()).orElse(null);

                ReportService.OpResult result =
                    plugin.reportService().addNote(report, player, text);

                notifyResult(player, result);

                if (result.success()) {

                  openNotes(player, holder.reportId(), holder.page());
                }
              });

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      openNotes(player, holder.reportId(), holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      openNotes(player, holder.reportId(), holder.page() + 1);
    }
  }

  private void clickReplies(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot == ACTION_MIDDLE_SLOT) {

      player.closeInventory();

      plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_REPLIES_ADD_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline() || !adminActionAllowed(player)) {

                  return;
                }

                Report report = plugin.repository().get(holder.reportId()).orElse(null);

                ReportService.OpResult result =
                    plugin.reportService().addReply(report, player, text, true);

                notifyResult(player, result);

                if (result.success()) {

                  openReplies(player, holder.reportId(), holder.page());
                }
              });

      return;
    }

    if (slot == PREVIOUS_SLOT) {

      openReplies(player, holder.reportId(), holder.page() - 1);

      return;
    }

    if (slot == NEXT_SLOT) {

      openReplies(player, holder.reportId(), holder.page() + 1);
    }
  }

  private void clickEvidence(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());
    }
  }

  // ---------------------------------------------------------------------

  // Player history click handling

  // ---------------------------------------------------------------------

  private void clickHistoryList(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT || slot == BACK_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == REFRESH_SLOT) {

      play(player, plugin.config().gui().soundClick());

      renderHistoryList(player, holder.filter(), holder.page());

      return;
    }

    if (slot == TOP_LEFT_SLOT) {

      play(player, plugin.config().gui().soundClick());

      openHistoryFilter(player, holder.page());

      return;
    }

    if (slot == TOP_RIGHT_SLOT) {

      player.closeInventory();

      plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_SEARCH_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                if (!plugin.validator().validateQuery(text).valid()) {

                  send(
                      player,
                      MessageKeys.GENERAL_INVALID_INPUT,
                      Map.of("reason", "illegal_characters"));

                  return;
                }

                HistoryState state =
                    historyStates.computeIfAbsent(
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

      play(player, plugin.config().gui().soundClick());

      openHistoryDetail(player, reportId);
    }
  }

  private void clickHistoryFilter(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    HistoryState state =
        historyStates.computeIfAbsent(player.getUniqueId(), ignored -> new HistoryState());

    ReportFilter current = holder.filter();

    if (slot == BACK_SLOT) {

      play(player, plugin.config().gui().soundClick());

      renderHistoryList(player, current, state.page);

      return;
    }

    if (slot == FILTER_CATEGORY_SLOT) {

      List<String> ids = enabledCategories().stream().map(ReportCategory::id).toList();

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

      play(player, plugin.config().gui().soundClick());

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

      play(player, plugin.config().gui().soundClick());

      openHistoryFilter(player, 1);

      return;
    }

    if (slot == FILTER_RESET_SLOT) {

      state.filter = ownBaseFilter(player);

      state.page = 1;

      play(player, plugin.config().gui().soundClick());

      openHistoryFilter(player, 1);

      return;
    }

    int index = slot - FILTER_STATUS_START;

    if (index < 0 || index >= FILTER_STATUSES.length) {

      return;
    }

    state.filter = current.withStatus(FILTER_STATUSES[index]);

    state.page = 1;

    play(player, plugin.config().gui().soundClick());

    openHistoryFilter(player, 1);
  }

  private void clickHistoryDetail(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

    Report report = ownHistoryReport(player, holder.reportId());

    if (report == null) {

      player.closeInventory();

      return;
    }

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case BACK_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        renderHistoryList(player, ownBaseFilter(player), 1);
      }

      case REFRESH_SLOT -> {
        play(player, plugin.config().gui().soundClick());

        openHistoryDetail(player, holder.reportId());
      }

      case 28 -> {
        play(player, plugin.config().gui().soundClick());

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

        plugin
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
                      plugin.repository().get(holder.reportId()).orElse(null);

                  if (current == null
                      || !player.getUniqueId().equals(current.reporterId())) {

                    return;
                  }

                  ReportService.OpResult result =
                      plugin.reportService().addReply(current, player, text, false);

                  notifyResult(player, result);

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
  private Report ownHistoryReport(Player player, long reportId) {
    setViewer(player);

    Report report = plugin.repository().get(reportId).orElse(null);

    if (report == null || !player.getUniqueId().equals(report.reporterId())) {

      send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return null;
    }

    return report;
  }

  /** Reuses the command-level cooldown so history replies cannot be flooded either. */
  private boolean allowPlayerReply(Player player) {
    setViewer(player);

    long cooldown = plugin.config().limits().commandCooldownMillis();

    if (cooldown <= 0 || player.hasPermission(plugin.config().limits().bypassPermission())) {

      return true;
    }

    long now = System.currentTimeMillis();

    Map<UUID, Long> lastUse = lastPlayerReply;

    Long last = lastUse.get(player.getUniqueId());

    if (last != null && now - last < cooldown) {

      send(player, MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of());

      return false;
    }

    lastUse.put(player.getUniqueId(), now);

    return true;
  }

  private void clickHistoryReplies(Player player, ReportDeskHolder holder, int slot) {
    setViewer(player);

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

      play(player, plugin.config().gui().soundClick());

      openHistoryDetail(player, holder.reportId());

      return;
    }

    if (slot == ACTION_MIDDLE_SLOT) {

      if (!playerRepliesAllowed() || !allowPlayerReply(player)) {

        return;
      }

      player.closeInventory();

      plugin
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
                    plugin.repository().get(holder.reportId()).orElse(null);

                if (current == null || !player.getUniqueId().equals(current.reporterId())) {

                  return;
                }

                ReportService.OpResult result =
                    plugin.reportService().addReply(current, player, text, false);

                notifyResult(player, result);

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

  private void afterDetailAction(Player player, ReportService.OpResult result) {
    setViewer(player);

    if (!result.success() || result.report() == null) {

      return;
    }

    if (plugin.config().gui().closeOnAction()) {

      player.closeInventory();

    } else {

      openDetail(player, result.report());
    }
  }

  private void notifyResult(Player player, ReportService.OpResult result) {
    setViewer(player);

    play(
        player,
        result.success()
            ? plugin.config().gui().soundSuccess()
            : plugin.config().gui().soundError());

    send(player, result.messageKey(), result.placeholders());
  }

  boolean adminActionAllowed(Player player) {
    setViewer(player);

    if (!player.hasPermission("reportdesk.admin")) {

      send(player, MessageKeys.GENERAL_NO_PERMISSION, Map.of());

      return false;
    }

    long cooldown = plugin.config().security().adminCooldownMillis();

    long now = System.currentTimeMillis();

    Long last = lastAdminAction.get(player.getUniqueId());

    if (cooldown > 0 && last != null && now - last < cooldown) {

      send(player, MessageKeys.GENERAL_ACTION_COOLDOWN, Map.of());

      return false;
    }

    lastAdminAction.put(player.getUniqueId(), now);

    return true;
  }

  private boolean requirePermission(Player player, String permission) {
    setViewer(player);

    if (player.hasPermission(permission)) {

      return true;
    }

    send(player, MessageKeys.GENERAL_NO_PERMISSION, Map.of());

    return false;
  }

  private boolean isAdminType(ReportDeskHolder.Type type) {

    return switch (type) {
      case ADMIN_LIST,
              ADMIN_FILTER,
              ADMIN_DETAIL,
              VERDICT,
              DELETE,
              NOTES,
              EVIDENCE,
              REPLIES,
              ADMIN_HUB,
              ADMIN_PLAYERS,
              ADMIN_PLAYER,
              ADMIN_PLAYER_REPORTS,
              ADMIN_STATS,
              ADMIN_WATCHLIST,
              ADMIN_CONFIG_SECTIONS,
              ADMIN_CONFIG_KEYS,
              ADMIN_CONFIG_KEY,
              ADMIN_MISC,
              ADMIN_AUDIT,
              ADMIN_CONFIRM,
              ADMIN_CHAT,
              POST_PROCESS ->
          true;

      default -> false;
    };
  }

  // ---------------------------------------------------------------------

  // Inventory building helpers

  // ---------------------------------------------------------------------

  Inventory create(ReportDeskHolder holder, String titleKey, Map<String, String> placeholders) {

    Inventory inventory =
        Bukkit.createInventory(holder, SIZE, currentMessages().component(titleKey, placeholders));

    holder.setInventory(inventory);

    return inventory;
  }

  void pageNavigation(Inventory inventory, Page<?> page) {

    pageNavigation(inventory, page.page(), page.totalPages());
  }

  /**
   * Bottom-row page arrows: previous on slot 45, next on slot 53. The current position is also
   * shown as a dedicated paper counter on slot 46, so the player never has to hover an arrow to
   * know where they are. The remaining slots stay free for back/refresh/close/hub.
   */
  void pageNavigation(Inventory inventory, int page, int totalPages) {

    Map<String, String> placeholders =
        Map.of(
            "page", String.valueOf(page),
            "pages", String.valueOf(totalPages));

    if (page > 1) {

      List<String> lore =
          new ArrayList<>(currentMessages().components(MessageKeys.GENERAL_PREVIOUS_LORE));

      lore.add(currentMessages().component(MessageKeys.GUI_PAGE_NAME, placeholders));

      inventory.setItem(
          PREVIOUS_SLOT, item(Material.ARROW, component(MessageKeys.GENERAL_PREVIOUS), lore));
    }

    if (page < totalPages) {

      List<String> lore =
          new ArrayList<>(currentMessages().components(MessageKeys.GENERAL_NEXT_LORE));

      lore.add(currentMessages().component(MessageKeys.GUI_PAGE_NAME, placeholders));

      inventory.setItem(NEXT_SLOT, item(Material.ARROW, component(MessageKeys.GENERAL_NEXT), lore));
    }

    // A dedicated page counter keeps the current position visible without forcing the player to
    // hover an arrow, while the arrows themselves keep their original lore and behaviour.
    inventory.setItem(
        PAGE_SLOT,
        item(
            Material.PAPER,
            currentMessages().component(MessageKeys.GUI_PAGE_NAME, placeholders),
            List.of()));
  }

  void closeButton(Inventory inventory) {

    inventory.setItem(
        CLOSE_SLOT, item(Material.BARRIER, component(MessageKeys.GENERAL_CLOSE), List.of()));
  }

  /** Capacity of {@link #LIST_GRID}; all paged lists share the same page size. */
  static int listCapacity() {

    return LIST_GRID.length;
  }

  static int listSlot(int index) {

    return LIST_GRID[Math.max(0, Math.min(index, LIST_GRID.length - 1))];
  }

  /**
   * Page size for paged lists that keep the card's bottom row free. {@link #LIST_GRID} is a 7x4
   * grid (28 slots); its last row (slots 37-43) is where the per-screen action buttons and the
   * shared navigation bar live, so paged content lists reserve those slots and cap at the first
   * three rows (21 slots). This keeps the framed card layout identical on every paged screen
   * instead of content spilling onto the action row.
   */
  private static final int ACTION_RESERVED_LIST_CAPACITY = 21;

  /** Paged-list page size when the bottom row is reserved for action buttons. */
  static int actionReservedListCapacity() {

    return ACTION_RESERVED_LIST_CAPACITY;
  }

  void backButton(Inventory inventory) {

    backButton(inventory, MessageKeys.GENERAL_BACK);
  }

  void backButton(Inventory inventory, String messageKey) {

    inventory.setItem(BACK_SLOT, item(Material.OAK_DOOR, component(messageKey), List.of()));
  }

  void refreshButton(Inventory inventory) {

    inventory.setItem(
        REFRESH_SLOT,
        item(
            Material.SUNFLOWER,
            component(MessageKeys.ADMIN_GUI_REFRESH_NAME),
            components(MessageKeys.ADMIN_GUI_REFRESH_LORE)));
  }

  void hubButton(Inventory inventory) {

    inventory.setItem(
        HUB_SLOT, item(Material.COMPASS, component(MessageKeys.ADMIN_GUI_HUB_BACK), List.of()));
  }

  void header(Inventory inventory, Material material, String nameKey, List<String> lore) {

    inventory.setItem(HEADER_SLOT, item(material, component(nameKey), lore));
  }

  void header(
      Inventory inventory,
      Material material,
      String nameKey,
      List<String> lore,
      Map<String, String> placeholders) {

    inventory.setItem(
        HEADER_SLOT, item(material, currentMessages().component(nameKey, placeholders), lore));
  }

  void fill(Inventory inventory, ReportDeskHolder holder) {

    if (!plugin.config().gui().fillEmptySlots()) {

      return;
    }

    refreshFrameMaterials();

    for (int slot = 0; slot < inventory.getSize(); slot++) {

      if (slot == CLOSE_SLOT || inventory.getItem(slot) != null) {

        continue;
      }

      // Three tiers, most-specific first: the four outer corners take the crisp bevel accent,
      // the rest of the perimeter takes the brand light-blue border so the whole panel reads
      // as one bordered card, and the interior background stays a soft neutral so the content
      // items stand out instead of sinking into a sea of one colour.
      //
      // Each tier's base stack is pre-built (refreshFrameMaterials) and cloned here, so a panel
      // open allocates only the per-slot clones and not a fresh ItemStack + ItemMeta each.

      ItemStack base =
          isFrameCorner(slot)
              ? frameCornerStack
              : (isFrameBorder(slot) ? frameBorderStack : framePanelStack);

      inventory.setItem(slot, base.clone());
    }
  }

  /**
   * The four outer corners of the 54-slot chest (slots 0, 8, 45 and 53) form the crisp bevel
   * accent. Checked before {@link #isFrameBorder} so a corner never falls through to the border.
   */
  static boolean isFrameCorner(int slot) {

    return slot == 0 || slot == 8 || slot == SIZE - 9 || slot == SIZE - 1;
  }

  /**
   * Perimeter slots of the 54-slot chest (9 columns, 6 rows) form the outer card frame: the first
   * row, the last row, and the first/last column of every row. Every ReportDesk menu uses the fixed
   * {@link #SIZE} chest, so the last row is derived from it rather than hard-coded.
   */
  static boolean isFrameBorder(int slot) {

    int row = slot / 9;

    int column = slot % 9;

    int lastRow = SIZE / 9 - 1;

    return row == 0 || row == lastRow || column == 0 || column == 8;
  }

  /**
   * Parses a configured {@code Material} name for the frame, returning the fallback when the name
   * is blank or not a valid material. Pure and safe to call on every render; the caller may cache
   * the result if it wants to avoid repeated work.
   */
  static Material safeMaterial(String name, Material fallback) {

    if (name == null || name.isBlank()) {

      return fallback;
    }

    try {

      return Material.valueOf(name.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {

      return fallback;
    }
  }

  /**
   * Re-resolves the two frame materials when the live config instance changes (e.g. after
   * {@code /reports config reload} or an in-game edit), so a misconfigured material name is
   * warned about once per reload rather than spammed on every render, and a reloaded value
   * takes effect without a restart. Called from {@link #fill} before the first render of a menu.
   */
  private void refreshFrameMaterials() {

    PluginConfig config = plugin.config();

    if (config == frameConfig) {

      return;
    }

    frameConfig = config;

    Material border = safeMaterial(config.gui().frameBorderMaterial(), FRAME_BORDER_GLASS);

    Material panel = safeMaterial(config.gui().framePanelMaterial(), FRAME_PANEL_GLASS);

    Material corner = safeMaterial(config.gui().frameCornerMaterial(), FRAME_CORNER_GLASS);

    warnOnInvalidFrameMaterial("border", config.gui().frameBorderMaterial(), border);

    warnOnInvalidFrameMaterial("panel", config.gui().framePanelMaterial(), panel);

    warnOnInvalidFrameMaterial("corner", config.gui().frameCornerMaterial(), corner);

    this.frameBorderMaterial = border;

    this.framePanelMaterial = panel;

    this.frameCornerMaterial = corner;

    // Rebuild the per-tier base stacks so the frame fill can clone them instead of
    // re-constructing an ItemStack + ItemMeta for every empty slot on each render.
    this.frameBorderStack = item(border, " ", List.of());

    this.framePanelStack = item(panel, " ", List.of());

    this.frameCornerStack = item(corner, " ", List.of());
  }

  /**
   * Logs a single warning when a configured frame material is not a valid {@link Material} name
   * (or not blank), so an operator can fix the config without the plugin silently looking wrong.
   */
  private void warnOnInvalidFrameMaterial(String part, String configured, Material resolved) {

    if (configured == null || configured.isBlank()) {

      return;
    }

    if (safeMaterial(configured, null) == null) {

      Material fallback =
          switch (part) {
            case "border" -> FRAME_BORDER_GLASS;

            case "corner" -> FRAME_CORNER_GLASS;

            default -> FRAME_PANEL_GLASS;
          };

      plugin
          .getLogger()
          .warning(
              "gui.frame-"
                  + part
                  + "-material '"
                  + configured
                  + "' is not a valid material; falling back to the built-in "
                  + fallback);
    }
  }

  ItemStack item(Material material, String name, List<String> lore) {

    ItemStack stack = new ItemStack(material == null ? Material.PAPER : material);

    ItemMeta meta = stack.getItemMeta();

    if (meta != null) {

      meta.setDisplayName(name == null || name.isEmpty() ? null : name);

      if (lore != null && !lore.isEmpty()) {

        meta.setLore(lore);
      }

      stack.setItemMeta(meta);
    }

    return stack;
  }

  /** Visual treatment of a button. Primary/danger buttons glow, muted buttons are greyed out. */
  enum Accent {
    NONE,
    PRIMARY,
    DANGER,
    MUTED
  }

  /** Why a context-sensitive detail action cannot be used right now. */
  enum ActionState {
    AVAILABLE,
    WRONG_STATE,
    NO_PERMISSION,
    TARGET_OFFLINE,
    NO_NEXT
  }

  /**
   * Whether the "next pending" shortcut has anything to open. A report is actionable by that
   * shortcut while it is {@link ReportStatus#OPEN} or {@link ReportStatus#CLAIMED}, which is
   * exactly what {@code ReportRepository#openCount()} counts, so the queue renderers and the click
   * handlers share this one rule instead of each re-deriving it.
   *
   * <p>Pure and Bukkit-free so the rule is unit-testable: with an empty queue the shortcut must be
   * rendered as a greyed card, and clicking it must keep the GUI open (an error tone) rather than
   * send a chat message — which on Bedrock/Geyser clients dismisses the open container and looks
   * like the panel "closing itself".
   */
  static boolean hasNextPending(int openCount) {

    return openCount > 0;
  }

  /**
   * Pure availability rule shared by the detail renderer and its unit tests. It never touches
   * Bukkit state, so a panel can be laid out without side effects and the rules stay testable.
   */
  static ActionState detailActionState(
      String action,
      ReportStatus status,
      boolean targetOnline,
      boolean canAdmin,
      boolean canClose,
      boolean canDelete,
      boolean hasNext) {

    return switch (action) {
      case "claim" -> !canAdmin
          ? ActionState.NO_PERMISSION
          : (status == ReportStatus.OPEN ? ActionState.AVAILABLE : ActionState.WRONG_STATE);
      case "release" -> !canAdmin
          ? ActionState.NO_PERMISSION
          : (status == ReportStatus.CLAIMED ? ActionState.AVAILABLE : ActionState.WRONG_STATE);
      case "teleport" -> !canAdmin
          ? ActionState.NO_PERMISSION
          : (targetOnline ? ActionState.AVAILABLE : ActionState.TARGET_OFFLINE);
      case "close" -> !canClose
          ? ActionState.NO_PERMISSION
          : (status.isOpen() ? ActionState.AVAILABLE : ActionState.WRONG_STATE);
      case "reopen" -> !canClose
          ? ActionState.NO_PERMISSION
          : (status.isTerminal() ? ActionState.AVAILABLE : ActionState.WRONG_STATE);
      case "delete" -> canDelete ? ActionState.AVAILABLE : ActionState.NO_PERMISSION;
      case "next" -> hasNext ? ActionState.AVAILABLE : ActionState.NO_NEXT;
      default -> ActionState.AVAILABLE;
    };
  }

  /**
   * Applies a consistent visual treatment without changing the button's text or lore.
   *
   * <p>The glow is purely decorative, so it must never be able to break a menu. Older code added a
   * fake {@code Enchantment.DURABILITY} enchantment, but that static field was removed in Bukkit
   * 1.20.5 when enchantments became data-driven; on Paper/Folia 1.21 reading it throws {@link
   * NoSuchFieldError} (<em>not</em> an {@link Exception}), which aborted rendering before the
   * inventory was opened and made every accented button - including the report confirm screen -
   * silently do nothing. Resolve the "unbreaking" enchantment by its namespaced key instead and
   * guard the whole block, so a stale or renamed API can at worst cost the glow, never the GUI.
   */
  ItemStack accentItem(Material material, String name, List<String> lore, Accent accent) {

    ItemStack stack = item(material, name, lore);

    if (accent == Accent.PRIMARY || accent == Accent.DANGER) {

      try {

        ItemMeta meta = stack.getItemMeta();

        if (meta != null) {

          Enchantment glow = Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));

          if (glow != null) {

            meta.addEnchant(glow, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

            stack.setItemMeta(meta);
          }
        }
      } catch (Throwable ignored) {

        // The glow is cosmetic. Never let a runtime/API difference abort the whole panel.
      }
    }

    return stack;
  }

  /** Renders an unavailable action as a neutral grey item with a localized reason. */
  ItemStack mutedItem(String nameKey, String reasonKey) {

    String name = ChatColor.GRAY + currentMessages().plain(nameKey);

    String reason = ChatColor.DARK_GRAY + currentMessages().plain(reasonKey);

    return item(Material.GRAY_DYE, name, List.of(reason));
  }

  /** Builds a detail action button, muting it when the current state forbids the action. */
  ItemStack actionItem(
      String action,
      Material material,
      String nameKey,
      String loreKey,
      ActionState state,
      Accent accent) {

    return actionItem(action, material, nameKey, loreKey, state, accent, Map.of());
  }

  /** Same as {@link #actionItem(String, Material, String, String, ActionState, Accent)} with lore placeholders. */
  ItemStack actionItem(
      String action,
      Material material,
      String nameKey,
      String loreKey,
      ActionState state,
      Accent accent,
      Map<String, String> placeholders) {

    if (state != ActionState.AVAILABLE) {

      String reason =
          switch (state) {
            case NO_PERMISSION -> MessageKeys.GENERAL_NO_PERMISSION;
            case WRONG_STATE -> MessageKeys.GUI_ACTION_WRONG_STATE;
            case TARGET_OFFLINE -> MessageKeys.GENERAL_TARGET_OFFLINE;
            case NO_NEXT -> MessageKeys.GENERAL_NO_OPEN_REPORTS;
            default -> MessageKeys.GUI_ACTION_WRONG_STATE;
          };

      return mutedItem(nameKey, reason);
    }

    return accentItem(
        material, currentMessages().component(nameKey, placeholders), components(loreKey, placeholders), accent);
  }

  private String component(String key) {

    return currentMessages().component(key);
  }

  private List<String> components(String key) {

    return currentMessages().components(key, Map.of());
  }

  private List<String> components(String key, Map<String, String> placeholders) {

    return currentMessages().components(key, placeholders);
  }

  Material statusMaterial(ReportStatus status) {

    return switch (status) {
      case OPEN -> Material.LIME_DYE;

      case CLAIMED -> Material.CYAN_DYE;

      case RESOLVED -> Material.GREEN_DYE;

      case REJECTED -> Material.RED_DYE;

      case DUPLICATE -> Material.GRAY_DYE;

      case AUTO_CLOSED -> Material.BLACK_DYE;
    };
  }

  private Material material(String name, Material fallback) {

    if (name == null || name.isBlank()) {

      return fallback;
    }

    try {

      return Material.valueOf(name.trim().toUpperCase(Locale.ROOT));

    } catch (IllegalArgumentException exception) {

      return fallback;
    }
  }

  private void send(Player player, String key, Map<String, String> placeholders) {
    setViewer(player);

    if (player != null && player.isOnline()) {

      player.sendMessage(currentMessages().prefixed(key, placeholders));
    }
  }

  void play(Player player, String sound) {
    setViewer(player);

    if (player == null
        || sound == null
        || sound.isBlank()
        || !plugin.config().gui().soundsEnabled()) {

      return;
    }

    try {

      player.playSound(player.getLocation(), sound, 0.7f, 1.0f);

    } catch (RuntimeException ignored) {

      // Invalid configured sound should never break the GUI.

    }
  }

  void runSync(Runnable task) {

    runSync(null, task);
  }

  /**
   * Region-aware variant for tasks that act on a specific player (e.g. re-opening a GUI after an
   * async evidence or config load). On Folia the task is routed to the player's owning region,
   * because opening inventories off that region is a thread violation; on Spigot/Paper/Purpur
   * (or when the player is null/offline) it degrades to the legacy main-thread scheduler.
   */
  void runSync(Player player, Runnable task) {
    setViewer(player);

    if (!plugin.isEnabled()) {

      return;
    }

    try {

      if (player != null) {

        plugin.taskScheduler().forEntity(player, task);

      } else {

        Bukkit.getScheduler().runTask(plugin, task);
      }

    } catch (RuntimeException exception) {

      plugin.getLogger().warning("Could not run GUI task: " + exception.getMessage());
    }
  }

  private static String format(double value) {

    return String.format(Locale.ROOT, "%.1f", value);
  }
}
