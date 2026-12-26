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
import com.reportdesk.core.Report;
import com.reportdesk.core.Verdict;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;

/**
 * Optional linkage-punishment layer. Disabled by default; when disabled the only work done is a
 * single boolean check.
 */
public final class PunishmentService {

  private final ReportDeskPlugin plugin;

  public PunishmentService(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  public void apply(Report report, Verdict verdict, String staffName) {

    PluginConfig.Punishments settings = plugin.config().punishments();

    if (!settings.enabled()) {

      return;
    }

    // Optional cross-server routing (network.punish-routing). Only local config command
    // templates are ever executed on whichever node runs them.
    if (plugin.network() != null && plugin.network().routePunishment(report, verdict, staffName)) {
      return;
    }

    applyInternal(report, verdict, staffName, true);
  }

  /**
   * Executes a punishment task received from another backend node. Runs only the local
   * {@code punishments.*-commands} templates (never arbitrary commands from the wire) and skips
   * third-party punishment channels so SPI channels only fire on the handling node. Disabled
   * punishment layer short-circuits on its first boolean check.
   */
  public void applyRemote(Report report, Verdict verdict, String staffName) {

    PluginConfig.Punishments settings = plugin.config().punishments();

    if (!settings.enabled() || report == null || verdict == null) {

      return;
    }

    applyInternal(report, verdict, staffName, false);
  }

  private void applyInternal(Report report, Verdict verdict, String staffName, boolean runChannels) {

    PluginConfig.Punishments settings = plugin.config().punishments();

    List<String> commands =
        switch (verdict) {
          case RESOLVED -> settings.resolvedCommands();

          case REJECTED, INSUFFICIENT -> settings.rejectedCommands();

          default -> List.of();
        };

    if (commands.isEmpty()) {

      return;
    }

    Runnable dispatch =
        () -> {
          for (String raw : commands) {

            if (raw == null || raw.isBlank()) {

              continue;
            }

            String command = raw.trim();

            if (command.startsWith("/")) {

              command = command.substring(1);
            }

            String resolved =
                command
                    .replace("%player%", safe(report.targetName()))
                    .replace("%reason%", safe(report.detail()))
                    .replace("%id%", String.valueOf(report.id()))
                    .replace("%staff%", safe(staffName))
                    .replace("%verdict%", verdict.name().toLowerCase(Locale.ROOT))
                    .replace("%category%", safe(report.category()));

            try {

              Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);

              plugin.logSystem("PUNISH", "system", report.id(), resolved);

            } catch (RuntimeException exception) {

              plugin.getLogger().warning("Punishment command failed: " + exception.getMessage());
            }
          }
        };

    Runnable channelDispatch =
        runChannels
            ? () ->
                plugin
                    .punishmentChannelRegistry()
                    .dispatch(report, verdict, staffName == null ? "" : staffName)
            : () -> {};

    if (com.reportdesk.util.PrimaryThread.isPrimaryThread()) {

      dispatch.run();

      channelDispatch.run();

    } else {

      Bukkit.getScheduler()
          .runTask(plugin, () -> {
            dispatch.run();

            channelDispatch.run();
          });
    }
  }

  private String safe(String value) {

    if (value == null) {

      return "";
    }

    return value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
  }
}
