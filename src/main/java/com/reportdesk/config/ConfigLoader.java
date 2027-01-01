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

package com.reportdesk.config;

import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.web.WebAccessTier;
import com.reportdesk.web.WebAgentConfig;
import com.reportdesk.web.WebApiConfig;
import com.reportdesk.web.WebApiConfig.WebAccount;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Reads and validates config.yml. Invalid values never crash the plugin: they are clamped to a safe
 * range (or replaced with the default) and reported through the warning consumer.
 */
public final class ConfigLoader {

  public static final int DEFAULT_TEXT_PAGE_SIZE = 10;

  public static final int DEFAULT_GUI_PAGE_SIZE = 28;

  public static final int DEFAULT_DETAIL_MIN = 2;

  public static final int DEFAULT_DETAIL_MAX = 200;

  public static final int DEFAULT_NOTE_MAX = 500;

  public static final int DEFAULT_MAX_NOTES = 20;

  public static final String DEFAULT_PLAYER_PATTERN = "^[A-Za-z0-9_]{3,16}$";

  private static final int MISSING = Integer.MIN_VALUE;

  private final Consumer<String> warning;

  public ConfigLoader(Consumer<String> warning) {

    this.warning = warning == null ? ignored -> {} : warning;
  }

  public PluginConfig load(ConfigSource root) {

    if (root == null) {

      root = new MapConfigSource(java.util.Map.of());

      warn("config.yml is empty; using all defaults");
    }

    ConfigSource storage = root.section("storage");

    ConfigSource limits = root.section("limits");

    ConfigSource reports = root.section("reports");

    ConfigSource priority = reports.section("priority");

    ConfigSource slaHours = priority.section("sla-hours");

    ConfigSource replies = reports.section("replies");

    ConfigSource chatReport = reports.section("chat-report");

    ConfigSource gui = root.section("gui");

    ConfigSource notifications = root.section("notifications");

    ConfigSource staff = notifications.section("staff");

    ConfigSource reporter = notifications.section("reporter");

    ConfigSource watchlist = notifications.section("watchlist");

    ConfigSource webhook = notifications.section("webhook");

    ConfigSource sla = notifications.section("sla");

    ConfigSource evidence = root.section("evidence");

    ConfigSource capture = evidence.section("capture");

    ConfigSource blockBreak = evidence.section("block-break");

    ConfigSource movement = evidence.section("movement");

    ConfigSource autoDetect = evidence.section("auto-detect");

    ConfigSource punishments = root.section("punishments");

    ConfigSource audit = root.section("audit");

    ConfigSource configEditor = root.section("config-editor");

    ConfigSource security = root.section("security");

    ConfigSource bedrockForms = root.section("bedrock-forms");

    ConfigSource webApi = root.section("web-api");

    ConfigSource metrics = root.section("metrics");

    ConfigSource updateCheck = root.section("update-check");

    ConfigSource network = root.section("network");

    ConfigSource nativeForms = root.section("native-forms");

    ConfigSource smartRoot = root.section("smart-priority");

    ConfigSource smartWeights = smartRoot.section("weights");

    ConfigSource smartThresholds = smartRoot.section("thresholds");

    int smartUrgent = integer(smartThresholds, "urgent-score", 90, 0, 100);

    int smartHigh = Math.min(integer(smartThresholds, "high-score", 70, 0, 100), smartUrgent);

    int smartGarbage = Math.min(integer(smartThresholds, "garbage-score", 30, 0, 100), smartHigh);

    PluginConfig.SmartPriority smartSettings =
        new PluginConfig.SmartPriority(
            bool(smartRoot, "enabled", false),
            integer(smartWeights, "reporter-credibility", 30, 0, 100),
            integer(smartWeights, "target-history", 20, 0, 100),
            integer(smartWeights, "detail-quality", 25, 0, 100),
            integer(smartWeights, "chat-evidence", 10, 0, 100),
            integer(smartWeights, "category-severity", 15, 0, 100),
            smartUrgent,
            smartHigh,
            smartGarbage,
            parseSmartGarbageAction(string(smartRoot, "garbage-action", "flag")),
            integer(security, "detail-min-length", 2, 0, 10_000),
            integer(security, "detail-max-length", 200, 1, 100_000),
            integer(chatReport, "max-selected", 5, 1, 100));

    List<ReportCategory> categories = readCategories(reports);

    String defaultCategory = readDefaultCategory(reports, categories);

    PluginConfig.Storage storageSettings =
        new PluginConfig.Storage(
            readDirectory(storage, "directory", "data"),
            bool(storage, "backup-on-save", true),
            integer(storage, "max-backups", 5, 0, 100),
            integer(storage, "backup-interval-minutes", 60, 0, 10080),
            integer(storage, "shutdown-timeout-seconds", 5, 1, 60),
            integer(storage, "compact-after-entries", 50, 1, 100_000),
            integer(storage, "compact-interval-minutes", 360, 0, 100_800),
            parseWalFsyncMode(string(storage, "wal-fsync-mode", "always")),
            integer(storage, "wal-fsync-interval-millis", 1000, 0, 600_000));

    PluginConfig.Limits limitSettings =
        new PluginConfig.Limits(
            integer(limits, "command-cooldown-millis", 1000, 0, 60_000),
            integer(limits, "cooldown-seconds", 60, 0, 604_800),
            integer(limits, "daily-limit", 10, 0, 10_000),
            integer(limits, "same-target-interval-seconds", 300, 0, 2_592_000),
            integer(limits, "duplicate-window-seconds", 600, 0, 2_592_000),
            integer(limits, "max-open-per-target", 3, 0, 1_000),
            integer(limits, "min-account-age-minutes", 0, 0, 525_600),
            bool(limits, "block-self-report", true),
            bool(limits, "allow-offline-target", true),
            bool(limits, "require-target-online", false),
            string(limits, "bypass-permission", "reportdesk.bypass.limits"));

    int detailMin = integer(security, "detail-min-length", DEFAULT_DETAIL_MIN, 0, 1_000);

    int detailMax = integer(security, "detail-max-length", DEFAULT_DETAIL_MAX, 1, 2_000);

    if (detailMax < detailMin) {

      warn(
          "security.detail-max-length ("
              + detailMax
              + ") is lower than detail-min-length ("
              + detailMin
              + "); raising it to "
              + detailMin);

      detailMax = detailMin;
    }

    int noteMax = integer(security, "note-max-length", DEFAULT_NOTE_MAX, 1, 4_000);

    String playerPattern = string(security, "player-name-pattern", DEFAULT_PLAYER_PATTERN);

    if (!validPattern(playerPattern)) {

      warn("security.player-name-pattern is not a valid regex; using default");

      playerPattern = DEFAULT_PLAYER_PATTERN;
    }

    PluginConfig.Security securitySettings =
        new PluginConfig.Security(
            integer(security, "admin-cooldown-millis", 300, 0, 60_000),
            integer(security, "pending-timeout-seconds", 120, 10, 3_600),
            detailMin,
            detailMax,
            noteMax,
            integer(security, "max-notes-per-report", DEFAULT_MAX_NOTES, 1, 200),
            bool(security, "detail-required", false),
            bool(security, "allow-color-codes", false),
            playerPattern,
            list(security, "blocked-words", List.of()),
            bool(security, "ip-hash-enabled", false),
            string(security, "ip-hash-salt", ""));

    PluginConfig.Reports reportSettings =
        new PluginConfig.Reports(
            integer(reports, "text-page-size", DEFAULT_TEXT_PAGE_SIZE, 1, 100),
            integer(reports, "gui-page-size", DEFAULT_GUI_PAGE_SIZE, 1, DEFAULT_GUI_PAGE_SIZE),
            bool(reports, "auto-close-enabled", true),
            integer(reports, "auto-close-days", 14, 1, 3_650),
            integer(reports, "retention-days", 90, 0, 36_500),
            integer(reports, "maintenance-interval-minutes", 30, 1, 1_440),
            integer(reports, "stats-top-targets", 3, 1, 20),
            integer(reports, "staff-stats-top", 5, 1, 20),
            defaultCategory,
            new PluginConfig.Priority(
                bool(priority, "enabled", true),
                integer(priority, "repeat-offender-threshold", 3, 0, 1_000),
                readPriority(priority, "repeat-offender-level", ReportPriority.HIGH),
                integer(priority, "overdue-check-minutes", 15, 1, 1_440),
                bool(priority, "overdue-alert-enabled", true),
                integer(slaHours, "urgent", 2, 0, 8_760),
                integer(slaHours, "high", 6, 0, 8_760),
                integer(slaHours, "normal", 24, 0, 8_760),
                integer(slaHours, "low", 72, 0, 8_760)),
            new PluginConfig.Replies(
                bool(replies, "enabled", true),
                bool(replies, "allow-player-replies", true),
                integer(replies, "max-length", 300, 16, 2_000),
                integer(replies, "max-per-report", 50, 1, 500),
                bool(replies, "notify", true)),
            readChatReport(chatReport, categories),
            integer(reports, "bulk-max", 50, 1, 1000),
            integer(reports, "stats-trend-days", 7, 1, 90));

    ConfigSource guiSounds = gui.section("sounds");

    ConfigSource guiAdmin = gui.section("admin");

    PluginConfig.Admin adminGuiSettings =
        new PluginConfig.Admin(
            bool(guiAdmin, "enabled", true), bool(guiAdmin, "confirm-destructive", true));

    PluginConfig.Gui guiSettings =
        new PluginConfig.Gui(
            bool(gui, "enabled", true),
            bool(gui, "fill-empty-slots", true),
            bool(gui, "close-on-action", false),
            bool(guiSounds, "enabled", true),
            string(guiSounds, "click", "ui.button.click"),
            string(guiSounds, "success", "entity.player.levelup"),
            string(guiSounds, "error", "entity.villager.no"),
            adminGuiSettings,
            string(gui, "frame-border-material", "LIGHT_BLUE_STAINED_GLASS_PANE"),
            string(gui, "frame-panel-material", "LIGHT_GRAY_STAINED_GLASS_PANE"),
            string(gui, "frame-corner-material", "WHITE_STAINED_GLASS_PANE"),
            // Optional enhancement (roadmap R3): off by default; no listener registered when off.
            bool(gui.section("report-entry-head"), "enabled", false));

    String webhookUrl = string(webhook, "url", "");

    boolean webhookEnabled = bool(webhook, "enabled", false);

    if (webhookEnabled && !isHttpUrl(webhookUrl)) {

      warn(
          "notifications.webhook.enabled=true but url is not a valid http(s) URL; webhook"
              + " disabled");

      webhookEnabled = false;
    }

    PluginConfig.Webhook webhookSettings =
        new PluginConfig.Webhook(
            webhookEnabled,
            webhookUrl,
            integer(webhook, "timeout-seconds", 5, 1, 30),
            string(webhook, "username", "ReportDesk"),
            string(webhook, "avatar-url", ""),
            bool(webhook, "events.created", true),
            bool(webhook, "events.claimed", true),
            bool(webhook, "events.closed", true),
            integer(webhook, "retry-count", 2, 0, 5),
            integer(webhook, "retry-base-seconds", 5, 1, 300),
            bool(webhook, "failure-alert-enabled", true),
            string(webhook, "secondary-url", ""),
            bool(webhook, "sla-events-enabled", true));

    PluginConfig.Notifications notificationSettings =
        new PluginConfig.Notifications(
            bool(staff, "enabled", true),
            string(staff, "permission", "reportdesk.notify"),
            bool(staff, "sound-enabled", true),
            string(staff, "sound", "block.note_block.pling"),
            bool(reporter, "enabled", true),
            bool(reporter, "queue-offline", true),
            integer(reporter, "max-queued", 20, 1, 500),
            integer(reporter, "queue-retention-days", 30, 0, 3_650),
            bool(reporter, "notify-target-on-close", true),
            bool(watchlist, "enabled", true),
            integer(watchlist, "max-targets", 20, 1, 200),
            bool(watchlist, "notify-on-report", true),
            bool(notifications, "broadcast.enabled", false),
            webhookSettings,
            new PluginConfig.Sla(
                bool(sla, "weekly-enabled", false),
                integer(sla, "interval-hours", 168, 6, 8_760)),
            bool(notifications, "assign-notify-enabled", true));

    PluginConfig.Evidence evidenceSettings =
        new PluginConfig.Evidence(
            bool(evidence, "enabled", false),
            bool(evidence, "capture-on-report", true),
            integer(evidence, "retention-days", 30, 0, 36_500),
            integer(evidence, "chat-log-size", 20, 1, 500),
            integer(evidence, "chat-max-length", 256, 16, 2_000),
            bool(capture, "location", true),
            bool(capture, "game-mode", true),
            bool(capture, "health", true),
            bool(capture, "inventory", true),
            integer(capture, "inventory-max-items", 41, 0, 41),
            integer(capture, "display-name-max-length", 80, 8, 500),
            bool(capture, "chat-log", true),
            bool(capture, "ping", true),
            new PluginConfig.BlockBreak(
                bool(blockBreak, "enabled", false),
                integer(blockBreak, "max-per-player", 100, 1, 100_000)),
            new PluginConfig.Movement(
                bool(movement, "enabled", false),
                integer(movement, "min-interval-ticks", 20, 1, 200),
                integer(movement, "max-samples", 60, 1, 1_000),
                bool(movement.section("extra-fields"), "enabled", false)),
            new PluginConfig.AutoDetect(
                bool(autoDetect, "enabled", false),
                integer(autoDetect, "check-interval-seconds", 5, 1, 300),
                integer(autoDetect, "window-seconds", 10, 1, 600),
                integer(autoDetect, "block-break-threshold", 40, 1, 100_000),
                integer(autoDetect, "cooldown-seconds", 300, 0, 86_400),
                bool(autoDetect, "create-report", true),
                bool(autoDetect, "notify-staff", true),
                bool(autoDetect, "chat-spam-enabled", false),
                integer(autoDetect, "chat-spam-threshold", 60, 2, 1_000)));

    PluginConfig.Punishments punishmentSettings =
        new PluginConfig.Punishments(
            bool(punishments, "enabled", false),
            list(punishments, "resolved-commands", List.of()),
            list(punishments, "rejected-commands", List.of()));

    ConfigSource postProcess = root.section("post-process");

    PluginConfig.PostProcess postProcessSettings =
        new PluginConfig.PostProcess(
            bool(postProcess, "enabled", false),
            list(postProcess, "punishment-commands", List.of()),
            list(postProcess, "reward-commands", List.of()),
            integer(postProcess, "max-per-command", PluginConfig.PostProcess.MAX_PER_COMMAND_DEFAULT, 1, 2000));

    PluginConfig.Audit auditSettings =
        new PluginConfig.Audit(
            bool(audit, "enabled", true),
            bool(audit, "staff-enabled", true),
            bool(audit, "player-enabled", true),
            bool(audit, "system-enabled", true),
            bool(audit, "log-views", true),
            bool(audit, "log-rejected", true),
            integer(audit, "detail-max-chars", 300, 20, 2_000),
            integer(audit, "retention-days", 180, 0, 36_500),
            integer(audit, "player-retention-days", 90, 0, 36_500),
            integer(audit, "page-size", DEFAULT_TEXT_PAGE_SIZE, 1, 100),
            integer(audit, "max-size-mb", 0, 0, 10_240));

    PluginConfig.ConfigEditor editorSettings =
        new PluginConfig.ConfigEditor(
            bool(configEditor, "enabled", true),
            bool(configEditor, "backup-on-save", true),
            integer(configEditor, "max-backups", 5, 0, 50),
            integer(configEditor, "max-value-length", 256, 1, 4_096));

    // Bedrock Forms enhancement layer: disabled by default. When enabled, the
    // plugin routes Bedrock clients (via Geyser + Floodgate) to the native
    // Cumulus form stack instead of the Java Inventory GUI.
    PluginConfig.BedrockForms bedrockFormsSettings =
        new PluginConfig.BedrockForms(bool(bedrockForms, "enabled", false));

    String language = string(root, "language", "zh_CN");

    if (!language.matches("[A-Za-z0-9_-]+")) {

      warn("language '" + language + "' is invalid; using zh_CN");

      language = "zh_CN";
    }

    String serverName = string(root, "server-name", "A Minecraft Server");

    if (serverName.isBlank()) {

      serverName = "A Minecraft Server";
    }

    // Per-player language detection (enhancement, enabled by default but safe to turn off;
    // when a player's client language is unsupported it falls back to the default above).
    // Note: this is a separate top-level key from the scalar "language" default-language value.
    ConfigSource languageDetection = root.section("language-detection");

    PluginConfig.Language languageSettings =
        new PluginConfig.Language(
            bool(languageDetection, "per-player-enabled", true),
            bool(languageDetection, "detect-java", true));

    WebApiConfig webApiSettings = readWebApi(webApi);

    // bStats telemetry: on by default (bStats convention), but idle until a real plugin id is
    // configured. A negative id is clamped to 0 so a typo can never turn into an invalid request.
    // health-cache-ttl-seconds bounds the /reports metrics aggregation cache; 0 disables caching.
    PluginConfig.Metrics metricsSettings =
        new PluginConfig.Metrics(
            bool(metrics, "enabled", true),
            integer(metrics, "service-id", 0, 0, 1_000_000),
            integer(
                metrics,
                "health-cache-ttl-seconds",
                PluginConfig.Metrics.DEFAULT_HEALTH_CACHE_TTL_SECONDS,
                0,
                86_400));

    PluginConfig.UpdateCheck updateCheckSettings = readUpdateCheck(updateCheck);

    return new PluginConfig(
        serverName,
        language,
        storageSettings,
        limitSettings,
        reportSettings,
        guiSettings,
        notificationSettings,
        evidenceSettings,
        punishmentSettings,
        auditSettings,
        editorSettings,
        securitySettings,
        categories,
        defaultCategory,
        smartSettings,
        bedrockFormsSettings,
        languageSettings,
        postProcessSettings,
        webApiSettings,
        metricsSettings,
        updateCheckSettings,
        readNetwork(network, serverName),
        readNativeForms(nativeForms));
  }

