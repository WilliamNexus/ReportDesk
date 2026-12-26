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
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Drops per-player in-memory state when a player leaves, and keeps the cached client language in
 * sync with the client. This is a base listener: it does not touch storage and is not a
 * high-frequency event.
 */
public final class PlayerSessionListener implements Listener {

  private final ReportDeskPlugin plugin;

  public PlayerSessionListener(ReportDeskPlugin plugin) {

    this.plugin = plugin;
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {

    Player player = event.getPlayer();

    plugin.offlineNotices().flush(player);

    if (plugin.network() != null) {
      plugin.network().onPlayerJoin(player);
    }

    if (plugin.config().languageSettings().perPlayerEnabled()) {

      // Resolve this player's client language on join (best-effort, cached for the session). The
      // probes never throw; when the language is unsupported or undetectable nothing is cached
      // and the player falls back to the server default language.
      resolveLanguage(player);

      // Re-read shortly after join through the region-aware scheduler: the client-information
      // packet carrying the locale can be processed just after PlayerJoinEvent on some cores, so
      // the join-time read alone may still see the default value. forPlayer is Folia-safe (runs on
      // the owning region thread) and degrades to the main thread on Paper. A further safety net
      // lives in PlayerLanguageResolver#resolveIfStale on every command / GUI open.
      UUID playerId = player.getUniqueId();
      plugin.taskScheduler()
          .forPlayer(
              playerId,
              () -> {
                if (player.isOnline() && plugin.config().languageSettings().perPlayerEnabled()) {

                  resolveLanguage(player);
                }
              });
    }

    // After the language is resolved, so the notice is rendered in the player's own language.
    // Tells an administrator once per session when a newer plugin version was found at startup.
    plugin.updates().notifyOnJoin(player);

    // A temporary web-console password is easy to miss in server startup logs. Remind every
    // administrator on join, once per session, until real accounts are configured.
    com.reportdesk.web.WebBootstrapNotice notice = plugin.webBootstrapNotice();
    if (notice == null
        || !(player.isOp() || player.hasPermission("reportdesk.admin"))) {
      return;
    }
    com.reportdesk.web.WebApiConfig web = plugin.config().webApi();
    String bind = web.bind();
    String host = "0.0.0.0".equals(bind) || bind.isBlank() ? "127.0.0.1" : bind;
    String url = "http://" + host + ":" + web.port();
    for (String line : notice.playerLines(url)) {
      player.sendMessage(line);
    }
  }

  /**
   * Fires when the client reports a new locale — on join once the client-information packet has
   * been processed, and again whenever the player changes the language in their client options.
   * Re-resolving here keeps the cached language correct for the rest of the session.
   */
  @EventHandler(priority = EventPriority.MONITOR)
  public void onLocaleChange(PlayerLocaleChangeEvent event) {

    if (!plugin.config().languageSettings().perPlayerEnabled()) {

      return;
    }

    resolveLanguage(event.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent event) {

    if (plugin.network() != null) {
      plugin.network().onPlayerQuit(event.getPlayer());
    }

    UUID playerId = event.getPlayer().getUniqueId();

    plugin.evidence().forget(playerId);

    plugin.chatInput().cancel(event.getPlayer(), false);

    plugin.gui().forget(playerId);

    plugin.reportCommand().forget(playerId);

    plugin.reportsCommand().forget(playerId);

    plugin.autoDetect().forget(playerId);

    plugin.playerLanguage().clear(playerId);

    plugin.updates().forget(playerId);

    if (plugin.nativeForm() != null) {
      plugin.nativeForm().forget(playerId);
    }
  }

  private void resolveLanguage(Player player) {

    plugin.playerLanguage().resolve(player, plugin.config().languageSettings().detectJava());
  }
}
