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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
/**
 * Registry of every scalar setting that can be viewed and edited in game.
 *
 * <p>Structure-only settings (report categories, punishment command lists, blocked words) are
 * intentionally not listed: editing them line by line in a chat command would be error prone and
 * they remain file-only settings.
 */
public final class ConfigKeys {

  /** Synthetic section for keys stored at the root of config.yml. */
  public static final String GENERAL_SECTION = "general";

  /**
   * Non-sensitive settings needed by the browser console to render dashboards and dialogs for
   * accounts without the {@code config} permission. Everything else is omitted from bootstrap for
   * those sessions.
   */
  public static final Set<String> PUBLIC_UI_KEYS =
      Set.of(
          "server-name",
          "notifications.watchlist.max-targets",
          "smart-priority.enabled",
          "smart-priority.thresholds.garbage-score",
          "smart-priority.thresholds.urgent-score",
          "smart-priority.thresholds.high-score",
          "smart-priority.garbage-action",
          "reports.priority.enabled",
          "reports.priority.sla-hours.urgent",
          "reports.priority.sla-hours.high",
          "reports.priority.sla-hours.normal",
          "reports.priority.sla-hours.low",
          "reports.retention-days",
          "reports.bulk-max",
          "storage.max-backups");

  private static final List<String> PRIORITY_LEVELS = List.of("low", "normal", "high", "urgent");

  private static final List<String> WAL_FSYNC_MODES = List.of("always", "interval", "off");

