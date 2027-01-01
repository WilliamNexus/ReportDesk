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

import com.reportdesk.core.BreakSample;
import com.reportdesk.core.ChatSample;
import com.reportdesk.core.ChatSelectionSupport;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.MoveSample;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportNote;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.NotificationService;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Admin report detail, verdict, evidence, notes, replies, chat review and their actions. */
final class AdminDetailGui {

  private final GuiService gui;

  AdminDetailGui(GuiService gui) {

    this.gui = gui;
  }

  public void openDetail(Player player, long reportId) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    openDetail(player, report);
  }

  public void openDetail(Player player, Report report) {
    gui.setViewer(player);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.ADMIN_DETAIL, report.id());

    Map<String, String> placeholders = gui.plugin.notification().placeholders(report);

    placeholders.put(
        "targetOpen", String.valueOf(gui.plugin.repository().countOpenForTarget(report.targetName())));

    placeholders.put(
        "targetTotal", String.valueOf(gui.plugin.repository().countForTarget(report.targetName())));

    // Resolve each permission once so every action button can be laid out with a consistent
    // available / muted treatment instead of looking clickable and failing only on click.
    boolean canAdmin = player.hasPermission("reportdesk.admin");
    boolean canClose = player.hasPermission("reportdesk.admin.close");
    boolean canDelete = player.hasPermission("reportdesk.admin.delete");
    boolean targetOnline = Bukkit.getPlayerExact(report.targetName()) != null;
    boolean hasNext = gui.plugin.repository().openCount() > (report.isOpen() ? 1 : 0);

    Inventory inventory = gui.create(holder, MessageKeys.GUI_DETAIL_TITLE, placeholders);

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
        gui.plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", gui.currentMessages().plain(MessageKeys.GENERAL_PRIORITY),
                    "value",
                        gui.plugin
                            .messages()
                            .plain(NotificationService.priorityKey(report.priority())))));

    priorityLore.add(
        gui.plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", gui.currentMessages().plain(MessageKeys.GENERAL_SLA),
                    "value", placeholders.get("sla"))));

    if (report.smartScore() > 0) {

      priorityLore.add(
          gui.plugin
              .messages()
              .component(
                  MessageKeys.ADMIN_GUI_STATS_LINE,
                  Map.of(
                      "key", gui.currentMessages().plain(MessageKeys.GENERAL_SMART_SCORE),
                      "value", String.valueOf(report.smartScore()))));
    }

    inventory.setItem(
        DETAIL_PRIORITY_SLOT,
        gui.item(
            priorityMaterial,
            gui.currentMessages().component(NotificationService.priorityKey(report.priority())),
            priorityLore));

    inventory.setItem(
        DETAIL_STATUS_SLOT,
        gui.item(
            gui.statusMaterial(report.status()),
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_INFO_NAME, placeholders),
            gui.currentMessages().components(MessageKeys.GUI_DETAIL_INFO_LORE, placeholders)));

    List<String> targetLore = new ArrayList<>();

    targetLore.add(
        gui.plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", gui.currentMessages().plain(MessageKeys.GENERAL_TARGET),
                    "value", report.targetName())));

    targetLore.add(
        gui.plugin
            .messages()
            .component(
                targetOnline ? MessageKeys.ADMIN_GUI_ONLINE : MessageKeys.ADMIN_GUI_OFFLINE));

    targetLore.add(
        gui.plugin
            .messages()
            .component(
                MessageKeys.ADMIN_GUI_STATS_LINE,
                Map.of(
                    "key", gui.currentMessages().plain(MessageKeys.GENERAL_TARGET_HISTORY),
                    "value",
                        gui.plugin
                            .messages()
                            .plain(
                                MessageKeys.GENERAL_TARGET_HISTORY_VALUE,
                                Map.of(
                                    "open", placeholders.get("targetOpen"),
                                    "total", placeholders.get("targetTotal"))))));

    inventory.setItem(
        DETAIL_TARGET_SLOT,
        gui.item(
            Material.PLAYER_HEAD,
            gui.plugin
                .messages()
                .component(
                    MessageKeys.REPORT_PLAYER_ITEM_NAME, Map.of("player", report.targetName())),
            targetLore));

    inventory.setItem(
        DETAIL_REPORT_SLOT,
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

    inventory.setItem(
        DETAIL_EVIDENCE_SLOT,
        gui.item(
            Material.SPYGLASS,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_EVIDENCE_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_EVIDENCE_LORE,
                    Map.of(
                        "state",
                        gui.plugin
                            .messages()
                            .plain(
                                gui.plugin.config().evidence().enabled()
                                    ? MessageKeys.GENERAL_ENABLED
                                    : MessageKeys.GENERAL_DISABLED)))));

    inventory.setItem(
        DETAIL_NOTES_SLOT,
        gui.item(
            Material.PAPER,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_NOTES_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_NOTES_LORE,
                    Map.of("count", String.valueOf(report.notes().size())))));

    inventory.setItem(
        DETAIL_CLOSE_NOTE_SLOT,
        gui.item(
            Material.NAME_TAG,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_CLOSE_NOTE_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_CLOSE_NOTE_LORE,
                    Map.of(
                        "note",
                        report.closeNote().isBlank()
                            ? gui.currentMessages().plain(MessageKeys.GENERAL_NONE)
                            : report.closeNote()))));

    if (!report.chatSelections().isEmpty()) {

      inventory.setItem(
          DETAIL_CHAT_SLOT,
          gui.item(
              Material.WRITTEN_BOOK,
              gui.plugin
                  .messages()
                  .component(
                      MessageKeys.ADMIN_GUI_CHAT_REVIEW_NAME,
                      Map.of("count", String.valueOf(report.chatSelections().size()))),
              gui.plugin
                  .messages()
                  .components(
                      MessageKeys.ADMIN_GUI_CHAT_REVIEW_LORE,
                      Map.of("count", String.valueOf(report.chatSelections().size())))));
    }

    inventory.setItem(
        DETAIL_CLAIM_SLOT,
        gui.actionItem(
            "claim",
            Material.LIME_DYE,
            MessageKeys.GUI_DETAIL_CLAIM_NAME,
            MessageKeys.GUI_DETAIL_CLAIM_LORE,
            detailActionState(
                "claim", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.PRIMARY));

    inventory.setItem(
        DETAIL_RELEASE_SLOT,
        gui.actionItem(
            "release",
            Material.GRAY_DYE,
            MessageKeys.GUI_DETAIL_RELEASE_NAME,
            MessageKeys.GUI_DETAIL_RELEASE_LORE,
            detailActionState(
                "release", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_TELEPORT_SLOT,
        gui.actionItem(
            "teleport",
            Material.ENDER_PEARL,
            MessageKeys.GUI_DETAIL_TELEPORT_NAME,
            MessageKeys.GUI_DETAIL_TELEPORT_LORE,
            detailActionState(
                "teleport", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_VERDICT_SLOT,
        gui.actionItem(
            "close",
            Material.REDSTONE,
            MessageKeys.GUI_DETAIL_CLOSE_NAME,
            MessageKeys.GUI_DETAIL_CLOSE_LORE,
            detailActionState(
                "close", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.PRIMARY));

    inventory.setItem(
        DETAIL_REOPEN_SLOT,
        gui.actionItem(
            "reopen",
            Material.GREEN_DYE,
            MessageKeys.GUI_DETAIL_REOPEN_NAME,
            MessageKeys.GUI_DETAIL_REOPEN_LORE,
            detailActionState(
                "reopen", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.NONE));

    inventory.setItem(
        DETAIL_NEXT_SLOT,
        gui.actionItem(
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
        gui.actionItem(
            "delete",
            Material.BARRIER,
            MessageKeys.GUI_DETAIL_DELETE_NAME,
            MessageKeys.GUI_DETAIL_DELETE_LORE,
            detailActionState(
                "delete", report.status(), targetOnline, canAdmin, canClose, canDelete, hasNext),
            Accent.DANGER));

    inventory.setItem(
        REPLIES_SLOT,
        gui.item(
            Material.WRITABLE_BOOK,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_REPLIES_NAME, placeholders),
            gui.currentMessages().components(MessageKeys.GUI_DETAIL_REPLIES_LORE, placeholders)));

    inventory.setItem(
        REFRESH_SLOT,
        gui.item(
            Material.SUNFLOWER,
            gui.component(MessageKeys.ADMIN_GUI_REFRESH_NAME),
            gui.components(MessageKeys.ADMIN_GUI_REFRESH_LORE)));

    gui.backButton(inventory);

    gui.hubButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openVerdict(Player player, long reportId) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.VERDICT, report.id());

    Map<String, String> summaryPlaceholders = gui.plugin.notification().placeholders(report);

    summaryPlaceholders.put(
        "targetOpen", String.valueOf(gui.plugin.repository().countOpenForTarget(report.targetName())));

    summaryPlaceholders.put(
        "targetTotal", String.valueOf(gui.plugin.repository().countForTarget(report.targetName())));

    Inventory inventory =
        gui.create(holder, MessageKeys.GUI_VERDICT_TITLE, Map.of("id", String.valueOf(report.id())));

    // Summary card so the judge always sees which report is on the table.
    inventory.setItem(
        4,
        gui.item(
            Material.BOOK,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_INFO_NAME, summaryPlaceholders),
            gui.plugin
                .messages()
                .components(MessageKeys.GUI_DETAIL_INFO_LORE, summaryPlaceholders)));

    inventory.setItem(
        11,
        gui.accentItem(
            Material.LIME_CONCRETE,
            gui.component(MessageKeys.GUI_VERDICT_RESOLVED_NAME),
            gui.components(MessageKeys.GUI_VERDICT_RESOLVED_LORE),
            Accent.PRIMARY));

    inventory.setItem(
        13,
        gui.item(
            Material.RED_CONCRETE,
            gui.component(MessageKeys.GUI_VERDICT_REJECTED_NAME),
            gui.components(MessageKeys.GUI_VERDICT_REJECTED_LORE)));

    inventory.setItem(
        15,
        gui.item(
            Material.GRAY_CONCRETE,
            gui.component(MessageKeys.GUI_VERDICT_DUPLICATE_NAME),
            gui.components(MessageKeys.GUI_VERDICT_DUPLICATE_LORE)));

    inventory.setItem(
        17,
        gui.item(
            Material.YELLOW_CONCRETE,
            gui.component(MessageKeys.GUI_VERDICT_INSUFFICIENT_NAME),
            gui.components(MessageKeys.GUI_VERDICT_INSUFFICIENT_LORE)));

    inventory.setItem(
        45,
        gui.item(
            Material.SPECTRAL_ARROW,
            gui.currentMessages().component(MessageKeys.GUI_DETAIL_NEXT_NAME),
            gui.plugin
                .messages()
                .components(
                    MessageKeys.GUI_DETAIL_NEXT_LORE,
                    Map.of("count", String.valueOf(gui.plugin.repository().openCount())))));

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openDelete(Player player, long reportId) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    ReportDeskHolder holder = ReportDeskHolder.of(ReportDeskHolder.Type.DELETE, report.id());

    Inventory inventory =
        gui.create(holder, MessageKeys.GUI_DELETE_TITLE, Map.of("id", String.valueOf(report.id())));

    inventory.setItem(
        11,
        gui.accentItem(
            Material.BARRIER,
            gui.component(MessageKeys.GUI_DELETE_YES_NAME),
            gui.components(MessageKeys.GUI_DELETE_YES_LORE),
            Accent.DANGER));

    inventory.setItem(
        15,
        gui.accentItem(
            Material.LIME_DYE,
            gui.component(MessageKeys.GUI_DELETE_NO_NAME),
            gui.components(MessageKeys.GUI_DELETE_NO_LORE),
            Accent.PRIMARY));

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openNotes(Player player, long reportId, int requestedPage) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportNote> page = Page.of(report.notes(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.NOTES, report.id(), page.page());

    Inventory inventory =
        gui.create(holder, MessageKeys.GUI_NOTES_TITLE, Map.of("id", String.valueOf(report.id())));

    int index = 0;

    for (ReportNote note : page.items()) {

      if (index >= pageSize) {

        break;
      }

      int slot = listSlot(index);

      Map<String, String> placeholders =
          Map.of(
              "author", note.authorName(),
              "time", TimeText.absolute(note.createdAt(), gui.currentMessages()),
              "text", note.text());

      inventory.setItem(
          slot,
          gui.item(
              Material.PAPER,
              gui.currentMessages().component(MessageKeys.GUI_NOTES_ITEM_NAME, placeholders),
              gui.currentMessages().components(MessageKeys.GUI_NOTES_ITEM_LORE, placeholders)));

      index++;
    }

    if (page.items().isEmpty()) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(
              Material.PAPER, gui.currentMessages().component(MessageKeys.GUI_NOTES_EMPTY), List.of()));
    }

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        gui.item(
            Material.EMERALD,
            gui.component(MessageKeys.GUI_NOTES_ADD_NAME),
            gui.components(MessageKeys.GUI_NOTES_ADD_LORE)));

    gui.backButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openReplies(Player player, long reportId, int requestedPage) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(reportId).orElse(null);

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(reportId)));

      return;
    }

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ReportReply> page = Page.of(report.replies(), requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.REPLIES, report.id(), page.page());

    Map<String, String> title =
        Map.of(
            "id", String.valueOf(report.id()),
            "target", report.targetName());

    Inventory inventory = gui.create(holder, MessageKeys.GUI_REPLIES_TITLE, title);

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

    inventory.setItem(
        ACTION_MIDDLE_SLOT,
        gui.item(
            Material.EMERALD,
            gui.component(MessageKeys.GUI_REPLIES_ADD_NAME),
            gui.components(MessageKeys.GUI_REPLIES_ADD_LORE)));

    gui.backButton(inventory);

    gui.pageNavigation(inventory, page);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  public void openEvidence(Player player, Report report, Evidence evidence) {
    gui.setViewer(player);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.EVIDENCE, report == null ? 0L : report.id());

    Map<String, String> titlePlaceholders =
        report == null
            ? Map.of("id", "?", "target", "")
            : gui.plugin.notification().placeholders(report);

    Inventory inventory = gui.create(holder, MessageKeys.GUI_DETAIL_TITLE, titlePlaceholders);

    if (evidence == null) {

      inventory.setItem(
          EMPTY_SLOT,
          gui.item(
              Material.PAPER,
              gui.currentMessages().component(MessageKeys.EVIDENCE_NOT_CAPTURED),
              List.of()));

      gui.closeButton(inventory);

      gui.fill(inventory, holder);

      player.openInventory(inventory);

      return;
    }

    inventory.setItem(
        4,
        gui.item(
            Material.PLAYER_HEAD,
            gui.currentMessages().component(MessageKeys.GENERAL_EVIDENCE),
            gui.plugin.view().evidenceSummary(evidence, gui.currentMessages())));

    if (!evidence.world().isBlank()) {

      inventory.setItem(
          10,
          gui.item(
              Material.GRASS_BLOCK,
              gui.plugin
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
          gui.item(
              Material.COMMAND_BLOCK,
              gui.plugin
                  .messages()
                  .component(MessageKeys.EVIDENCE_GAME_MODE, Map.of("mode", evidence.gameMode())),
              List.of()));
    }

    inventory.setItem(
        14,
        gui.item(
            Material.GOLDEN_APPLE,
            gui.plugin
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

      inventoryLore.add(gui.currentMessages().component(MessageKeys.EVIDENCE_INVENTORY_EMPTY));
    }

    inventory.setItem(
        20,
        gui.item(
            Material.CHEST,
            gui.plugin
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
          gui.item(
              Material.IRON_CHESTPLATE,
              gui.currentMessages().component(MessageKeys.EVIDENCE_ARMOR, Map.of("items", "")),
              armorLore));
    }

    List<String> chatLore = new ArrayList<>();

    for (ChatSample sample : evidence.chat()) {

      chatLore.add(
          gui.plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_CHAT_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), gui.currentMessages()),
                      "player", sample.playerName(),
                      "message", sample.message())));
    }

    if (chatLore.isEmpty()) {

      chatLore.add(gui.currentMessages().component(MessageKeys.EVIDENCE_CHAT_EMPTY));
    }

    inventory.setItem(
        24,
        gui.item(
            Material.WRITABLE_BOOK,
            gui.currentMessages().component(MessageKeys.EVIDENCE_CHAT),
            chatLore));

    List<String> breakLore = new ArrayList<>();

    for (BreakSample sample : evidence.blockBreaks()) {

      breakLore.add(
          gui.plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_BLOCK_BREAK_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), gui.currentMessages()),
                      "world", sample.world(),
                      "x", String.valueOf(sample.x()),
                      "y", String.valueOf(sample.y()),
                      "z", String.valueOf(sample.z()),
                      "material", sample.material())));
    }

    inventory.setItem(
        30,
        gui.item(
            Material.IRON_PICKAXE,
            gui.plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_BLOCK_BREAK,
                    Map.of("count", String.valueOf(evidence.blockBreaks().size()))),
            breakLore));

    List<String> moveLore = new ArrayList<>();

    for (MoveSample sample : evidence.movement()) {

      moveLore.add(
          gui.plugin
              .messages()
              .component(
                  MessageKeys.EVIDENCE_MOVEMENT_LINE,
                  Map.of(
                      "time", TimeText.absolute(sample.createdAt(), gui.currentMessages()),
                      "world", sample.world(),
                      "x", format(sample.x()),
                      "y", format(sample.y()),
                      "z", format(sample.z()),
                      "ground",
                          gui.plugin
                              .messages()
                              .plain(
                                  sample.onGround()
                                      ? MessageKeys.GENERAL_YES
                                      : MessageKeys.GENERAL_NO))));
    }

    inventory.setItem(
        32,
        gui.item(
            Material.FEATHER,
            gui.plugin
                .messages()
                .component(
                    MessageKeys.EVIDENCE_MOVEMENT,
                    Map.of("count", String.valueOf(evidence.movement().size()))),
            moveLore));

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Reads evidence off the main thread and only opens the inventory once the
   *
   * <p>snapshot has been loaded.
   */
  public void loadEvidence(Player player, Report report) {
    gui.setViewer(player);

    if (!gui.plugin.config().evidence().enabled()) {

      gui.send(player, MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of());

      return;
    }

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    if (!report.evidence().present()) {

      gui.send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", String.valueOf(report.id())));

      return;
    }

    gui.send(player, MessageKeys.GUI_EVIDENCE_LOADING, Map.of());

    gui.plugin
        .evidence()
        .load(report.id())
        .whenComplete(
            (loaded, throwable) ->
                gui.runSync(
                    player,
                    () -> {
                      if (!player.isOnline()) {

                        return;
                      }

                      if (throwable != null) {

                        gui.plugin
                            .getLogger()
                            .warning(
                                "Failed to load evidence #"
                                    + report.id()
                                    + ": "
                                    + throwable.getMessage());

                        gui.send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      if (loaded.isEmpty()) {

                        gui.send(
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
    gui.setViewer(player);

    if (!gui.plugin.config().evidence().enabled()) {

      gui.send(player, MessageKeys.ADMIN_EVIDENCE_DISABLED, Map.of());

      return;
    }

    if (report == null) {

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", "?"));

      return;
    }

    if (report.chatSelections().isEmpty()) {

      gui.send(player, MessageKeys.ADMIN_GUI_CHAT_EMPTY, Map.of());

      return;
    }

    if (!report.evidence().present()) {

      gui.send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", String.valueOf(report.id())));

      return;
    }

    gui.send(player, MessageKeys.GUI_EVIDENCE_LOADING, Map.of());

    gui.plugin
        .evidence()
        .load(report.id())
        .whenComplete(
            (loaded, throwable) ->
                gui.runSync(
                    player,
                    () -> {
                      if (!player.isOnline()) {

                        return;
                      }

                      if (throwable != null) {

                        gui.plugin
                            .getLogger()
                            .warning(
                                "Failed to load chat evidence #"
                                    + report.id()
                                    + ": "
                                    + throwable.getMessage());

                        gui.send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      if (loaded.isEmpty()) {

                        gui.send(
                            player,
                            MessageKeys.ADMIN_EVIDENCE_EMPTY,
                            Map.of("id", String.valueOf(report.id())));

                        return;
                      }

                      openChatReview(player, report, loaded.get(), 1);
                    }));
  }

  public void openChatReview(Player player, Report report, Evidence evidence, int requestedPage) {
    gui.setViewer(player);

    if (report == null || evidence == null) {

      gui.send(player, MessageKeys.ADMIN_EVIDENCE_EMPTY, Map.of("id", "?"));

      return;
    }

    List<ChatSample> history =
        ChatSelectionSupport.chronological(evidence.chat(), report.targetName());

    ChatReviewState state =
        gui.chatReviews.computeIfAbsent(player.getUniqueId(), ignored -> new ChatReviewState());

    state.reportId = report.id();

    state.samples = history;

    renderChatReview(player, report, state, requestedPage);
  }

  void renderChatReview(
      Player player, Report report, ChatReviewState state, int requestedPage) {
    gui.setViewer(player);

    int pageSize =
        Math.min(gui.plugin.config().reports().guiPageSize(), actionReservedListCapacity());

    Page<ChatSample> page = Page.of(state.samples, requestedPage, pageSize);

    ReportDeskHolder holder =
        ReportDeskHolder.of(ReportDeskHolder.Type.ADMIN_CHAT, report.id(), page.page());

    Map<String, String> title =
        Map.of(
            "target", report.targetName(),
            "page", String.valueOf(page.page()),
            "pages", String.valueOf(page.totalPages()));

    Inventory inventory = gui.create(holder, MessageKeys.ADMIN_GUI_CHAT_TITLE, title);

    Map<String, String> summary =
        Map.of(
            "total", String.valueOf(state.samples.size()),
            "selected", String.valueOf(report.chatSelections().size()),
            "page", String.valueOf(page.page()),
            "pages", String.valueOf(page.totalPages()));

    inventory.setItem(
        4,
        gui.item(
            Material.WRITTEN_BOOK,
            gui.currentMessages().component(MessageKeys.ADMIN_GUI_CHAT_SUMMARY_NAME, summary),
            gui.currentMessages().components(MessageKeys.ADMIN_GUI_CHAT_SUMMARY_LORE, summary)));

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
              "time", TimeText.absolute(sample.createdAt(), gui.currentMessages()),
              "message", sample.message());

      inventory.setItem(
          slot,
          gui.item(
              selected ? Material.WRITTEN_BOOK : Material.PAPER,
              gui.plugin
                  .messages()
                  .component(
                      selected
                          ? MessageKeys.ADMIN_GUI_CHAT_SELECTED_NAME
                          : MessageKeys.ADMIN_GUI_CHAT_ITEM_NAME,
                      placeholders),
              gui.plugin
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
          gui.item(
              Material.PAPER,
              gui.currentMessages().component(MessageKeys.ADMIN_GUI_CHAT_EMPTY),
              List.of()));
    }

    gui.pageNavigation(inventory, page);

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  void clickAdminChat(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      openDetail(player, holder.reportId());

      return;
    }

    if (slot != PREVIOUS_SLOT && slot != NEXT_SLOT) {

      return;
    }

    Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      gui.send(
          player,
          MessageKeys.GENERAL_REPORT_NOT_FOUND,
          Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    ChatReviewState state = gui.chatReviews.get(player.getUniqueId());

    if (state == null || state.reportId != report.id() || state.samples.isEmpty()) {

      loadChatReview(player, report);

      return;
    }

    int target = slot == PREVIOUS_SLOT ? holder.page() - 1 : holder.page() + 1;

    renderChatReview(player, report, state, target);
  }

  void clickAdminDetail(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      gui.send(
          player,
          MessageKeys.GENERAL_REPORT_NOT_FOUND,
          Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    switch (slot) {
      case CLOSE_SLOT -> player.closeInventory();

      case BACK_SLOT -> gui.openAdminList(player);

      case DETAIL_CLAIM_SLOT -> {
        if (!gui.adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = gui.plugin.reportService().claim(report, player);

        gui.notifyResult(player, result);

        gui.afterDetailAction(player, result);
      }

      case DETAIL_RELEASE_SLOT -> {
        if (!gui.adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = gui.plugin.reportService().release(report, player);

        gui.notifyResult(player, result);

        gui.afterDetailAction(player, result);
      }

      case DETAIL_TELEPORT_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.admin")) {

          return;
        }

        if (!gui.adminActionAllowed(player)) {

          return;
        }

        Player target = Bukkit.getPlayerExact(report.targetName());

        if (target == null) {

          gui.play(player, gui.plugin.config().gui().soundError());

          gui.send(player, MessageKeys.ADMIN_TARGET_NOT_ONLINE, Map.of());

          return;
        }

        if (gui.plugin.taskScheduler().isFolia()) {

          // Folia: reading the target's location and teleporting the admin are both
          // region-bound, so read the location on the target's region, then run the
          // teleport and the follow-up feedback on the admin's own region. Folia's
          // teleport machinery handles the cross-region placement.
          gui.plugin
              .taskScheduler()
              .forEntity(
                  target,
                  () -> {
                    final org.bukkit.Location location = target.getLocation();
                    final String targetName = target.getName();

                    gui.plugin
                        .taskScheduler()
                        .forEntity(
                            player,
                            () -> {
                              if (!player.isOnline()) {

                                return;
                              }

                              player.teleport(location);

                              gui.play(player, gui.plugin.config().gui().soundSuccess());

                              gui.send(
                                  player,
                                  MessageKeys.ADMIN_TELEPORTED,
                                  Map.of("target", targetName));

                              gui.plugin.audit("TELEPORT", player, report, targetName);
                            });
                  });

          return;
        }

        player.teleport(target.getLocation());

        gui.play(player, gui.plugin.config().gui().soundSuccess());

        gui.send(player, MessageKeys.ADMIN_TELEPORTED, Map.of("target", target.getName()));

        gui.plugin.audit("TELEPORT", player, report, target.getName());
      }

      case DETAIL_VERDICT_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.admin.close")) {

          return;
        }

        gui.play(player, gui.plugin.config().gui().soundClick());

        openVerdict(player, report.id());
      }

      case DETAIL_REOPEN_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.admin.close")) {

          return;
        }

        if (!gui.adminActionAllowed(player)) {

          return;
        }

        ReportService.OpResult result = gui.plugin.reportService().reopen(report, player);

        gui.notifyResult(player, result);

        gui.afterDetailAction(player, result);
      }

      case DETAIL_DELETE_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.admin.delete")) {

          return;
        }

        gui.play(player, gui.plugin.config().gui().soundClick());

        openDelete(player, report.id());
      }

      case DETAIL_EVIDENCE_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.evidence")) {

          return;
        }

        if (!gui.adminActionAllowed(player)) {

          return;
        }

        gui.plugin.audit("VIEW_EVIDENCE", player, report, "");

        loadEvidence(player, report);
      }

      case DETAIL_NOTES_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openNotes(player, report.id(), 1);
      }

      case DETAIL_CHAT_SLOT -> {
        if (!gui.requirePermission(player, "reportdesk.evidence")) {

          return;
        }

        if (!gui.adminActionAllowed(player)) {

          return;
        }

        gui.plugin.audit("VIEW_CHAT", player, report, "");

        loadChatReview(player, report);
      }

      case DETAIL_NEXT_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openNextOpenReport(player, report.id());
      }

      case REPLIES_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openReplies(player, report.id(), 1);
      }

      case REFRESH_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        openDetail(player, report.id());
      }

      case HUB_SLOT -> {
        gui.play(player, gui.plugin.config().gui().soundClick());

        gui.adminGui.openHub(player);
      }

      default -> {

        // Decorative slot.

      }
    }
  }

  void openNextOpenReport(Player player, long currentId) {
    gui.setViewer(player);

    Report next = firstOpenReport(ReportStatus.OPEN, currentId);

    if (next == null) {

      next = firstOpenReport(ReportStatus.CLAIMED, currentId);
    }

    if (next == null) {

      // No further open report: keep the current detail panel on screen and signal with the error
      // tone instead of a chat message that would dismiss the container on some clients.
      gui.play(player, gui.plugin.config().gui().soundError());

      return;
    }

    openDetail(player, next);
  }

  Report firstOpenReport(ReportStatus status, long excludeId) {

    return gui.plugin
        .repository()
        .filter(ReportFilter.ofStatus(status).withSort(ReportFilter.SortOrder.OLDEST))
        .stream()
        .filter(report -> report.id() != excludeId)
        .findFirst()
        .orElse(null);
  }

  void clickVerdict(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());

      return;
    }

    if (slot == 45) {

      gui.play(player, gui.plugin.config().gui().soundClick());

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

    if (!gui.requirePermission(player, "reportdesk.admin.close")) {

      return;
    }

    if (!gui.adminActionAllowed(player)) {

      return;
    }

    Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

    ReportService.OpResult result = gui.plugin.reportService().close(report, verdict, player, "");

    gui.notifyResult(player, result);

    if (result.success() && verdict == Verdict.RESOLVED && gui.postProcessAvailable()) {

      gui.openPostProcess(player, result.report(), verdict, player.getName(), false, false);

      return;
    }

    gui.afterDetailAction(player, result);
  }

  void clickDelete(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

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

    if (!gui.requirePermission(player, "reportdesk.admin.delete")) {

      return;
    }

    if (!gui.adminActionAllowed(player)) {

      return;
    }

    Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

    ReportService.OpResult result = gui.plugin.reportService().delete(report, player);

    gui.notifyResult(player, result);

    if (result.success()) {

      player.closeInventory();
    }
  }

  void clickNotes(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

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

      gui.plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_NOTES_ADD_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline()) {

                  return;
                }

                if (!gui.adminActionAllowed(player)) {

                  return;
                }

                Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

                ReportService.OpResult result =
                    gui.plugin.reportService().addNote(report, player, text);

                gui.notifyResult(player, result);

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

  void clickReplies(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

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

      gui.plugin
          .chatInput()
          .request(
              player,
              MessageKeys.GUI_REPLIES_ADD_PROMPT,
              Map.of(),
              text -> {
                if (!player.isOnline() || !gui.adminActionAllowed(player)) {

                  return;
                }

                Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

                ReportService.OpResult result =
                    gui.plugin.reportService().addReply(report, player, text, true);

                gui.notifyResult(player, result);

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

  void clickEvidence(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT) {

      player.closeInventory();

      return;
    }

    if (slot == BACK_SLOT) {

      openDetail(player, holder.reportId());
    }
  }
}
