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

package com.reportdesk.command;

import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.config.ConfigKey;
import com.reportdesk.config.ConfigKeys;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.core.Page;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportFilter;
import com.reportdesk.core.ReportReply;
import com.reportdesk.core.SlaStats;
import com.reportdesk.core.SlaStats.SlaReport;
import com.reportdesk.core.SmartReviewStats;
import com.reportdesk.core.ReportStatus;
import com.reportdesk.core.Verdict;
import com.reportdesk.core.WatchEntry;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.ReportService;
import com.reportdesk.util.TimeText;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Operational subcommands: menu, export, reload, update, network, native forms and configuration. */
final class ReportOpsHandlers extends ReportsCommandSupport {

  ReportOpsHandlers(ReportsCommandSupport support) {

    super(support);
  }

  void menu(CommandSender sender) {

    if (!(sender instanceof Player player)) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    if (!plugin.config().gui().enabled()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.REPORT_GUI_DISABLED, Map.of()));

      return;
    }

    if (!plugin.config().gui().admin().enabled()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_GUI_DISABLED, Map.of()));

      return;
    }

    // Bedrock admin clients get the native queue form; Java admins keep the Inventory hub.
    if (plugin.bedrockForm().openAdminQueueForm(player, ReportFilter.unclosed())) {

      return;
    }

    // Java 1.21.6+ native dialog queue when enabled and supported (default off).
    if (plugin.nativeForm() != null
        && plugin.nativeForm().openAdminQueueForm(player, ReportFilter.unclosed(), 1)) {

      return;
    }

    plugin.gui().adminGui().openHub(player);
  }

  void export(CommandSender sender) {

    if (!allowAction(sender)) {

      return;
    }

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_STARTED, Map.of()));

    plugin
        .storage()
        .exportCsv(plugin.repository().snapshot())
        .whenComplete(
            (path, throwable) ->
                runOnMain(
                    () -> {
                      if (throwable != null) {

                        plugin.getLogger().warning("Export failed: " + throwable.getMessage());

                        sender.sendMessage(
                            plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_EXPORT_FAILED, Map.of()));

                        return;
                      }

                      String display;

                      try {

                        display = plugin.getDataFolder().toPath().relativize(path).toString();

                      } catch (IllegalArgumentException exception) {

                        display = path.getFileName().toString();
                      }

                      sender.sendMessage(
                          plugin
                              .messages()
                              .prefixed(MessageKeys.ADMIN_EXPORT_DONE, Map.of("file", display)));

                      plugin.audit("EXPORT", actor(sender), 0L, display);
                    }));
  }

  void reload(CommandSender sender) {

    if (!require(sender, "reportdesk.reload") || !allowAction(sender)) {

      return;
    }

    try {

      plugin.reloadAll();

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.ADMIN_RELOADED, Map.of()));

      plugin.audit("RELOAD", actor(sender), 0L, "");

    } catch (RuntimeException exception) {

      plugin.getLogger().warning("Reload failed: " + exception.getMessage());

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_RELOAD_FAILED, Map.of()));
    }
  }

  /**
   * Re-runs the startup update check on demand. The HTTP request runs on the update service's own
   * background thread; the reply is delivered back on the main thread because the sender may be a
   * player and the message is rendered in that player's language.
   */
  void checkUpdate(CommandSender sender) {

    if (!require(sender, "reportdesk.admin")) {

      return;
    }

    if (!plugin.config().updateCheck().active()) {

      sender.sendMessage(
          plugin
              .messagesFor(sender)
              .prefixed(
                  MessageKeys.UPDATE_CHECK_FAILED, Map.of("reason", "update-check.enabled=false")));

      return;
    }

    boolean started =
        plugin
            .updates()
            .checkAsync(
                outcome ->
                    plugin
                        .taskScheduler()
                        .mainTask(
                            () -> {
                              Messages messages = plugin.messagesFor(sender);

                              switch (outcome.status()) {
                                case OUTDATED ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_AVAILABLE,
                                            Map.of(
                                                "current", outcome.currentVersion(),
                                                "latest", String.valueOf(outcome.latestVersion()),
                                                "url", outcome.url())));

                                case UP_TO_DATE ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_UP_TO_DATE,
                                            Map.of("current", outcome.currentVersion())));

                                case FAILED ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_CHECK_FAILED,
                                            Map.of("reason", outcome.detail())));

                                default ->
                                    sender.sendMessage(
                                        messages.prefixed(
                                            MessageKeys.UPDATE_CHECKING,
                                            Map.of("current", outcome.currentVersion())));
                              }
                            }));

    if (!started) {

      sender.sendMessage(
          plugin
              .messagesFor(sender)
              .prefixed(
                  MessageKeys.UPDATE_CHECKING,
                  Map.of("current", plugin.updates().currentVersion())));
    }
  }

  void network(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.admin")) {

      return;
    }

    String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";

    switch (sub) {
      case "status", "info" -> networkStatus(sender);

      case "nodes" -> networkNodes(sender);

      case "find", "where" -> networkFind(sender, args);

      case "sync" -> networkSync(sender);

      default -> usage(sender, "/reports network [status|nodes|find <player>|sync]");
    }
  }

  /** /reports native [queue|view <id>|help] - Java 1.21.6+ native dialog workbench. */
  void nativeForms(CommandSender sender, String[] args) {

    if (!(sender instanceof Player player)) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_PLAYER_ONLY, Map.of()));

      return;
    }

    if (!require(player, "reportdesk.admin")) {

      return;
    }

    if (plugin.nativeForm() == null || !plugin.nativeForm().enabled()) {

      player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.disabled", Map.of()));

      return;
    }

    if (!plugin.nativeForm().supportsClient(player)) {

      player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));

      return;
    }

    String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "queue";

    switch (sub) {
      case "queue", "menu", "open" -> {
        int page = 1;
        if (args.length >= 3) {
          try {
            page = Math.max(1, Integer.parseInt(args[2]));
          } catch (NumberFormatException ignored) {
            page = 1;
          }
        }
        if (!plugin.nativeForm().openAdminQueueForm(player, ReportFilter.unclosed(), page)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "list" -> {
        if (!plugin.nativeForm().openAdminQueueForm(player, ReportFilter.all(), 1)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "view", "info", "detail" -> {
        if (args.length < 3) {
          usage(sender, "/reports native view <id>");
          return;
        }
        long id;
        try {
          id = Long.parseLong(args[2].trim());
        } catch (NumberFormatException ex) {
          player.sendMessage(
              plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));
          return;
        }
        if (id <= 0) {
          player.sendMessage(
              plugin.messagesFor(player).prefixed(MessageKeys.GENERAL_INVALID_ID, Map.of()));
          return;
        }
        if (!plugin.nativeForm().openAdminDetailForm(player, id)) {
          player.sendMessage(plugin.messagesFor(player).prefixed("nativeform.unavailable", Map.of()));
        }
      }

      case "help" ->
          player.sendMessage(
              plugin.messagesFor(player).component(MessageKeys.NATIVE_FORM_HELP_ADMIN, Map.of()));

      default -> usage(sender, "/reports native [queue|list|view <id>|help]");
    }
  }

  void networkStatus(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    PluginConfig.Network settings = plugin.network().settings();

    long now = System.currentTimeMillis();

    long last = plugin.network().lastSyncAt();

    String lastText =
        last <= 0L ? "-" : Math.max(0L, (now - last) / 1000L) + "s";

    String messagingText =
        plugin
            .messagesFor(sender)
            .plain(
                plugin.network().messagingConnected()
                    ? MessageKeys.GENERAL_ENABLED
                    : MessageKeys.GENERAL_DISABLED);

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_HEADER,
            Map.of(
                "node", plugin.network().localNodeId(),
                "proxy", settings.proxyServerName())));

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_LINE,
            Map.of(
                "dir", plugin.network().sharedDirectory().toString(),
                "interval", String.valueOf(settings.syncIntervalSeconds()),
                "messaging", messagingText)));

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_STATUS_COUNTS,
            Map.of(
                "nodes", String.valueOf(plugin.network().activeRemoteNodeCount()),
                "players", String.valueOf(plugin.network().remoteOnlineCount()),
                "notices", String.valueOf(plugin.network().pendingNoticeCount()),
                "last", lastText)));

    if (plugin.network().activeRemoteNodeCount() == 0) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_NO_NODES, Map.of()));
    }
  }

  void networkNodes(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    var nodes = plugin.network().activeRemoteNodes();

    if (nodes.isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_NO_NODES, Map.of()));

      return;
    }

    long now = System.currentTimeMillis();

    int max = plugin.config().reports().textPageSize();

    int shown = 0;

    for (var node : nodes) {

      if (shown >= max) {

        break;
      }

      long ago = Math.max(0L, (now - node.lastHeartbeatAt()) / 1000L);

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.NETWORK_NODE_LINE,
              Map.of(
                  "node", node.nodeId(),
                  "proxy", node.proxyServerName(),
                  "count", String.valueOf(node.onlineCount()),
                  "ago", String.valueOf(ago))));

      shown++;
    }
  }

  void networkFind(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports network find <player>");

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    String target = plugin.validator().normalizeName(args[2]);

    if (!plugin.validator().validatePlayerName(target).valid()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_player")));

      return;
    }

    plugin.auditActor(
        "NETWORK_FIND", sender instanceof Player ? sender.getName() : "console", 0L, target);

    if (plugin.network() != null && plugin.network().active()) {

      var remote = plugin.network().findRemoteOnline(target);

      if (remote != null) {

        sender.sendMessage(
            plugin.messagesFor(sender).prefixed(
                MessageKeys.NETWORK_FIND_FOUND,
                Map.of(
                    "player", remote.name(),
                    "server", remote.displayName(),
                    "proxy", remote.proxyServerName(),
                    "node", remote.nodeId())));

        return;
      }
    }

    Player local = Bukkit.getPlayerExact(target);

    if (local != null) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(
              MessageKeys.NETWORK_FIND_FOUND,
              Map.of(
                  "player", local.getName(),
                  "server", plugin.config().serverName(),
                  "proxy", plugin.config().network().proxyServerName(),
                  "node", plugin.network() != null ? plugin.network().localNodeId() : "-")));

      return;
    }

    sender.sendMessage(
        plugin.messagesFor(sender).prefixed(
            MessageKeys.NETWORK_FIND_NOT_FOUND, Map.of("player", target)));
  }

  void networkSync(CommandSender sender) {

    if (plugin.network() == null || !plugin.network().active()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_DISABLED, Map.of()));

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    plugin.network().requestPoll();

    plugin.auditActor(
        "NETWORK_SYNC", sender instanceof Player ? sender.getName() : "console", 0L, "manual");

    sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.NETWORK_SYNC_QUEUED, Map.of()));
  }

  void config(CommandSender sender, String[] args) {

    if (!require(sender, "reportdesk.config")) {

      return;
    }

    if (args.length < 2) {

      usage(sender, "/reports config <list|get|set|reset|restore> [key|backup] [value...]");

      return;
    }

    switch (args[1].toLowerCase(Locale.ROOT)) {
      case "list" -> configList(sender, args);

      case "get", "info" -> configGet(sender, args);

      case "set" -> configSet(sender, args, false);

      case "reset" -> configSet(sender, args, true);

      case "restore" -> configRestore(sender, args);

      default ->
          usage(sender, "/reports config <list|get|set|reset|restore> [key|backup] [value...]");
    }
  }

  /**
   * {@code /reports config restore [latest|编号] [confirm]} — restores config.yml from a backup
   * (roadmap R2). Without a token the newest-first backup list is shown; without {@code confirm}
   * the destructive step stops with a confirmation prompt. A successful restore backs up the
   * current config, writes the backup atomically on the storage executor and then reloads the
   * plugin; the action is audited asynchronously.
   */
  void configRestore(CommandSender sender, String[] args) {

    if (args.length < 3) {

      configRestoreList(sender);

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    String token = args[2];

    boolean confirmed = args.length >= 4 && args[3].equalsIgnoreCase("confirm");

    plugin
        .configEditor()
        .restore(token, confirmed)
        .whenComplete(
            (result, error) ->
                runOnMain(
                    () -> {
                      if (error != null || result == null) {

                        sender.sendMessage(
                            plugin
                                .messagesFor(sender)
                                .prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      sendRestoreResult(sender, result, token);

                      if (result.ok()) {

                        plugin.audit(
                            "CONFIG_RESTORE", actor(sender), 0L, result.newValue());
                      }
                    }));
  }

  /** Lists available config backups, newest first, with their restore index. */
  void configRestoreList(CommandSender sender) {

    plugin
        .storage()
        .listConfigBackups()
        .whenComplete(
            (backups, error) ->
                runOnMain(
                    () -> {
                      Messages messages = plugin.messagesFor(sender);

                      if (error != null || backups == null) {

                        sender.sendMessage(
                            messages.prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                        return;
                      }

                      if (backups.isEmpty()) {

                        sender.sendMessage(
                            messages.prefixed(MessageKeys.CONFIG_BACKUPS_EMPTY, Map.of()));

                        return;
                      }

                      sender.sendMessage(
                          messages
                              .prefixed(
                                  MessageKeys.CONFIG_BACKUPS_HEADER,
                                  Map.of("count", String.valueOf(backups.size()))));

                      for (int index = 0; index < backups.size(); index++) {

                        sender.sendMessage(
                            messages
                                .prefixed(
                                    MessageKeys.CONFIG_BACKUPS_LINE,
                                    Map.of(
                                        "index", String.valueOf(index + 1),
                                        "file", backups.get(index))));
                      }
                    }));
  }

  void sendRestoreResult(
      CommandSender sender, ConfigEditService.Result result, String token) {

    Messages messages = plugin.messagesFor(sender);

    switch (result.status()) {
      case OK ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_RESTORED, Map.of("file", result.newValue())));

      case CONFIRM_REQUIRED ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_RESTORE_CONFIRM, Map.of("file", result.reason())));

      case BACKUP_NOT_FOUND ->
          sender.sendMessage(
              messages.prefixed(
                  MessageKeys.CONFIG_BACKUP_NOT_FOUND, Map.of("file", token)));

      case LOADING ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LOADING, Map.of()));

      case WRITE_FAILED ->
          sender.sendMessage(
              plugin
                  .messagesFor(sender)
                  .prefixed(MessageKeys.CONFIG_WRITE_FAILED, Map.of("reason", result.reason())));

      default ->
          sender.sendMessage(
              plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));
    }
  }

  void configList(CommandSender sender, String[] args) {

    String query = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "";

    int pageNumber = 1;

    if (args.length >= 4) {

      Integer parsed = parseInteger(args[3]);

      if (parsed == null || parsed <= 0) {

        sender.sendMessage(
            plugin
                .messages()
                .prefixed(MessageKeys.GENERAL_INVALID_INPUT, Map.of("reason", "invalid_page")));

        return;
      }

      pageNumber = parsed;
    }

    List<ConfigKey> keys = new ArrayList<>();

    for (ConfigKey key : ConfigKeys.all()) {

      if (query.isEmpty() || key.path().contains(query)) {

        keys.add(key);
      }
    }

    Page<ConfigKey> page = Page.of(keys, pageNumber, plugin.config().reports().textPageSize());

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_LIST_HEADER,
                Map.of(
                    "count", String.valueOf(keys.size()),
                    "page", String.valueOf(page.page()),
                    "pages", String.valueOf(page.totalPages()))));

    if (page.items().isEmpty()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LIST_EMPTY, Map.of()));

      return;
    }

    for (ConfigKey key : page.items()) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.CONFIG_LIST_LINE,
                  Map.of(
                      "key", key.path(),
                      "value", key.display(key.current(plugin.config())))));
    }

    if (page.totalPages() > 1) {

      sender.sendMessage(
          plugin
              .messages()
              .prefixed(
                  MessageKeys.GENERAL_PAGE,
                  Map.of(
                      "page", String.valueOf(page.page()),
                      "pages", String.valueOf(page.totalPages()))));
    }
  }

  void configGet(CommandSender sender, String[] args) {

    if (args.length < 3) {

      usage(sender, "/reports config get <key>");

      return;
    }

    Optional<ConfigKey> found = ConfigKeys.find(args[2]);

    if (found.isEmpty()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", args[2])));

      return;
    }

    ConfigKey key = found.get();

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_GET,
                Map.of(
                    "key", key.path(),
                    "value", key.display(key.current(plugin.config())),
                    "type", configType(key))));

    sender.sendMessage(
        plugin
            .messages()
            .prefixed(
                MessageKeys.CONFIG_DEFAULT,
                Map.of("default", key.display(key.current(plugin.configEditor().defaults())))));

    if (key.restartRequired()) {

      sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_RESTART, Map.of()));
    }
  }

  void configSet(CommandSender sender, String[] args, boolean reset) {

    if (args.length < 3) {

      usage(sender, reset ? "/reports config reset <key>" : "/reports config set <key> <value...>");

      return;
    }

    Optional<ConfigKey> found = ConfigKeys.find(args[2]);

    if (found.isEmpty()) {

      sender.sendMessage(
          plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", args[2])));

      return;
    }

    ConfigKey key = found.get();

    if (!reset && args.length < 4) {

      usage(sender, "/reports config set " + key.path() + " <value>");

      return;
    }

    if (!allowAction(sender)) {

      return;
    }

    CompletableFuture<ConfigEditService.Result> pending =
        reset ? plugin.configEditor().reset(key) : plugin.configEditor().set(key, join(args, 3));

    pending.whenComplete(
        (result, error) ->
            runOnMain(
                () -> {
                  if (error != null || result == null) {

                    plugin
                        .getLogger()
                        .warning(
                            "Config edit failed: "
                                + (error == null ? "no result" : error.getMessage()));

                    sender.sendMessage(
                        plugin.messagesFor(sender).prefixed(MessageKeys.GENERAL_UNKNOWN_ERROR, Map.of()));

                    return;
                  }

                  sendConfigResult(sender, result, reset);

                  if (result.ok()) {

                    plugin.audit(
                        reset ? "CONFIG_RESET" : "CONFIG_SET",
                        actor(sender),
                        0L,
                        result.key() + "=" + result.newValue());
                  }
                }));
  }

  void sendConfigResult(
      CommandSender sender, ConfigEditService.Result result, boolean reset) {

    switch (result.status()) {
      case OK -> {
        sender.sendMessage(
            plugin
                .messages()
                .prefixed(
                    reset ? MessageKeys.CONFIG_RESET : MessageKeys.CONFIG_APPLIED,
                    Map.of(
                        "key", result.key(),
                        "old", result.oldValue(),
                        "new", result.newValue(),
                        "value", result.newValue())));

        if (result.restartRequired()) {

          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_RESTART, Map.of()));
        }
      }

      case DISABLED ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_DISABLED, Map.of()));

      case LOADING ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_LOADING, Map.of()));

      case BUSY ->
          sender.sendMessage(plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_BUSY, Map.of()));

      case UNKNOWN ->
          sender.sendMessage(
              plugin.messagesFor(sender).prefixed(MessageKeys.CONFIG_UNKNOWN, Map.of("key", result.key())));

      case INVALID, REJECTED ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.CONFIG_REJECTED, Map.of("reason", result.reason())));

      case WRITE_FAILED ->
          sender.sendMessage(
              plugin
                  .messages()
                  .prefixed(MessageKeys.CONFIG_WRITE_FAILED, Map.of("reason", result.reason())));
    }
  }

  static String configType(ConfigKey key) {

    return switch (key.kind()) {
      case BOOLEAN -> "boolean";

      case INTEGER -> "integer";

      case LONG -> "long";

      case STRING -> "string";

      case CHOICE -> "choice: " + String.join("/", key.suggestions());
    };
  }
}