  private static final List<ConfigKey> KEYS =
      List.of(
          string("server-name", PluginConfig::serverName),
          string("language", PluginConfig::language),
          bool(
              "language-detection.per-player-enabled",
              config -> config.languageSettings().perPlayerEnabled()),
          bool(
              "language-detection.detect-java", config -> config.languageSettings().detectJava()),
          restartString("storage.directory", config -> config.storage().directory()),
          restartBool("storage.backup-on-save", config -> config.storage().backupOnSave()),
          restartInt("storage.max-backups", config -> config.storage().maxBackups()),
          restartInt(
              "storage.backup-interval-minutes",
              config -> (int) config.storage().backupIntervalMinutes()),
          restartInt(
              "storage.shutdown-timeout-seconds",
              config -> config.storage().shutdownTimeoutSeconds()),
          restartInt(
              "storage.compact-after-entries", config -> config.storage().compactAfterEntries()),
          restartLong(
              "storage.compact-interval-minutes",
              config -> config.storage().compactIntervalMinutes()),
          restartChoice(
              "storage.wal-fsync-mode",
              WAL_FSYNC_MODES,
              config ->
                  config
                      .storage()
                      .walFsyncMode()
                      .name()
                      .toLowerCase(java.util.Locale.ROOT)),
          restartInt(
              "storage.wal-fsync-interval-millis",
              config -> config.storage().walFsyncIntervalMillis()),
          longKey(
              "limits.command-cooldown-millis", config -> config.limits().commandCooldownMillis()),
          intKey("limits.cooldown-seconds", config -> (int) config.limits().cooldownSeconds()),
          intKey("limits.daily-limit", config -> config.limits().dailyLimit()),
          intKey(
              "limits.same-target-interval-seconds",
              config -> (int) config.limits().sameTargetIntervalSeconds()),
          intKey(
              "limits.duplicate-window-seconds",
              config -> (int) config.limits().duplicateWindowSeconds()),
          intKey("limits.max-open-per-target", config -> config.limits().maxOpenPerTarget()),
          intKey(
              "limits.min-account-age-minutes", config -> config.limits().minAccountAgeMinutes()),
          bool("limits.block-self-report", config -> config.limits().blockSelfReport()),
          bool("limits.allow-offline-target", config -> config.limits().allowOfflineTarget()),
          bool("limits.require-target-online", config -> config.limits().requireTargetOnline()),
          string("limits.bypass-permission", config -> config.limits().bypassPermission()),
          intKey("reports.text-page-size", config -> config.reports().textPageSize()),
          intKey("reports.gui-page-size", config -> config.reports().guiPageSize()),
          bool("reports.auto-close-enabled", config -> config.reports().autoCloseEnabled()),
          intKey("reports.auto-close-days", config -> config.reports().autoCloseDays()),
          intKey("reports.retention-days", config -> config.reports().retentionDays()),
          intKey(
              "reports.maintenance-interval-minutes",
              config -> config.reports().maintenanceIntervalMinutes()),
          intKey("reports.stats-top-targets", config -> config.reports().statsTopTargets()),
          intKey("reports.staff-stats-top", config -> config.reports().staffStatsTop()),
          intKey("reports.bulk-max", config -> config.reports().bulkMax()),
          intKey("reports.stats-trend-days", config -> config.reports().statsTrendDays()),
          string("reports.default-category", config -> config.reports().defaultCategory()),
          bool("reports.priority.enabled", config -> config.reports().priority().enabled()),
          intKey(
              "reports.priority.repeat-offender-threshold",
              config -> config.reports().priority().repeatOffenderThreshold()),
          choice(
              "reports.priority.repeat-offender-level",
              PRIORITY_LEVELS,
              config -> config.reports().priority().repeatOffenderLevel().id()),
          intKey(
              "reports.priority.overdue-check-minutes",
              config -> config.reports().priority().overdueCheckMinutes()),
          bool(
              "reports.priority.overdue-alert-enabled",
              config -> config.reports().priority().overdueAlertEnabled()),
          intKey(
              "reports.priority.sla-hours.urgent",
              config -> config.reports().priority().slaUrgentHours()),
          intKey(
              "reports.priority.sla-hours.high",
              config -> config.reports().priority().slaHighHours()),
          intKey(
              "reports.priority.sla-hours.normal",
              config -> config.reports().priority().slaNormalHours()),
          intKey(
              "reports.priority.sla-hours.low",
              config -> config.reports().priority().slaLowHours()),
          bool("reports.replies.enabled", config -> config.reports().replies().enabled()),
          bool(
              "reports.replies.allow-player-replies",
              config -> config.reports().replies().allowPlayerReplies()),
          intKey("reports.replies.max-length", config -> config.reports().replies().maxLength()),
          intKey(
              "reports.replies.max-per-report",
              config -> config.reports().replies().maxPerReport()),
          bool("reports.replies.notify", config -> config.reports().replies().notifyOnReply()),
          bool("reports.chat-report.enabled", config -> config.reports().chatReport().enabled()),
          string(
              "reports.chat-report.category", config -> config.reports().chatReport().category()),
          intKey(
              "reports.chat-report.max-selected",
              config -> config.reports().chatReport().maxSelected()),
          bool("gui.enabled", config -> config.gui().enabled()),
          bool("gui.fill-empty-slots", config -> config.gui().fillEmptySlots()),
          bool("gui.close-on-action", config -> config.gui().closeOnAction()),
          bool("gui.sounds.enabled", config -> config.gui().soundsEnabled()),
          string("gui.sounds.click", config -> config.gui().soundClick()),
          string("gui.sounds.success", config -> config.gui().soundSuccess()),
          string("gui.sounds.error", config -> config.gui().soundError()),
          bool("gui.admin.enabled", config -> config.gui().admin().enabled()),
          bool(
              "gui.admin.confirm-destructive", config -> config.gui().admin().confirmDestructive()),
          string("gui.frame-border-material", config -> config.gui().frameBorderMaterial()),
          string("gui.frame-panel-material", config -> config.gui().framePanelMaterial()),
          string("gui.frame-corner-material", config -> config.gui().frameCornerMaterial()),
          bool(
              "gui.report-entry-head.enabled",
              config -> config.gui().reportEntryHeadEnabled()),
          bool("notifications.staff.enabled", config -> config.notifications().staffEnabled()),
          string(
              "notifications.staff.permission", config -> config.notifications().staffPermission()),
          bool(
              "notifications.staff.sound-enabled",
              config -> config.notifications().staffSoundEnabled()),
          string("notifications.staff.sound", config -> config.notifications().staffSound()),
          bool(
              "notifications.assign-notify-enabled",
              config -> config.notifications().assignNotifyEnabled()),
          bool(
              "notifications.reporter.enabled", config -> config.notifications().reporterEnabled()),
          bool(
              "notifications.reporter.queue-offline",
              config -> config.notifications().reporterQueueOffline()),
          intKey(
              "notifications.reporter.max-queued",
              config -> config.notifications().reporterMaxQueued()),
          intKey(
              "notifications.reporter.queue-retention-days",
              config -> config.notifications().reporterQueueRetentionDays()),
          bool(
              "notifications.reporter.notify-target-on-close",
              config -> config.notifications().notifyTargetOnClose()),
          bool(
              "notifications.watchlist.enabled",
              config -> config.notifications().watchlistEnabled()),
          intKey(
              "notifications.watchlist.max-targets",
              config -> config.notifications().watchlistMaxTargets()),
          bool(
              "notifications.watchlist.notify-on-report",
              config -> config.notifications().watchlistNotifyOnReport()),
          bool(
              "notifications.broadcast.enabled",
              config -> config.notifications().broadcastEnabled()),
          bool(
              "notifications.webhook.enabled",
              config -> config.notifications().webhook().enabled()),
          secret("notifications.webhook.url", config -> config.notifications().webhook().url()),
          intKey(
              "notifications.webhook.timeout-seconds",
              config -> config.notifications().webhook().timeoutSeconds()),
          string(
              "notifications.webhook.username",
              config -> config.notifications().webhook().username()),
          string(
              "notifications.webhook.avatar-url",
              config -> config.notifications().webhook().avatarUrl()),
          bool(
              "notifications.webhook.events.created",
              config -> config.notifications().webhook().eventCreated()),
          bool(
              "notifications.webhook.events.claimed",
              config -> config.notifications().webhook().eventClaimed()),
          bool(
              "notifications.webhook.events.closed",
              config -> config.notifications().webhook().eventClosed()),
          intKey(
              "notifications.webhook.retry-count",
              config -> config.notifications().webhook().retryCount()),
          intKey(
              "notifications.webhook.retry-base-seconds",
              config -> config.notifications().webhook().retryBaseSeconds()),
          bool(
              "notifications.webhook.failure-alert-enabled",
              config -> config.notifications().webhook().failureAlertEnabled()),
          secret(
              "notifications.webhook.secondary-url",
              config -> config.notifications().webhook().secondaryUrl()),
          bool(
              "notifications.webhook.sla-events-enabled",
              config -> config.notifications().webhook().slaEventsEnabled()),
          bool(
              "notifications.sla.weekly-enabled",
              config -> config.notifications().sla().weeklyEnabled()),
          intKey(
              "notifications.sla.interval-hours",
              config -> config.notifications().sla().weeklyIntervalHours()),
          bool("evidence.enabled", config -> config.evidence().enabled()),
          bool("evidence.capture-on-report", config -> config.evidence().captureOnReport()),
          intKey("evidence.retention-days", config -> config.evidence().retentionDays()),
          intKey("evidence.chat-log-size", config -> config.evidence().chatLogSize()),
          intKey("evidence.chat-max-length", config -> config.evidence().chatMaxLength()),
          bool("evidence.capture.location", config -> config.evidence().captureLocation()),
          bool("evidence.capture.game-mode", config -> config.evidence().captureGameMode()),
          bool("evidence.capture.health", config -> config.evidence().captureHealth()),
          bool("evidence.capture.inventory", config -> config.evidence().captureInventory()),
          intKey(
              "evidence.capture.inventory-max-items",
              config -> config.evidence().inventoryMaxItems()),
          intKey(
              "evidence.capture.display-name-max-length",
              config -> config.evidence().displayNameMaxLength()),
          bool("evidence.capture.chat-log", config -> config.evidence().captureChatLog()),
          bool("evidence.capture.ping", config -> config.evidence().capturePing()),
          bool("evidence.block-break.enabled", config -> config.evidence().blockBreak().enabled()),
          intKey(
              "evidence.block-break.max-per-player",
              config -> config.evidence().blockBreak().maxPerPlayer()),
          bool("evidence.movement.enabled", config -> config.evidence().movement().enabled()),
          intKey(
              "evidence.movement.min-interval-ticks",
              config -> config.evidence().movement().minIntervalTicks()),
          intKey(
              "evidence.movement.max-samples", config -> config.evidence().movement().maxSamples()),
          bool(
              "evidence.movement.extra-fields.enabled",
              config -> config.evidence().movement().extraFieldsEnabled()),
          bool("evidence.auto-detect.enabled", config -> config.evidence().autoDetect().enabled()),
          intKey(
              "evidence.auto-detect.check-interval-seconds",
              config -> config.evidence().autoDetect().checkIntervalSeconds()),
          intKey(
              "evidence.auto-detect.window-seconds",
              config -> config.evidence().autoDetect().windowSeconds()),
          intKey(
              "evidence.auto-detect.block-break-threshold",
              config -> config.evidence().autoDetect().blockBreakThreshold()),
          intKey(
              "evidence.auto-detect.cooldown-seconds",
              config -> config.evidence().autoDetect().cooldownSeconds()),
          bool(
              "evidence.auto-detect.create-report",
              config -> config.evidence().autoDetect().createReport()),
          bool(
              "evidence.auto-detect.notify-staff",
              config -> config.evidence().autoDetect().notifyStaff()),
          bool(
              "evidence.auto-detect.chat-spam-enabled",
              config -> config.evidence().autoDetect().chatSpamEnabled()),
          intKey(
              "evidence.auto-detect.chat-spam-threshold",
              config -> config.evidence().autoDetect().chatSpamThreshold()),
          bool("punishments.enabled", config -> config.punishments().enabled()),
          bool("post-process.enabled", config -> config.postProcess().enabled()),
          intKey("post-process.max-per-command", config -> config.postProcess().maxPerCommand()),
          bool("bedrock-forms.enabled", config -> config.bedrockForms().enabled()),
          bool("audit.enabled", config -> config.audit().enabled()),
          bool("audit.staff-enabled", config -> config.audit().staffEnabled()),
          bool("audit.player-enabled", config -> config.audit().playerEnabled()),
          bool("audit.system-enabled", config -> config.audit().systemEnabled()),
          bool("audit.log-views", config -> config.audit().logViews()),
          bool("audit.log-rejected", config -> config.audit().logRejected()),
          intKey("audit.detail-max-chars", config -> config.audit().detailMaxChars()),
          intKey("audit.retention-days", config -> config.audit().retentionDays()),
          intKey("audit.player-retention-days", config -> config.audit().playerRetentionDays()),
          intKey("audit.page-size", config -> config.audit().pageSize()),
          intKey("audit.max-size-mb", config -> config.audit().maxFileSizeMb()),
          bool("smart-priority.enabled", config -> config.smartPriority().enabled()),
          intKey(
              "smart-priority.weights.reporter-credibility",
              config -> config.smartPriority().reporterCredibilityWeight()),
          intKey(
              "smart-priority.weights.target-history",
              config -> config.smartPriority().targetHistoryWeight()),
          intKey(
              "smart-priority.weights.detail-quality",
              config -> config.smartPriority().detailQualityWeight()),
          intKey(
              "smart-priority.weights.chat-evidence",
              config -> config.smartPriority().chatEvidenceWeight()),
          intKey(
              "smart-priority.weights.category-severity",
              config -> config.smartPriority().categorySeverityWeight()),
          intKey(
              "smart-priority.thresholds.urgent-score",
              config -> config.smartPriority().urgentScore()),
          intKey(
              "smart-priority.thresholds.high-score",
              config -> config.smartPriority().highScore()),
          intKey(
              "smart-priority.thresholds.garbage-score",
              config -> config.smartPriority().garbageScore()),
          choice(
              "smart-priority.garbage-action",
              java.util.List.of("flag", "demote", "auto-close"),
              config -> config.smartPriority().garbageAction().name().toLowerCase(Locale.ROOT)),
          longKey(
              "security.admin-cooldown-millis", config -> config.security().adminCooldownMillis()),
          intKey(
              "security.pending-timeout-seconds",
              config -> config.security().pendingTimeoutSeconds()),
          intKey("security.detail-min-length", config -> config.security().detailMinLength()),
          intKey("security.detail-max-length", config -> config.security().detailMaxLength()),
          intKey("security.note-max-length", config -> config.security().noteMaxLength()),
          intKey("security.max-notes-per-report", config -> config.security().maxNotesPerReport()),
          bool("security.detail-required", config -> config.security().detailRequired()),
          bool("security.allow-color-codes", config -> config.security().allowColorCodes()),
          string("security.player-name-pattern", config -> config.security().playerNamePattern()),
          bool("security.ip-hash-enabled", config -> config.security().ipHashEnabled()),
          secret("security.ip-hash-salt", config -> config.security().ipHashSalt()),
          bool("config-editor.enabled", config -> config.configEditor().enabled()),
          bool("config-editor.backup-on-save", config -> config.configEditor().backupOnSave()),
          intKey("config-editor.max-backups", config -> config.configEditor().maxBackups()),
          intKey(
              "config-editor.max-value-length", config -> config.configEditor().maxValueLength()),
          bool("web-api.enabled", config -> config.webApi().enabled()),
          intKey("web-api.port", config -> config.webApi().port()),
          bool("web-api.sse-enabled", config -> config.webApi().sseEnabled()),
          intKey("web-api.sse-heartbeat-seconds", config -> config.webApi().sseHeartbeatSeconds()),
          intKey("web-api.max-sse-clients", config -> config.webApi().maxSseClients()),
          intKey("web-api.token-ttl-minutes", config -> config.webApi().tokenTtlMinutes()),
          intKey("web-api.rate-limit-per-minute", config -> config.webApi().rateLimitPerMinute()),
          intKey("web-api.login-limit-per-minute", config -> config.webApi().loginLimitPerMinute()),
          intKey(
              "web-api.login-user-limit-per-minute",
              config -> config.webApi().loginUserLimitPerMinute()),
          string("web-api.trusted-proxy-ips", config -> config.webApi().trustedProxyIps()),
          intKey("web-api.max-body-bytes", config -> config.webApi().maxBodyBytes()),
          intKey("web-api.page-size", config -> config.webApi().pageSize()),
          intKey("web-api.snapshot-limit", config -> config.webApi().snapshotLimit()),
          intKey("web-api.task-history-limit", config -> config.webApi().taskHistoryLimit()),
          bool("web-api.agent.enabled", config -> config.webApi().agent().enabled()),
          string("web-api.agent.base-url", config -> config.webApi().agent().baseUrl()),
          secret("web-api.agent.api-key", config -> config.webApi().agent().apiKey()),
          string("web-api.agent.model", config -> config.webApi().agent().model()),
          string("web-api.agent.system-prompt", config -> config.webApi().agent().systemPrompt()),
          string(
              "web-api.agent.temperature",
              config -> String.format(java.util.Locale.ROOT, "%.2f", config.webApi().agent().temperature())),
          intKey("web-api.agent.timeout-seconds", config -> config.webApi().agent().timeoutSeconds()),
          intKey("web-api.agent.max-tool-rounds", config -> config.webApi().agent().maxToolRounds()),
          intKey(
              "web-api.agent.max-context-messages",
              config -> config.webApi().agent().maxContextMessages()),
          intKey("web-api.agent.history-limit", config -> config.webApi().agent().historyLimit()),
          intKey(
              "web-api.agent.rate-limit-per-minute",
              config -> config.webApi().agent().rateLimitPerMinute()),
          intKey("web-api.agent.max-prompt-chars", config -> config.webApi().agent().maxPromptChars()),
          intKey("web-api.agent.max-response-bytes", config -> config.webApi().agent().maxResponseBytes()),
          intKey(
              "web-api.agent.confirmation-ttl-seconds",
              config -> config.webApi().agent().confirmationTtlSeconds()),
          intKey(
              "web-api.agent.undo-ttl-seconds",
              config -> config.webApi().agent().undoTtlSeconds()),
          bool(
              "web-api.agent.require-confirm-destructive",
              config -> config.webApi().agent().requireConfirmDestructive()),
          bool("metrics.enabled", config -> config.metrics().enabled()),
          intKey("metrics.service-id", config -> config.metrics().serviceId()),
          intKey(
              "metrics.health-cache-ttl-seconds",
              config -> config.metrics().healthCacheTtlSeconds()),
          bool("update-check.enabled", config -> config.updateCheck().enabled()),
          string("update-check.endpoint", config -> config.updateCheck().endpoint()),
          intKey("update-check.timeout-seconds", config -> config.updateCheck().timeoutSeconds()),
          bool("update-check.notify-admins", config -> config.updateCheck().notifyAdmins()),
          bool("network.enabled", config -> config.network().enabled()),
          string("network.node-id", config -> config.network().nodeId()),
          string("network.proxy-server-name", config -> config.network().proxyServerName()),
          secret("network.shared-directory", config -> config.network().sharedDirectory()),
          intKey("network.sync-interval-seconds", config -> config.network().syncIntervalSeconds()),
          intKey(
              "network.heartbeat-interval-seconds",
              config -> config.network().heartbeatIntervalSeconds()),
          intKey("network.node-offline-seconds", config -> config.network().nodeOfflineSeconds()),
          intKey("network.clock-skew-seconds", config -> config.network().clockSkewSeconds()),
          bool(
              "network.cross-server-online-check",
              config -> config.network().crossServerOnlineCheck()),
          bool("network.staff-notifications", config -> config.network().staffNotifications()),
          bool("network.player-notices", config -> config.network().playerNotices()),
          choice(
              "network.punish-routing",
              List.of(
                  PluginConfig.Network.PUNISH_LOCAL,
                  PluginConfig.Network.PUNISH_TARGET_SERVER,
                  PluginConfig.Network.PUNISH_ALL),
              config -> config.network().punishRouting()),
          bool("network.cross-server-teleport", config -> config.network().crossServerTeleport()),
          intKey(
              "network.teleport-timeout-seconds",
              config -> config.network().teleportTimeoutSeconds()),
          intKey(
              "network.punish-retention-seconds",
              config -> config.network().punishRetentionSeconds()),
          bool("network.plugin-messaging", config -> config.network().pluginMessaging()),
          bool("network.sync-evidence", config -> config.network().syncEvidence()),
          string("network.maintenance-node", config -> config.network().maintenanceNode()),
          intKey("network.compact-after-events", config -> config.network().compactAfterEvents()),
          intKey("network.max-journal-size-mb", config -> config.network().maxJournalSizeMb()),
          longKey(
              "network.tombstone-retention-hours",
              config -> config.network().tombstoneRetentionHours()),
          longKey(
              "network.notice-retention-hours",
              config -> config.network().noticeRetentionHours()),
          intKey("network.max-dedup-entries", config -> config.network().maxDedupEntries()),
          bool("native-forms.enabled", config -> config.nativeForms().enabled()),
          intKey(
              "native-forms.callback-lifetime-minutes",
              config -> config.nativeForms().callbackLifetimeMinutes()),
          intKey(
              "native-forms.callback-max-uses",
              config -> config.nativeForms().callbackMaxUses()),
          intKey(
              "native-forms.submit-cooldown-millis",
              config -> config.nativeForms().submitCooldownMillis()),
          intKey(
              "native-forms.min-client-protocol",
              config -> config.nativeForms().minClientProtocol()),
          intKey(
              "native-forms.text-input-width",
              config -> config.nativeForms().textInputWidth()),
          intKey(
              "native-forms.input-max-chars",
              config -> config.nativeForms().inputMaxChars()),
          bool("native-forms.multiline-detail", config -> config.nativeForms().multilineDetail()),
          intKey("native-forms.detail-max-lines", config -> config.nativeForms().detailMaxLines()),
          intKey("native-forms.detail-height", config -> config.nativeForms().detailHeight()),
          intKey("native-forms.body-max-chars", config -> config.nativeForms().bodyMaxChars()),
          intKey("native-forms.menu-columns", config -> config.nativeForms().menuColumns()),
          intKey("native-forms.list-page-size", config -> config.nativeForms().listPageSize()));

