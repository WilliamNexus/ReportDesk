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
import org.bukkit.entity.Player;

/**
 * Manual post-processing action layer. Unlike {@link PunishmentService} (which auto-fires the
 * instant a report is closed), this layer is invoked by staff from the post-processing GUI so they
 * can one-click execute configured punishment templates against the reported player and/or reward
 * templates against the reporter, or skip. Disabled by default; when disabled the only work done is
 * a single boolean check (AGENTS rule 5).
 *
 * <p>Command execution mirrors {@link PunishmentService}: templates run on the main thread and the
 * audit entries are written asynchronously by {@link ReportDeskPlugin#audit} (AGENTS rule 7), so a
 * GUI click never blocks on storage IO.
 */
public final class PostProcessService {

  /** Which template set is being executed. */
  public enum Role {
    /** Punishment templates, run against the reported player ({@code %player%}). */
    PUNISH,
    /** Reward templates, run against the reporter ({@code %reporter%}). */
    REWARD
  }

  private final ReportDeskPlugin plugin;

  public PostProcessService(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  /** Master switch; the GUI must check this once at its entry and short-circuit when false. */
  public boolean enabled() {

    return plugin.config().postProcess().enabled();
  }

  /** True when at least one punishment or reward command is configured. */
  public boolean hasAny() {

    return plugin.config().postProcess().hasAny();
  }

  /** Configured punishment templates against the reported player (empty when none). */
  public List<String> punishmentCommands() {

    return plugin.config().postProcess().punishmentCommands();
  }

  /** Configured reward templates against the reporter (empty when none). */
  public List<String> rewardCommands() {

    return plugin.config().postProcess().rewardCommands();
  }

  /**
   * The command templates for a given role. Callers render up to a few in the GUI and use the
   * "execute all" button to run the whole list.
   */
  public List<String> commands(Role role) {

    PluginConfig.PostProcess settings = plugin.config().postProcess();

    return role == Role.REWARD ? settings.rewardCommands() : settings.punishmentCommands();
  }

  /**
   * Executes the whole template list for a role against the report. Runs on the main thread (or is
   * scheduled onto it off-region) and writes one asynchronous audit entry per executed command.
   *
   * @param role      which template set to run
   * @param report    the closed report supplying the placeholder values
   * @param verdict   how the report was closed
   * @param staff     the admin who triggered the action (may be null for console; the name is used
   *     as the {@code %staff%} placeholder)
   * @return the number of commands actually executed. When the caller is already on the main thread
   *     (the normal GUI case) this is the real executed count; when called off the main thread the
   *     commands are queued for the next tick and the returned value is the planned count.
   */
  public int execute(Role role, Report report, Verdict verdict, Player staff) {

    List<String> raw = commands(role);

    if (raw.isEmpty() || report == null) {

      return 0;
    }

    int planned =
        raw.stream().filter(template -> template != null && !template.isBlank()).toList().size();

    String staffName = staff == null ? "console" : staff.getName();

    String action = role == Role.PUNISH ? "POST_PROCESS_PUNISH" : "POST_PROCESS_REWARD";

    if (com.reportdesk.util.PrimaryThread.isPrimaryThread()) {

      // Runs synchronously so the caller (GUI click) gets the real executed count; a failed
      // command is still counted and audited only on success, never a failure.
      int executed = 0;

      for (String template : raw) {

        if (template == null || template.isBlank()) {

          continue;
        }

        String resolved = resolve(template, report, verdict, staffName);

        try {

          Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);

          executed++;

          // One audit line per command so the exact executed template is traceable
          // (mirrors PunishmentService's per-command audit granularity).
          plugin.audit(action, staff, report.id(), resolved);

        } catch (RuntimeException exception) {

          plugin
              .getLogger()
              .warning(
                  "Post-process " + role + " command failed: " + exception.getMessage());
        }
      }

      return executed;
    }

    // Off the main thread (e.g. console automation): schedule the run; the caller is told the
    // planned count because the actual dispatch happens next tick.
    Bukkit.getScheduler()
        .runTask(
            plugin,
            () -> {
              for (String template : raw) {

                if (template == null || template.isBlank()) {

                  continue;
                }

                String resolved = resolve(template, report, verdict, staffName);

                try {

                  Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);

                  plugin.audit(action, staff, report.id(), resolved);

                } catch (RuntimeException exception) {

                  plugin
                      .getLogger()
                      .warning(
                          "Post-process " + role + " command failed: " + exception.getMessage());
                }
              }
            });

    return planned;
  }

  /**
   * Expands the placeholder tokens in a single template. Pure and side-effect free so it can be
   * unit-tested without a server. Tokens mirror {@link PunishmentService} plus {@code %reporter%}.
   */
  static String resolve(String template, Report report, Verdict verdict, String staffName) {

    String command = template.trim();

    if (command.startsWith("/")) {

      command = command.substring(1);
    }

    return command
        .replace("%player%", safe(report.targetName()))
        .replace("%reporter%", safe(report.reporterName()))
        .replace("%reason%", safe(report.detail()))
        .replace("%id%", String.valueOf(report.id()))
        .replace("%staff%", safe(staffName))
        .replace("%verdict%", verdict == null ? "" : verdict.name().toLowerCase(Locale.ROOT))
        .replace("%category%", safe(report.category()));
  }

  private static String safe(String value) {

    if (value == null) {

      return "";
    }

    return value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
  }
}
