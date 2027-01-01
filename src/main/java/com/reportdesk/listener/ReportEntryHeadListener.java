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

package com.reportdesk.listener;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.i18n.MessageKeys;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Optional right-click report entry through a marked item (roadmap R3).
 *
 * <p>Only {@link InventoryClickEvent} is used — no high-frequency event is registered, and the
 * listener itself is not registered at all while {@code gui.report-entry-head.enabled=false}. The
 * first line of the handler still guards on the switch so a stale registration is inert.
 *
 * <p>Any item carrying the {@code reportdesk:report_entry_head} PDC flag (BYTE = 1) becomes a
 * report button; ReportDesk never hands out a special item. Copies of the item behave identically
 * to the original and cannot bypass cooldown, rate limits or target validation because the click
 * only opens the normal GUI flow, which calls {@code ReportService.submit}.
 */
public final class ReportEntryHeadListener implements Listener {

  /** Namespaced key name for the marker; admins/datapacks set it as PDC BYTE with value 1. */
  public static final String MARKER_KEY = "report_entry_head";

  private static final byte MARKER_VALUE = 1;

  private final ReportDeskPlugin plugin;

  private final NamespacedKey key;

  public ReportEntryHeadListener(ReportDeskPlugin plugin) {

    this.plugin = plugin;

    this.key = markerKey(plugin);
  }

  /** The namespaced key used to mark an item as a report entry button. */
  public static NamespacedKey markerKey(Plugin plugin) {

    return new NamespacedKey(plugin, MARKER_KEY);
  }

  /** True when the item's meta carries the exact ReportDesk marker. */
  public static boolean isMarked(ItemStack item, NamespacedKey key) {

    if (item == null || item.getType().isAir() || !item.hasItemMeta() || key == null) {

      return false;
    }

    ItemMeta meta = item.getItemMeta();

    if (meta == null) {

      return false;
    }

    Byte value = meta.getPersistentDataContainer().get(key, PersistentDataType.BYTE);

    return value != null && value == MARKER_VALUE;
  }

  @EventHandler(ignoreCancelled = true)
  public void onInventoryClick(InventoryClickEvent event) {

    if (!plugin.config().gui().reportEntryHeadEnabled()) {

      return;
    }

    if (event.getClick() != ClickType.RIGHT && event.getClick() != ClickType.SHIFT_RIGHT) {

      return;
    }

    ItemStack item = event.getCurrentItem();

    if (!isMarked(item, key)) {

      return;
    }

    event.setCancelled(true);

    if (!(event.getWhoClicked() instanceof Player player)) {

      return;
    }

    if (!plugin.config().gui().enabled()) {

      player.sendMessage(
          plugin
              .messagesFor(player)
              .prefixed(MessageKeys.REPORT_HEAD_ENTRY_GUI_DISABLED, Map.of()));

      return;
    }

    // Normal GUI flow: target selection -> category -> confirmation -> ReportService.submit.
    plugin.gui().beginReport(player);
  }
}