  /**
   * Reads the optional Java 1.21.6+ native dialog form settings. Disabled by default; every numeric
   * threshold is clamped to a safe range (with a warning on out-of-range values).
   */
  private PluginConfig.NativeForms readNativeForms(ConfigSource section) {
    return new PluginConfig.NativeForms(
        bool(section, "enabled", false),
        integer(section, "callback-lifetime-minutes", 15, 1, 120),
        integer(section, "callback-max-uses", 8, 1, 64),
        integer(section, "submit-cooldown-millis", 1500, 200, 10_000),
        integer(section, "min-client-protocol", 771, 1, 5_000),
        integer(section, "text-input-width", 320, 100, 1_024),
        integer(section, "input-max-chars", 256, 16, 1_024),
        bool(section, "multiline-detail", true),
        integer(section, "detail-max-lines", 4, 1, 32),
        integer(section, "detail-height", 72, 32, 512),
        integer(section, "body-max-chars", 600, 100, 2_000),
        integer(section, "menu-columns", 2, 1, 6),
        integer(section, "list-page-size", 8, 1, 24));
  }

  /**
   * Reads the optional cross-server (群组服) section. Fail-closed rules: a missing or too-short
   * shared secret disables the whole layer even when {@code network.enabled=true}, and invalid
   * identifiers or traversal directories fall back to safe defaults with a warning so the online
   * editor rejects bad values.
   */
  private PluginConfig.Network readNetwork(ConfigSource section, String serverName) {
    boolean enabled = bool(section, "enabled", false);

    String defaultNodeId = sanitizeNodeId(serverName);
    String nodeRaw = string(section, "node-id", "").trim();
    String nodeId = defaultNodeId;
    if (!nodeRaw.isEmpty()) {
      if (nodeRaw.matches("^[A-Za-z0-9_-]{1,32}$")) {
        nodeId = nodeRaw;
      } else {
        warn("network.node-id='" + nodeRaw + "' is invalid; using " + defaultNodeId);
      }
    }

    String defaultProxyName = sanitizeProxyServerName(serverName, nodeId);
    String proxyRaw = string(section, "proxy-server-name", "").trim();
    String proxyServerName = defaultProxyName;
    if (!proxyRaw.isEmpty()) {
      if (proxyRaw.matches("^[A-Za-z0-9_.-]{1,64}$")) {
        proxyServerName = proxyRaw;
      } else {
        warn(
            "network.proxy-server-name='"
                + proxyRaw
                + "' is invalid; using "
                + defaultProxyName);
      }
    }

    String secret = string(section, "secret", "");
    if (enabled && (secret.length() < 16 || secret.length() > 256)) {
      warn("network.secret must be 16..256 characters when network.enabled=true; network stays disabled");
      enabled = false;
    }

    String sharedDirectory =
        string(section, "shared-directory", PluginConfig.Network.DEFAULT_SHARED_DIRECTORY).trim();
    if (sharedDirectory.isEmpty()
        || sharedDirectory.replace('\\', '/').contains("..")) {
      warn("network.shared-directory is blank or contains '..'; using "
          + PluginConfig.Network.DEFAULT_SHARED_DIRECTORY);
      sharedDirectory = PluginConfig.Network.DEFAULT_SHARED_DIRECTORY;
    }

    String routingRaw =
        string(section, "punish-routing", PluginConfig.Network.PUNISH_LOCAL)
            .trim()
            .toLowerCase(Locale.ROOT);
    String punishRouting =
        switch (routingRaw) {
          case PluginConfig.Network.PUNISH_TARGET_SERVER -> PluginConfig.Network.PUNISH_TARGET_SERVER;
          case PluginConfig.Network.PUNISH_ALL -> PluginConfig.Network.PUNISH_ALL;
          case PluginConfig.Network.PUNISH_LOCAL -> PluginConfig.Network.PUNISH_LOCAL;
          default -> {
            warn("network.punish-routing='" + routingRaw + "' is invalid; using local");
            yield PluginConfig.Network.PUNISH_LOCAL;
          }
        };

    String maintenanceRaw = string(section, "maintenance-node", "").trim();
    String maintenanceNode = "";
    if (!maintenanceRaw.isEmpty()) {
      if (maintenanceRaw.matches("^[A-Za-z0-9_-]{1,32}$")) {
        maintenanceNode = maintenanceRaw;
      } else {
        warn("network.maintenance-node='" + maintenanceRaw + "' is invalid; using all nodes");
      }
    }

    int syncInterval = integer(section, "sync-interval-seconds", 5, 1, 300);
    int heartbeatInterval = integer(section, "heartbeat-interval-seconds", 15, 5, 600);
    int nodeOffline = integer(section, "node-offline-seconds", 60, 15, 3600);
    int clockSkew = integer(section, "clock-skew-seconds", 120, 10, 3600);
    boolean onlineCheck = bool(section, "cross-server-online-check", true);
    boolean staffNotifications = bool(section, "staff-notifications", true);
    boolean playerNotices = bool(section, "player-notices", true);
    boolean crossTp = bool(section, "cross-server-teleport", true);
    int tpTimeout = integer(section, "teleport-timeout-seconds", 60, 5, 600);
    int punishRetention = integer(section, "punish-retention-seconds", 120, 10, 3600);
    boolean messaging = bool(section, "plugin-messaging", true);
    boolean syncEvidence = bool(section, "sync-evidence", true);
    int compactAfter = integer(section, "compact-after-events", 500, 50, 100000);
    int maxJournalMb = integer(section, "max-journal-size-mb", 16, 2, 1024);
    long tombstoneHours = integer(section, "tombstone-retention-hours", 168, 1, 8760);
    long noticeHours = integer(section, "notice-retention-hours", 24, 1, 720);
    int maxDedup = integer(section, "max-dedup-entries", 20000, 1000, 200000);

    return new PluginConfig.Network(
        enabled,
        nodeId,
        proxyServerName,
        secret,
        sharedDirectory,
        syncInterval,
        heartbeatInterval,
        nodeOffline,
        clockSkew,
        onlineCheck,
        staffNotifications,
        playerNotices,
        punishRouting,
        crossTp,
        tpTimeout,
        punishRetention,
        messaging,
        syncEvidence,
        maintenanceNode,
        compactAfter,
        maxJournalMb,
        tombstoneHours,
        noticeHours,
        maxDedup);
  }