  private ConfigKeys() {}

  /**
   * Path -> key index, built once at class-load time. {@link #find} is on the hot path of
   * {@code /reports config set} and the in-game editor's key lookup, so the linear scan over every
   * registered key on each call is collapsed into a single map probe.
   */
  private static final Map<String, ConfigKey> BY_PATH;

  /**
   * Section -> keys grouped at class-load time, so {@link #sections()} and {@link #inSection} do
   * not re-filter the whole registry on every admin-config page render.
   */
  private static final Map<String, List<ConfigKey>> BY_SECTION;

  static {

    Map<String, ConfigKey> byPath = new LinkedHashMap<>(KEYS.size() * 2);

    Map<String, List<ConfigKey>> bySection = new LinkedHashMap<>();

    for (ConfigKey key : KEYS) {

      byPath.put(key.path(), key);

      String section = sectionOf(key.path());

      bySection.computeIfAbsent(section, ignored -> new ArrayList<>()).add(key);
    }

    // Map.copyOf deliberately randomises iteration order on every JVM start (its immutable
    // implementation salted-hashes the keys). sections() exposes BY_SECTION.keySet() directly to
    // the admin config GUI, so using it here reshuffled the category icons on each server restart.
    // An unmodifiable view over a LinkedHashMap keeps registration order and stays immutable.
    BY_PATH = Collections.unmodifiableMap(new LinkedHashMap<>(byPath));

    Map<String, List<ConfigKey>> frozen = new LinkedHashMap<>(bySection.size());

    for (Map.Entry<String, List<ConfigKey>> entry : bySection.entrySet()) {

      frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
    }

    BY_SECTION = Collections.unmodifiableMap(frozen);
  }

