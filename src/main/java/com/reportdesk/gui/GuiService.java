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

  static final int SIZE = 54;

  /**
   * Bottom navigation bar, mirroring the layout used by similar admin menus:
   *
   * <p>slot 45 previous page, 48 back, 49 refresh, 50 close, 52 hub, 53 next page.
   */
  static final int PREVIOUS_SLOT = 45;

  static final int BACK_SLOT = 48;

  static final int REFRESH_SLOT = 49;

  static final int CLOSE_SLOT = 50;

  static final int HUB_SLOT = 52;

  static final int NEXT_SLOT = 53;

  /** Page counter in the bottom bar, between the arrows and the back button. */
  static final int PAGE_SLOT = 46;

  /** Row above the navigation bar, used for menu-specific action buttons. */
  static final int ACTION_LEFT_SLOT = 38;

  static final int ACTION_MIDDLE_SLOT = 40;

  static final int ACTION_RIGHT_SLOT = 42;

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

  static final int EMPTY_SLOT = 22;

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
  static final int[] CONTENT_GRID = {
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
  static final Material FRAME_BORDER_GLASS = Material.LIGHT_BLUE_STAINED_GLASS_PANE;

  static final Material FRAME_PANEL_GLASS = Material.LIGHT_GRAY_STAINED_GLASS_PANE;

  /** Crisp four-corner accent: the brightest tier of the frame, beveling the card edge. */
  static final Material FRAME_CORNER_GLASS = Material.WHITE_STAINED_GLASS_PANE;

  static final int FILTER_STATUS_START = 10;

  static final int FILTER_CATEGORY_SLOT = 28;

  static final int FILTER_MINE_SLOT = 30;

  static final int FILTER_SORT_SLOT = 32;

  static final int FILTER_PRIORITY_SLOT = 34;

  static final int FILTER_OVERDUE_SLOT = 36;

  static final int FILTER_RESET_SLOT = 38;

  static final ReportStatus[] FILTER_STATUSES = {
    null,
    ReportStatus.OPEN,
    ReportStatus.CLAIMED,
    ReportStatus.RESOLVED,
    ReportStatus.REJECTED,
    ReportStatus.DUPLICATE,
    ReportStatus.AUTO_CLOSED
  };

  static final class FlowState {

    String target = "";

    String category = "";

    String detail = "";

    int page = 1;

    String query = "";

    List<ChatSample> chatSamples = List.of();

    final Set<Integer> selectedChat = new LinkedHashSet<>();

    boolean chatFlow;

    void resetChat() {

      chatSamples = List.of();

      selectedChat.clear();

      chatFlow = false;
    }

    List<ReportChatSelection> selectedChatSelections() {

      return ChatSelectionSupport.fromSamples(chatSamples, selectedChat);
    }
  }

  static final class ChatReviewState {

    long reportId;

    List<ChatSample> samples = List.of();
  }

  static final class AdminState {

    ReportFilter filter = ReportFilter.all();

    int page = 1;
  }

  /** Working filter + page of the player's own report history view. */
  static final class HistoryState {

    ReportFilter filter = ReportFilter.all();

    int page = 1;
  }

  final ReportDeskPlugin plugin;

  final AdminGuiService adminGui;

  final PlayerFlowGui playerFlow;

  final AdminListGui adminList;

  final AdminDetailGui adminDetail;

  final PlayerHistoryGui playerHistory;

  final PostProcessGui postProcess;

  final Map<UUID, FlowState> flows = new ConcurrentHashMap<>();

  final Map<UUID, AdminState> adminStates = new ConcurrentHashMap<>();

  final Map<UUID, HistoryState> historyStates = new ConcurrentHashMap<>();

  final Map<UUID, ChatReviewState> chatReviews = new ConcurrentHashMap<>();

  final Map<UUID, Long> lastAdminAction = new ConcurrentHashMap<>();

  /** Per-player reply cooldown, separate from the admin action map so a player's history reply
   * cannot be blocked by their own (or anyone's) admin GUI action timestamps. */
  final Map<UUID, Long> lastPlayerReply = new ConcurrentHashMap<>();

  /** Live config instance the frame materials were last resolved from; a change triggers re-resolution. */
  PluginConfig frameConfig;

  /** Resolved outer-perimeter frame material (defaults to the brand light-blue accent). */
  Material frameBorderMaterial = FRAME_BORDER_GLASS;

  /** Resolved interior background material (defaults to a soft light gray). */
  Material framePanelMaterial = FRAME_PANEL_GLASS;

  /** Resolved four-corner accent material (defaults to a crisp white bevel). */
  Material frameCornerMaterial = FRAME_CORNER_GLASS;

  /**
   * Pre-built base stack for each frame tier, rebuilt only when the live config changes. The
   * frame fill clones one of these per empty slot instead of constructing a fresh ItemStack and
   * ItemMeta for ~50 slots on every panel open / page turn; the cloned stacks are behaviour-
   * identical (same material, display name and empty lore).
   */
  ItemStack frameBorderStack;

  ItemStack framePanelStack;

  ItemStack frameCornerStack;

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

    this.playerFlow = new PlayerFlowGui(this);

    this.adminList = new AdminListGui(this);

    this.adminDetail = new AdminDetailGui(this);

    this.playerHistory = new PlayerHistoryGui(this);

    this.postProcess = new PostProcessGui(this);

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


  // ---------------------------------------------------------------------

  // Flow delegates: public surface unchanged, rendering delegated to focused collaborators

  // ---------------------------------------------------------------------

  public void beginReport(Player player) {
    setViewer(player);

    playerFlow.beginReport(player);
  }

  public void beginReport(Player player, String target) {
    setViewer(player);

    playerFlow.beginReport(player, target);
  }

  public void openPlayerSelect(Player player, int requestedPage) {
    setViewer(player);

    playerFlow.openPlayerSelect(player, requestedPage);
  }

  public void openCategorySelect(Player player) {
    setViewer(player);

    playerFlow.openCategorySelect(player);
  }

  public void openConfirm(Player player) {
    setViewer(player);

    playerFlow.openConfirm(player);
  }

  public void openAdminList(Player player, ReportFilter filter, int requestedPage) {
    setViewer(player);

    adminList.openAdminList(player, filter, requestedPage);
  }

  public void openAdminList(Player player) {
    setViewer(player);

    adminList.openAdminList(player);
  }

  public void openFilter(Player player, ReportFilter filter, int page) {
    setViewer(player);

    adminList.openFilter(player, filter, page);
  }

  public void showStats(Player player) {
    setViewer(player);

    adminList.showStats(player);
  }

  public void openDetail(Player player, long reportId) {
    setViewer(player);

    adminDetail.openDetail(player, reportId);
  }

  public void openDetail(Player player, Report report) {
    setViewer(player);

    adminDetail.openDetail(player, report);
  }

  public void openVerdict(Player player, long reportId) {
    setViewer(player);

    adminDetail.openVerdict(player, reportId);
  }

  public void openDelete(Player player, long reportId) {
    setViewer(player);

    adminDetail.openDelete(player, reportId);
  }

  public void openNotes(Player player, long reportId, int requestedPage) {
    setViewer(player);

    adminDetail.openNotes(player, reportId, requestedPage);
  }

  public void openReplies(Player player, long reportId, int requestedPage) {
    setViewer(player);

    adminDetail.openReplies(player, reportId, requestedPage);
  }

  public void openEvidence(Player player, Report report, Evidence evidence) {
    setViewer(player);

    adminDetail.openEvidence(player, report, evidence);
  }

  public void loadEvidence(Player player, Report report) {
    setViewer(player);

    adminDetail.loadEvidence(player, report);
  }

  public void loadChatReview(Player player, Report report) {
    setViewer(player);

    adminDetail.loadChatReview(player, report);
  }

  public void openChatReview(Player player, Report report, Evidence evidence, int requestedPage) {
    setViewer(player);

    adminDetail.openChatReview(player, report, evidence, requestedPage);
  }

  public void openHistory(Player player, ReportFilter filter, int requestedPage) {
    setViewer(player);

    playerHistory.openHistory(player, filter, requestedPage);
  }

  public void openHistoryDetail(Player player, long reportId) {
    setViewer(player);

    playerHistory.openHistoryDetail(player, reportId);
  }

  public void openHistoryReplies(Player player, long reportId, int requestedPage) {
    setViewer(player);

    playerHistory.openHistoryReplies(player, reportId, requestedPage);
  }

  public void openPostProcess(
      Player player,
      Report report,
      Verdict verdict,
      String staffName,
      boolean punishDone,
      boolean rewardDone) {
    setViewer(player);

    postProcess.openPostProcess(player, report, verdict, staffName, punishDone, rewardDone);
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

  // Click dispatch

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
      case PLAYER_SELECT -> playerFlow.clickPlayerSelect(player, holder, slot);

      case CATEGORY_SELECT -> playerFlow.clickCategorySelect(player, holder, slot);

      case CHAT_SELECT -> playerFlow.clickChatSelect(player, holder, slot);

      case CONFIRM -> playerFlow.clickConfirm(player, slot);

      case ADMIN_LIST -> adminList.clickAdminList(player, holder, slot, event.isRightClick());

      case ADMIN_FILTER -> adminList.clickAdminFilter(player, holder, slot);

      case ADMIN_DETAIL -> adminDetail.clickAdminDetail(player, holder, slot);

      case VERDICT -> adminDetail.clickVerdict(player, holder, slot);

      case POST_PROCESS -> postProcess.clickPostProcess(player, holder, slot);

      case DELETE -> adminDetail.clickDelete(player, holder, slot);

      case NOTES -> adminDetail.clickNotes(player, holder, slot);

      case EVIDENCE -> adminDetail.clickEvidence(player, holder, slot);

      case REPLIES -> adminDetail.clickReplies(player, holder, slot);

      case ADMIN_CHAT -> adminDetail.clickAdminChat(player, holder, slot);

      case HISTORY_LIST -> playerHistory.clickHistoryList(player, holder, slot);

      case HISTORY_FILTER -> playerHistory.clickHistoryFilter(player, holder, slot);

      case HISTORY_DETAIL -> playerHistory.clickHistoryDetail(player, holder, slot);

      case HISTORY_REPLIES -> playerHistory.clickHistoryReplies(player, holder, slot);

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

  // ---------------------------------------------------------------------

  // Shared helpers and layout constants

  // ---------------------------------------------------------------------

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


  List<ReportCategory> enabledCategories() {

    return plugin.config().categories().stream()
        .filter(ReportCategory::enabled)
        .sorted(
            java.util.Comparator.comparingInt(ReportCategory::priority)
                .reversed()
                .thenComparing(ReportCategory::id))
        .toList();
  }

  void afterDetailAction(Player player, ReportService.OpResult result) {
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

  void notifyResult(Player player, ReportService.OpResult result) {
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

  boolean requirePermission(Player player, String permission) {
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

  String component(String key) {

    return currentMessages().component(key);
  }

  List<String> components(String key) {

    return currentMessages().components(key, Map.of());
  }

  List<String> components(String key, Map<String, String> placeholders) {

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

  Material material(String name, Material fallback) {

    if (name == null || name.isBlank()) {

      return fallback;
    }

    try {

      return Material.valueOf(name.trim().toUpperCase(Locale.ROOT));

    } catch (IllegalArgumentException exception) {

      return fallback;
    }
  }

  void send(Player player, String key, Map<String, String> placeholders) {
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

  static String format(double value) {

    return String.format(Locale.ROOT, "%.1f", value);
  }
}