  private static String sanitizeNodeId(String serverName) {
    String base = serverName == null ? "" : serverName.toLowerCase(Locale.ROOT);
    String cleaned = base.replaceAll("[^a-z0-9_-]+", "-").replaceAll("^[-_]+|[-_]+$", "");
    if (cleaned.isEmpty()) {
      return "node-1";
    }
    return cleaned.length() > 32 ? cleaned.substring(0, 32) : cleaned;
  }

  private static String sanitizeProxyServerName(String serverName, String fallback) {
    String cleaned =
        (serverName == null ? "" : serverName.trim()).replaceAll("[^A-Za-z0-9_.-]+", "_");
    if (cleaned.isEmpty()) {
      return fallback;
    }
    return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
  }

  /**
   * Reads the startup update-check section. An endpoint that is not an absolute {@code http(s)}
   * URL is rejected (the check then stays disabled) instead of being handed to the HTTP client,
   * so a typo can never turn into a request to an unintended scheme.
   */
  private PluginConfig.UpdateCheck readUpdateCheck(ConfigSource section) {
    boolean enabled = bool(section, "enabled", true);

    int timeout =
        integer(
            section,
            "timeout-seconds",
            PluginConfig.UpdateCheck.DEFAULT_TIMEOUT_SECONDS,
            1,
            60);

    boolean notifyAdmins = bool(section, "notify-admins", true);

    String endpoint =
        string(section, "endpoint", PluginConfig.UpdateCheck.DEFAULT_ENDPOINT).trim();

    if (endpoint.isEmpty()) {
      return new PluginConfig.UpdateCheck(enabled, "", timeout, notifyAdmins);
    }

    if (!validHttpEndpoint(endpoint)) {
      warn(
          "update-check.endpoint '"
              + endpoint
              + "' is not an absolute http(s) URL; the update check stays disabled");
      return new PluginConfig.UpdateCheck(false, "", timeout, notifyAdmins);
    }

    return new PluginConfig.UpdateCheck(enabled, endpoint, timeout, notifyAdmins);
  }