  private static String sectionOf(String path) {

    int dot = path.indexOf('.');

    return dot < 0 ? GENERAL_SECTION : path.substring(0, dot);
  }

  public static List<ConfigKey> all() {

    return KEYS;
  }

  public static Optional<ConfigKey> find(String path) {

    if (path == null) {

      return Optional.empty();
    }

    return Optional.ofNullable(BY_PATH.get(path.trim().toLowerCase(Locale.ROOT)));
  }

  /**
   * True when an edited key belongs to the browser console section. Such edits must rebuild the
   * running HTTP listener, because {@code WebApiServer} captures its settings at construction.
   */
  public static boolean isWebApiKey(String path) {

    return path != null && path.trim().toLowerCase(Locale.ROOT).startsWith("web-api.");
  }

  public static List<String> paths() {

    return KEYS.stream().map(ConfigKey::path).toList();
  }

  /**
   * Top-level config.yml sections that contain at least one editable key, in
   *
   * <p>registry order. Used by the admin config page. Keys that live at the root
   *
   * <p>of config.yml (for example {@code server-name}) are grouped under the
   *
   * <p>synthetic {@code general} section so every key is reachable.
   */
  public static List<String> sections() {

    // BY_SECTION is an unmodifiable LinkedHashMap view (see static initialiser), so this preserves
    // the KEYS registration order and the admin GUI shows categories in a stable order on every
    // server start instead of reshuffling with Map.copyOf's salted iteration.
    return new ArrayList<>(BY_SECTION.keySet());
  }

