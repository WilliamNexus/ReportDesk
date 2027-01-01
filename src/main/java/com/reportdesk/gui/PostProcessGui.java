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

import com.reportdesk.core.Report;
import com.reportdesk.core.Verdict;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.service.PostProcessService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Post-processing action layer panel (enhancement layer, default off). */
final class PostProcessGui {

  private final GuiService gui;

  PostProcessGui(GuiService gui) {

    this.gui = gui;
  }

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
    gui.setViewer(player);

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
        gui.create(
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
        gui.item(
            Material.BOOK,
            gui.currentMessages().component(MessageKeys.GUI_POST_PROCESS_INFO_NAME, info),
            gui.currentMessages().components(MessageKeys.GUI_POST_PROCESS_INFO_LORE, info)));

    PostProcessService pp = gui.plugin.postProcess();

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
        gui.item(
            Material.ENDER_EYE,
            gui.component(MessageKeys.GUI_POST_PROCESS_SKIP_NAME),
            gui.components(MessageKeys.GUI_POST_PROCESS_SKIP_LORE)));

    gui.backButton(inventory);

    gui.closeButton(inventory);

    gui.fill(inventory, holder);

    player.openInventory(inventory);
  }

  /**
   * Renders one role block (label + up to five visible templates + an "execute all" button). The
   * whole block is omitted when the role has no configured commands.
   */
  void renderPostProcessRole(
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
        gui.item(Material.COMPARATOR, gui.component(labelNameKey), List.of()));

    int count = Math.min(commands.size(), slots.length);

    for (int i = 0; i < count; i++) {

      String command = commands.get(i);

      List<String> lore =
          new ArrayList<>(gui.components(loreKey, info));

      lore.add(gui.currentMessages().component(MessageKeys.GUI_POST_PROCESS_COMMAND_LINE, Map.of("text", command)));

      inventory.setItem(slots[i], gui.item(Material.PAPER, gui.component(nameKey), lore));
    }

    int remaining = commands.size() - count;

    List<String> allLoreList = gui.components(allLoreKey);

    if (remaining > 0) {

      allLoreList.add(
          gui.currentMessages()
              .component(
                  MessageKeys.GUI_POST_PROCESS_COMMAND_MORE, Map.of("count", String.valueOf(remaining))));
    }

    // A finished role shows a dimmed, non-actionable marker instead of the live "run all" button,
    // so the panel re-open after a click cannot be clicked into a second execution.
    if (done) {

      allLoreList.add(gui.currentMessages().component(MessageKeys.GUI_POST_PROCESS_ALREADY_EXECUTED));

      inventory.setItem(
          allSlot,
          gui.item(Material.GRAY_DYE, gui.component(allNameKey), allLoreList));

      return;
    }

    inventory.setItem(
        allSlot,
        gui.item(Material.GLOWSTONE_DUST, gui.component(allNameKey), allLoreList));
  }

  void clickPostProcess(Player player, ReportDeskHolder holder, int slot) {
    gui.setViewer(player);

    if (slot == CLOSE_SLOT || slot == POST_PROCESS_SKIP) {

      player.closeInventory();

      if (slot == POST_PROCESS_SKIP) {

        gui.send(player, MessageKeys.GUI_POST_PROCESS_SKIPPED, Map.of("id", String.valueOf(holder.reportId())));
      }

      return;
    }

    if (slot == BACK_SLOT) {

      gui.openDetail(player, holder.reportId());

      return;
    }

    if (slot != POST_PROCESS_PUNISH_ALL && slot != POST_PROCESS_REWARD_ALL) {

      return;
    }

    if (!gui.requirePermission(player, "reportdesk.admin.close")) {

      return;
    }

    if (!gui.adminActionAllowed(player)) {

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

    Report report = gui.plugin.repository().get(holder.reportId()).orElse(null);

    if (report == null) {

      player.closeInventory();

      gui.send(player, MessageKeys.GENERAL_REPORT_NOT_FOUND, Map.of("id", String.valueOf(holder.reportId())));

      return;
    }

    if (alreadyDone) {

      gui.play(player, gui.plugin.config().gui().soundClick());

      gui.send(player, MessageKeys.GUI_POST_PROCESS_ALREADY_EXECUTED, Map.of("id", String.valueOf(report.id())));

      openPostProcess(player, report, verdictOf(holder), player.getName(), punishDone, rewardDone);

      return;
    }

    Verdict verdict = verdictOf(holder);

    int executed = gui.plugin.postProcess().execute(role, report, verdict, player);

    gui.play(player, executed > 0 ? gui.plugin.config().gui().soundSuccess() : gui.plugin.config().gui().soundError());

    gui.send(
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

  static Verdict verdictOf(ReportDeskHolder holder) {

    return Verdict.parse(holder.attribute("verdict", Verdict.RESOLVED.name()));
  }
}