  private boolean validHttpEndpoint(String value) {
    try {
      java.net.URI uri = java.net.URI.create(value);

      String scheme = uri.getScheme();

      if (scheme == null || uri.getHost() == null || uri.getHost().isBlank()) {
        return false;
      }

      String normalized = scheme.toLowerCase(Locale.ROOT);

      return normalized.equals("http") || normalized.equals("https");

    } catch (IllegalArgumentException exception) {
      return false;
    }
  }

  /**
   * Reads the browser console section. The listener binds to loopback unless an operator
   * explicitly changes {@code bind}; an empty account list makes the server generate one random
   * bootstrap password at startup and print it exactly once to the console.
   */
  private WebApiConfig readWebApi(ConfigSource section) {
    boolean enabled = bool(section, "enabled", true);

    String bind = string(section, "bind", "127.0.0.1").trim();

    if (bind.isEmpty()) {
      bind = "127.0.0.1";
    }

    if (!validBindAddress(bind)) {
      warn("web-api.bind '" + bind + "' is not a valid IP address; using 127.0.0.1");
      bind = "127.0.0.1";
    }

    int port = integer(section, "port", 8888, 1, 65_535);

    List<WebAccount> accounts = new ArrayList<>();
    ConfigSource accountsRoot = section.section("accounts");

    for (String username : accountsRoot.keys("")) {
      if (!accountsRoot.isSection(username)) {
        warn("web-api.accounts." + username + " is not a section; skipped");
        continue;
      }

      ConfigSource account = accountsRoot.section(username);
      String hash = string(account, "password-sha256", "").trim().toLowerCase(Locale.ROOT);
      Set<String> permissions = new LinkedHashSet<>(list(account, "permissions", List.of()));
      String rawTier = string(account, "tier", "").trim();
      WebAccessTier tier = rawTier.isEmpty() ? null : WebAccessTier.from(rawTier);
      if (!rawTier.isEmpty() && tier == null) {
        warn(
            "web-api.accounts."
                + username
                + ".tier '"
                + rawTier
                + "' is invalid (expected readonly, operator or full); deriving from permissions");
      }

      if (!hash.matches("[0-9a-f]{64}")) {
        warn(
            "web-api.accounts."
                + username
                + ".password-sha256 must be a 64-character SHA-256 hex digest; account skipped");
        continue;
      }

      permissions.removeIf(permission -> !WebApiConfig.VALID_PERMISSIONS.contains(permission));

      if (permissions.isEmpty() && tier == null) {
        warn(
            "web-api.accounts." + username + " needs tier or a non-empty permissions list; account skipped");
        continue;
      }

      accounts.add(new WebAccount(username, hash, permissions, tier));
    }

    boolean turnstileEnabled = bool(section, "turnstile-enabled", false);
    String turnstileSiteKey = string(section, "turnstile-site-key", "").trim();
    String turnstileSecretKey = string(section, "turnstile-secret-key", "").trim();

    if (turnstileEnabled
        && turnstileSiteKey.isEmpty()
        && turnstileSecretKey.isEmpty()) {
      warn("web-api.turnstile-enabled is true but no turnstile-site-key/turnstile-secret-key set; disabling Turnstile protection");
      turnstileEnabled = false;
    }

    String trustedProxyIps =
        com.reportdesk.web.ClientIpResolver.canonicalTrustedProxies(
            string(section, "trusted-proxy-ips", ""), this::warn);

    WebAgentConfig agent = readAgent(section.section("agent"));

    return new WebApiConfig(
        enabled,
        bind,
        port,
        accounts,
        integer(section, "token-ttl-minutes", 480, 1, 10_080),
        integer(section, "rate-limit-per-minute", 120, 1, 100_000),
        integer(section, "login-limit-per-minute", 10, 1, 10_000),
        integer(section, "login-user-limit-per-minute", 10, 1, 10_000),
        integer(section, "max-body-bytes", 65_536, 512, 4_194_304),
        integer(section, "page-size", 20, 1, 200),
        integer(section, "snapshot-limit", 1_000, 1, 20_000),
        bool(section, "sse-enabled", true),
        integer(section, "sse-heartbeat-seconds", 25, 5, 300),
        integer(section, "max-sse-clients", 25, 1, 200),
        turnstileEnabled,
        turnstileSiteKey,
        turnstileSecretKey,
        trustedProxyIps,
        integer(section, "task-history-limit", 50, 1, 500),
        agent);
  }

