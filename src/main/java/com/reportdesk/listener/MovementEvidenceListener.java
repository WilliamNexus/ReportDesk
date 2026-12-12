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
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

/**
 * Optional trajectory sampling. Registered only when {@code evidence.movement.enabled} is true
 * (default false). The very first statement checks the switch, so a disabled path performs no other
 * work.
 */
public final class MovementEvidenceListener implements Listener {

  private final ReportDeskPlugin plugin;

  public MovementEvidenceListener(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {

    if (!plugin.config().evidence().enabled()) {

      return;
    }

    if (!plugin.config().evidence().movement().enabled()) {

      return;
    }

    plugin.evidence().recordMove(event.getPlayer(), event.getTo());
  }
}