  public static List<ConfigKey> inSection(String section) {

    if (section == null || section.isBlank()) {

      return List.of();
    }

    String normalized = section.trim().toLowerCase(Locale.ROOT);

    List<ConfigKey> keys = BY_SECTION.get(normalized);

    return keys == null ? List.of() : keys;
  }

  private static ConfigKey bool(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.BOOLEAN, List.of(), getter, false);
  }

  private static ConfigKey restartBool(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.BOOLEAN, List.of(), getter, true);
  }

  private static ConfigKey intKey(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.INTEGER, List.of(), getter, false);
  }

  private static ConfigKey restartInt(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.INTEGER, List.of(), getter, true);
  }

  private static ConfigKey restartLong(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.LONG, List.of(), getter, true);
  }

  private static ConfigKey longKey(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.LONG, List.of(), getter, false);
  }

  private static ConfigKey string(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.STRING, List.of(), getter, false);
  }

  private static ConfigKey restartString(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.STRING, List.of(), getter, true);
  }

  /** A STRING key whose value is masked in every display/API path and never logged in clear text. */
  private static ConfigKey secret(String path, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.STRING, List.of(), getter, false, true);
  }

  private static ConfigKey choice(
      String path, List<String> suggestions, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.CHOICE, suggestions, getter, false);
  }

  private static ConfigKey restartChoice(
      String path, List<String> suggestions, Function<PluginConfig, Object> getter) {

    return new ConfigKey(path, ConfigKey.Kind.CHOICE, suggestions, getter, true);
  }
}