  /** Reads the optional LLM agent settings; every threshold is validated and clamped. */
  private WebAgentConfig readAgent(ConfigSource section) {
    boolean enabled = bool(section, "enabled", false);
    String baseUrl = string(section, "base-url", "").trim();
    String apiKey = string(section, "api-key", "").trim();
    String model = string(section, "model", "").trim();
    String systemPrompt = string(section, "system-prompt", "").trim();
    double temperature = WebAgentConfig.DEFAULT_TEMPERATURE;
    String rawTemperature = string(section, "temperature", "0.2").trim();
    try {
      double parsed = Double.parseDouble(rawTemperature);
      if (Double.isFinite(parsed) && parsed >= 0.0 && parsed <= 2.0) {
        temperature = parsed;
      } else {
        warn("web-api.agent.temperature out of range [0, 2]; using 0.2");
      }
    } catch (NumberFormatException invalid) {
      warn("web-api.agent.temperature '" + rawTemperature + "' is not a number; using 0.2");
    }

    WebAgentConfig agent =
        new WebAgentConfig(
            enabled,
            baseUrl,
            apiKey,
            model,
            systemPrompt,
            integer(section, "timeout-seconds", WebAgentConfig.DEFAULT_TIMEOUT_SECONDS, 1, 120),
            integer(section, "max-tool-rounds", WebAgentConfig.DEFAULT_MAX_TOOL_ROUNDS, 1, 8),
            integer(
                section,
                "max-context-messages",
                WebAgentConfig.DEFAULT_MAX_CONTEXT_MESSAGES,
                2,
                60),
            integer(section, "history-limit", WebAgentConfig.DEFAULT_HISTORY_LIMIT, 2, 200),
            integer(
                section,
                "rate-limit-per-minute",
                WebAgentConfig.DEFAULT_RATE_LIMIT_PER_MINUTE,
                1,
                120),
            integer(
                section, "max-prompt-chars", WebAgentConfig.DEFAULT_MAX_PROMPT_CHARS, 20, 10_000),
            integer(
                section,
                "max-response-bytes",
                WebAgentConfig.DEFAULT_MAX_RESPONSE_BYTES,
                4_096,
                2_097_152),
            integer(
                section,
                "confirmation-ttl-seconds",
                WebAgentConfig.DEFAULT_CONFIRMATION_TTL_SECONDS,
                10,
                1_800),
            integer(
                section,
                "undo-ttl-seconds",
                WebAgentConfig.DEFAULT_UNDO_TTL_SECONDS,
                10,
                1_800),
            bool(section, "require-confirm-destructive", true),
            temperature);

    if (agent.enabled() && !agent.configured()) {
      warn(
          "web-api.agent.enabled is true but base-url/model are missing or the base-url is not "
              + "an allowed http(s) endpoint; agent endpoints will stay disabled");
    }
    return agent;
  }

  private boolean validBindAddress(String value) {
    if ("localhost".equalsIgnoreCase(value) || "::".equals(value) || "0:0:0:0:0:0:0:0".equals(value)) {
      return true;
    }

    String[] parts = value.split("\\.", -1);

    if (parts.length != 4) {
      return false;
    }

    for (String part : parts) {
      try {
        int octet = Integer.parseInt(part);
        if (octet < 0 || octet > 255) {
          return false;
        }
      } catch (NumberFormatException exception) {
        return false;
      }
    }

    return true;
  }

  private PluginConfig.WalFsyncMode parseWalFsyncMode(String raw) {

    String normalized = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);

    return switch (normalized) {
      case "interval", "periodic", "throttled" -> PluginConfig.WalFsyncMode.INTERVAL;
      case "off", "none", "false" -> PluginConfig.WalFsyncMode.OFF;
      case "always", "every", "sync", "true", "" -> PluginConfig.WalFsyncMode.ALWAYS;
      default -> {
        warn(
            "storage.wal-fsync-mode '"
                + raw
                + "' is invalid; using 'always' (always/interval/off)");
        yield PluginConfig.WalFsyncMode.ALWAYS;
      }
    };
  }

  private PluginConfig.SmartPriority.GarbageAction parseSmartGarbageAction(String raw) {

    String normalized = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);

    return switch (normalized) {
      case "demote", "lower" -> PluginConfig.SmartPriority.GarbageAction.DEMOTE;

      case "auto-close", "autoclose", "close", "purge" ->
          PluginConfig.SmartPriority.GarbageAction.AUTO_CLOSE;

      default -> {
        if (!normalized.isEmpty() && !normalized.equals("flag")) {

          warn(
              "smart-priority.garbage-action '"
                  + raw
                  + "' is invalid; using 'flag' (flag/demote/auto-close)");
        }

        yield PluginConfig.SmartPriority.GarbageAction.FLAG;
      }
    };
  }

  private List<ReportCategory> readCategories(ConfigSource reports) {

    ConfigSource section = reports.section("categories");

    Set<String> keys = section == null ? Set.of() : section.keys("");

    List<ReportCategory> categories = new ArrayList<>();

    for (String key : keys) {

      if (!section.isSection(key)) {

        warn("reports.categories." + key + " is not a section; skipped");

        continue;
      }

      ConfigSource category = section.section(key);

      categories.add(
          new ReportCategory(
              key,
              string(category, "display", key),
              string(category, "icon", "PAPER"),
              list(category, "aliases", List.of()),
              bool(category, "enabled", true),
              integer(category, "priority", 0, -1_000_000, 1_000_000),
              list(category, "description", List.of()),
              readPriority(category, "severity", ReportPriority.NORMAL)));
    }

    if (categories.isEmpty()) {

      warn("no report categories configured; adding fallback 'other' category");

      categories.add(
          new ReportCategory(
              "other", "Other", "WRITABLE_BOOK", List.of("misc"), true, 0, List.of()));
    }

    if (categories.stream().noneMatch(ReportCategory::enabled)) {

      warn("all report categories are disabled; enabling 'other' fallback");

      ReportCategory fallback =
          categories.stream()
              .filter(category -> category.id().equals("other"))
              .findFirst()
              .orElseGet(
                  () ->
                      new ReportCategory(
                          "other", "Other", "WRITABLE_BOOK", List.of("misc"), true, 0, List.of()));

      categories.removeIf(category -> category.id().equals(fallback.id()));

      categories.add(
          new ReportCategory(
              fallback.id(),
              fallback.display(),
              fallback.icon(),
              fallback.aliases(),
              true,
              fallback.priority(),
              fallback.description()));
    }

    return List.copyOf(categories);
  }

  private PluginConfig.ChatReport readChatReport(
      ConfigSource section, List<ReportCategory> categories) {

    boolean enabled = bool(section, "enabled", false);

    String requested = string(section, "category", "chat");

    String normalized = requested == null ? "" : requested.trim().toLowerCase(Locale.ROOT);

    String categoryId = normalized.isBlank() ? "chat" : normalized;

    boolean found = false;

    for (ReportCategory category : categories) {

      boolean byId = category.id().equals(normalized);

      boolean byAlias =
          category.aliases().stream()
              .anyMatch(alias -> alias != null && alias.equalsIgnoreCase(normalized));

      if (byId || byAlias) {

        categoryId = category.id();

        found = true;

        if (!category.enabled()) {

          if (enabled) {

            warn(
                "reports.chat-report.category '"
                    + requested
                    + "' is disabled; chat picker disabled");
          }

          enabled = false;
        }

        break;
      }
    }

    if (!found && enabled) {

      warn(
          "reports.chat-report.category '"
              + requested
              + "' does not match any report category; chat picker disabled");

      enabled = false;
    }

    return new PluginConfig.ChatReport(
        enabled, categoryId, integer(section, "max-selected", 5, 1, 100));
  }

  private String readDefaultCategory(ConfigSource reports, List<ReportCategory> categories) {

    String requested = string(reports, "default-category", "other");

    String normalized = requested.trim().toLowerCase(Locale.ROOT);

    for (ReportCategory category : categories) {

      if (category.id().equals(normalized)
          || category.aliases().stream().anyMatch(alias -> alias.equalsIgnoreCase(normalized))) {

        if (!category.enabled()) {

          warn(
              "reports.default-category '"
                  + requested
                  + "' is disabled; using first enabled category");

          break;
        }

        return category.id();
      }
    }

    String fallback =
        categories.stream()
            .filter(ReportCategory::enabled)
            .map(ReportCategory::id)
            .findFirst()
            .orElse(categories.get(0).id());

    if (!fallback.equalsIgnoreCase(requested)) {

      warn("reports.default-category '" + requested + "' not found; using '" + fallback + "'");
    }

    return fallback;
  }

  private int integer(ConfigSource source, String path, int fallback, int min, int max) {

    int raw = source.getInt(path, MISSING);

    if (raw == MISSING) {

      warn("missing config value " + path + "; using default " + fallback);

      return clamp(fallback, min, max);
    }

    if (raw < min || raw > max) {

      int clamped = clamp(raw, min, max);

      warn(path + "=" + raw + " is outside [" + min + ", " + max + "]; using " + clamped);

      return clamped;
    }

    return raw;
  }

  private boolean bool(ConfigSource source, String path, boolean fallback) {

    return source.getBoolean(path, fallback);
  }

  private String string(ConfigSource source, String path, String fallback) {

    String value = source.getString(path, null);

    if (value == null) {

      return fallback;
    }

    return value;
  }

  private List<String> list(ConfigSource source, String path, List<String> fallback) {

    return source.getStringList(path, fallback);
  }

  private ReportPriority readPriority(ConfigSource source, String path, ReportPriority fallback) {

    String raw = string(source, path, fallback.id());

    ReportPriority parsed = ReportPriority.parse(raw, null);

    if (parsed == null) {

      warn(
          path
              + "='"
              + raw
              + "' is not a valid priority (low/normal/high/urgent); using "
              + fallback.id());

      return fallback;
    }

    return parsed;
  }

  private String readDirectory(ConfigSource storage, String path, String fallback) {

    String value = string(storage, path, fallback);

    if (value == null || value.isBlank()) {

      return fallback;
    }

    String normalized = value.replace('\\', '/');

    if (normalized.startsWith("/")
        || normalized.matches("^[A-Za-z]:.*")
        || normalized.contains("..")) {

      warn(path + " must be a relative directory without '..'; using " + fallback);

      return fallback;
    }

    return normalized;
  }

  private boolean validPattern(String pattern) {

    try {

      Pattern.compile(pattern);

      return true;

    } catch (PatternSyntaxException exception) {

      return false;
    }
  }

  private boolean isHttpUrl(String value) {

    if (value == null || value.isBlank()) {

      return false;
    }

    try {

      java.net.URI uri = java.net.URI.create(value.trim());

      return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null;

    } catch (IllegalArgumentException exception) {

      return false;
    }
  }

  private static int clamp(int value, int min, int max) {

    return Math.max(min, Math.min(max, value));
  }

  private void warn(String message) {

    warning.accept("[config] " + message);
  }
}
