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

import com.reportdesk.core.CategoryRegistry;
import com.reportdesk.core.InputValidator;
import com.reportdesk.core.RateLimitPolicy;
import com.reportdesk.core.ReportCategory;
import com.reportdesk.core.ReportSubmissionService;
import java.util.List;
import java.util.Optional;

/**
 * Immutable, fully validated plugin configuration. All thresholds come from config.yml (or the safe
 * defaults in {@link ConfigLoader}).
 */
public record PluginConfig(
    String serverName,
    String language,
    Storage storage,
    Limits limits,
    Reports reports,
    Gui gui,
    Notifications notifications,
    Evidence evidence,
    Punishments punishments,
    Audit audit,
    ConfigEditor configEditor,
    Security security,
    List<ReportCategory> categories,
    String defaultCategory,
    SmartPriority smartPriority,
    BedrockForms bedrockForms,
    Language languageSettings,
    PostProcess postProcess,
    com.reportdesk.web.WebApiConfig webApi,
    Metrics metrics,
    UpdateCheck updateCheck,
    Network network,
    NativeForms nativeForms) {

  public PluginConfig {

    serverName = blankTo(serverName, "A Minecraft Server");

    language = blankTo(language, "zh_CN");

    categories = categories == null ? List.of() : List.copyOf(categories);

    defaultCategory = blankTo(defaultCategory, "other");

    smartPriority = smartPriority == null ? defaultSmartPriority() : smartPriority;

    bedrockForms = bedrockForms == null ? defaultBedrockForms() : bedrockForms;

    languageSettings = languageSettings == null ? defaultLanguage() : languageSettings;

    postProcess = postProcess == null ? defaultPostProcess() : postProcess;

    webApi = webApi == null ? com.reportdesk.web.WebApiConfig.disabled() : webApi;

    metrics = metrics == null ? Metrics.disabled() : metrics;

    updateCheck = updateCheck == null ? UpdateCheck.defaults() : updateCheck;

    network = network == null ? Network.defaults() : network;

    nativeForms = nativeForms == null ? NativeForms.defaults() : nativeForms;
  }

  /** Convenience accessor for the optional browser console settings. */
  public com.reportdesk.web.WebApiConfig webApi() {

    return webApi;
  }

  private static BedrockForms defaultBedrockForms() {

    return new BedrockForms(false);
  }

  private static PostProcess defaultPostProcess() {

    return new PostProcess(false, List.of(), List.of(), PostProcess.MAX_PER_COMMAND_DEFAULT);
  }

  private static SmartPriority defaultSmartPriority() {

    return new SmartPriority(
        false,
        30,
        20,
        25,
        10,
        15,
        90,
        70,
        30,
        SmartPriority.GarbageAction.FLAG,
        2,
        200,
        5);
  }

  public CategoryRegistry categoryRegistry() {

    return CategoryRegistry.of(categories);
  }

  public Optional<ReportCategory> category(String idOrAlias) {

    return categoryRegistry().find(idOrAlias);
  }

  public RateLimitPolicy rateLimitPolicy() {

    return new RateLimitPolicy(
        limits.cooldownSeconds(),
        limits.dailyLimit(),
        limits.sameTargetIntervalSeconds(),
        limits.duplicateWindowSeconds(),
        limits.maxOpenPerTarget());
  }

  public InputValidator.Settings validatorSettings() {

    return new InputValidator.Settings(
        security.detailMinLength(),
        security.detailMaxLength(),
        security.noteMaxLength(),
        security.detailRequired(),
        security.allowColorCodes(),
        security.blockedWords(),
        security.playerNamePattern());
  }

  public com.reportdesk.core.PriorityPolicy priorityPolicy() {

    com.reportdesk.core.ReportPriority[] levels = com.reportdesk.core.ReportPriority.values();

    java.util.Map<com.reportdesk.core.ReportPriority, Integer> slaHours =
        new java.util.EnumMap<>(com.reportdesk.core.ReportPriority.class);

    for (com.reportdesk.core.ReportPriority level : levels) {

      slaHours.put(level, reports.priority().slaHours(level));
    }

    return new com.reportdesk.core.PriorityPolicy(
        reports.priority().enabled(),
        reports.priority().repeatOffenderThreshold(),
        reports.priority().repeatOffenderLevel(),
        slaHours);
  }

  /** Convenience accessor for the report conversation settings. */
  public Replies replies() {

    return reports.replies();
  }

  /**
   * True only when the chat picker is switched on, the evidence layer can
   *
   * <p>capture chat, and the configured category exists and is enabled.
   */
  public boolean chatReportAvailable() {

    ChatReport settings = reports.chatReport();

    if (!settings.enabled()) {

      return false;
    }

    if (!evidence.enabled() || !evidence.captureChatLog() || !evidence.captureOnReport()) {

      return false;
    }

    return category(settings.category()).filter(ReportCategory::enabled).isPresent();
  }

  public ReportSubmissionService.Settings submissionSettings() {

    return new ReportSubmissionService.Settings(
        serverName,
        limits.blockSelfReport(),
        limits.allowOfflineTarget(),
        limits.requireTargetOnline(),
        limits.minAccountAgeMinutes());
  }

  /** Durability policy for flushing the report write-ahead log to stable storage. */
  public enum WalFsyncMode {
    ALWAYS,
    INTERVAL,
    OFF
  }

  public record Storage(
      String directory,
      boolean backupOnSave,
      int maxBackups,
      long backupIntervalMinutes,
      int shutdownTimeoutSeconds,
      int compactAfterEntries,
      long compactIntervalMinutes,
      WalFsyncMode walFsyncMode,
      int walFsyncIntervalMillis) {

    /** Defaults to per-append fsync with a 1-second interval fallback. */
    public Storage(
        String directory,
        boolean backupOnSave,
        int maxBackups,
        long backupIntervalMinutes,
        int shutdownTimeoutSeconds,
        int compactAfterEntries,
        long compactIntervalMinutes) {
      this(
          directory,
          backupOnSave,
          maxBackups,
          backupIntervalMinutes,
          shutdownTimeoutSeconds,
          compactAfterEntries,
          compactIntervalMinutes,
          WalFsyncMode.ALWAYS,
          1000);
    }
  }

  public record Limits(
      long commandCooldownMillis,
      long cooldownSeconds,
      int dailyLimit,
      long sameTargetIntervalSeconds,
      long duplicateWindowSeconds,
      int maxOpenPerTarget,
      int minAccountAgeMinutes,
      boolean blockSelfReport,
      boolean allowOfflineTarget,
      boolean requireTargetOnline,
      String bypassPermission) {}

  public record Reports(
      int textPageSize,
      int guiPageSize,
      boolean autoCloseEnabled,
      int autoCloseDays,
      int retentionDays,
      int maintenanceIntervalMinutes,
      int statsTopTargets,
      int staffStatsTop,
      String defaultCategory,
      Priority priority,
      Replies replies,
      ChatReport chatReport,
      int bulkMax,
      int statsTrendDays) {}

  public record Priority(
      boolean enabled,
      int repeatOffenderThreshold,
      com.reportdesk.core.ReportPriority repeatOffenderLevel,
      int overdueCheckMinutes,
      boolean overdueAlertEnabled,
      int slaUrgentHours,
      int slaHighHours,
      int slaNormalHours,
      int slaLowHours) {

    public int slaHours(com.reportdesk.core.ReportPriority priority) {

      if (priority == null) {

        return slaNormalHours;
      }

      return switch (priority) {
        case URGENT -> slaUrgentHours;

        case HIGH -> slaHighHours;

        case LOW -> slaLowHours;

        default -> slaNormalHours;
      };
    }
  }

  public record Replies(
      boolean enabled,
      boolean allowPlayerReplies,
      int maxLength,
      int maxPerReport,
      boolean notifyOnReply) {}

  /**
   * Reporter-side chat violation picker. Disabled by default; it also needs
   *
   * <p>the evidence layer with chat capture and capture-on-report enabled,
   *
   * <p>because the picker only lists lines that were actually captured and
   *
   * <p>persisted with the report.
   */
  public record ChatReport(boolean enabled, String category, int maxSelected) {

    public ChatReport {

      category = category == null || category.isBlank() ? "chat" : category.trim();

      maxSelected = Math.max(1, maxSelected);
    }
  }

  public record Gui(
      boolean enabled,
      boolean fillEmptySlots,
      boolean closeOnAction,
      boolean soundsEnabled,
      String soundClick,
      String soundSuccess,
      String soundError,
      Admin admin,
      String frameBorderMaterial,
      String framePanelMaterial,
      String frameCornerMaterial,
      boolean reportEntryHeadEnabled) {}

  /**
   * Admin management menu settings. The menu itself reuses the regular GUI
   *
   * <p>page size and audit page size, so only its own switches live here.
   */
  public record Admin(boolean enabled, boolean confirmDestructive) {}

  public record Notifications(
      boolean staffEnabled,
      String staffPermission,
      boolean staffSoundEnabled,
      String staffSound,
      boolean reporterEnabled,
      boolean reporterQueueOffline,
      int reporterMaxQueued,
      int reporterQueueRetentionDays,
      boolean notifyTargetOnClose,
      boolean watchlistEnabled,
      int watchlistMaxTargets,
      boolean watchlistNotifyOnReport,
      boolean broadcastEnabled,
      Webhook webhook,
      Sla sla,
      boolean assignNotifyEnabled) {}

  public record Webhook(
      boolean enabled,
      String url,
      int timeoutSeconds,
      String username,
      String avatarUrl,
      boolean eventCreated,
      boolean eventClaimed,
      boolean eventClosed,
      int retryCount,
      int retryBaseSeconds,
      boolean failureAlertEnabled,
      String secondaryUrl,
      boolean slaEventsEnabled) {}

  public record Evidence(
      boolean enabled,
      boolean captureOnReport,
      int retentionDays,
      int chatLogSize,
      int chatMaxLength,
      boolean captureLocation,
      boolean captureGameMode,
      boolean captureHealth,
      boolean captureInventory,
      int inventoryMaxItems,
      int displayNameMaxLength,
      boolean captureChatLog,
      boolean capturePing,
      BlockBreak blockBreak,
      Movement movement,
      AutoDetect autoDetect) {}

  public record BlockBreak(boolean enabled, int maxPerPlayer) {}

  public record Movement(
      boolean enabled, int minIntervalTicks, int maxSamples, boolean extraFieldsEnabled) {}

  public record AutoDetect(
      boolean enabled,
      int checkIntervalSeconds,
      int windowSeconds,
      int blockBreakThreshold,
      int cooldownSeconds,
      boolean createReport,
      boolean notifyStaff,
      boolean chatSpamEnabled,
      int chatSpamThreshold) {

    public AutoDetect {
      chatSpamThreshold = Math.max(1, chatSpamThreshold);
    }
  }

  public record Punishments(
      boolean enabled, List<String> resolvedCommands, List<String> rejectedCommands) {}

  /**
   * Manual post-processing action layer, disabled by default. Unlike the automatic
   *
   * <p>{@code punishments} layer (which fires the instant a report is closed), this shows the
   *
   * <p>staff a confirmation GUI <em>after</em> a RESOLVED close so they can one-click execute the
   *
   * <p>configured punishment templates against the reported player and/or reward templates
   *
   * <p>against the reporter, or skip. The command lists are structural settings (like
   *
   * <p>{@code punishments.resolved-commands}); only the master switch is a hot-reloadable key.
   */
  public record PostProcess(
      boolean enabled,
      List<String> punishmentCommands,
      List<String> rewardCommands,
      int maxPerCommand) {

    /** Default cap for the per-command length, clamped by {@link ConfigLoader}. */
    public static final int MAX_PER_COMMAND_DEFAULT = 200;

    public PostProcess {

      punishmentCommands =
          punishmentCommands == null ? List.of() : List.copyOf(punishmentCommands);

      rewardCommands = rewardCommands == null ? List.of() : List.copyOf(rewardCommands);

      maxPerCommand =
          maxPerCommand <= 0 ? MAX_PER_COMMAND_DEFAULT : Math.min(maxPerCommand, 2000);
    }

    /** True when there is at least one configured punishment or reward command. */
    public boolean hasAny() {

      return !punishmentCommands.isEmpty() || !rewardCommands.isEmpty();
    }
  }

  /** Unified activity log settings covering staff, player, web console and system actions. */
  public record Audit(
      boolean enabled,
      boolean staffEnabled,
      boolean playerEnabled,
      boolean systemEnabled,
      boolean logViews,
      boolean logRejected,
      int detailMaxChars,
      int retentionDays,
      int playerRetentionDays,
      int pageSize,
      int maxFileSizeMb) {}

  /** Optional weekly SLA summary pushed to the webhook (enhanced layer, off by default). */
  public record Sla(boolean weeklyEnabled, int weeklyIntervalHours) {}

  /**
   * Settings for the in-game config editor itself. These are read from the
   *
   * <p>live config on every edit, so changing them takes effect immediately.
   */
  public record ConfigEditor(
      boolean enabled, boolean backupOnSave, int maxBackups, int maxValueLength) {}

  public record Security(
      long adminCooldownMillis,
      int pendingTimeoutSeconds,
      int detailMinLength,
      int detailMaxLength,
      int noteMaxLength,
      int maxNotesPerReport,
      boolean detailRequired,
      boolean allowColorCodes,
      String playerNamePattern,
      List<String> blockedWords,
      boolean ipHashEnabled,
      String ipHashSalt) {}

  /**
   * Optional smart-priority scoring (enhanced layer, disabled by default).
   *
   * <p>When enabled, every submission is scored 0-100 from five weighted
   *
   * <p>factors (reporter credibility, target history, detail quality, chat
   *
   * <p>evidence and category severity). The score can upgrade the effective
   *
   * <p>priority and, below {@code garbageScore}, trigger the configured
   *
   * <p>garbage action.
   */
  public record SmartPriority(
      boolean enabled,
      int reporterCredibilityWeight,
      int targetHistoryWeight,
      int detailQualityWeight,
      int chatEvidenceWeight,
      int categorySeverityWeight,
      int urgentScore,
      int highScore,
      int garbageScore,
      GarbageAction garbageAction,
      int detailMinLength,
      int detailMaxLength,
      int chatMaxSelected) {

    public SmartPriority {

      garbageAction = garbageAction == null ? GarbageAction.FLAG : garbageAction;
    }

    public enum GarbageAction {

      /** Keep the report; the score is visible in the queue and detail views. */
      FLAG,

      /** Force the priority down to {@link com.reportdesk.core.ReportPriority#LOW}. */
      DEMOTE,

      /** Close the report automatically with the INSUFFICIENT verdict. */
      AUTO_CLOSE
    }
  }

  /**
   * Bedrock Edition form adaptation (enhancement layer, disabled by default).
   *
   * <p>When enabled, Bedrock clients that join through Geyser + Floodgate can use native Bedrock
   * forms (via the GeyserMC Cumulus library) for the report submission and history flows instead
   * of the Java Inventory GUI. Java Edition players are unaffected and continue to use the
   * standard GUI.
   *
   * <p>Requires GeyserMC (and Floodgate, for Bedrock login) to be installed on the server. The
   * plugin detects the backend reflectively at startup and degrades gracefully when it is absent.
   */
  public record Language(boolean perPlayerEnabled, boolean detectJava) {}

  private static Language defaultLanguage() {

    return new Language(true, true);
  }

  public record BedrockForms(boolean enabled) {}

  /**
   * bStats anonymous telemetry (https://bstats.org).
   *
   * <p>The switch follows the bStats ecosystem convention and is on by default, but the client
   * stays completely idle until a real plugin id is configured: bStats issues that id only after
   * the plugin is registered on its website, so it cannot be guessed or defaulted.
   *
   * @param enabled master switch; {@code false} never constructs the bStats client at all
   * @param serviceId bStats plugin id, {@code 0} while the plugin is not registered yet
   */
  public record Metrics(boolean enabled, int serviceId, int healthCacheTtlSeconds) {

    public Metrics {

      serviceId = Math.max(0, serviceId);

      healthCacheTtlSeconds = Math.max(0, healthCacheTtlSeconds);
    }

    /** Safe state used when the {@code metrics} section is missing. */
    public static Metrics disabled() {

      return new Metrics(false, 0, DEFAULT_HEALTH_CACHE_TTL_SECONDS);
    }

    /** True only when telemetry is switched on and a real bStats plugin id is configured. */
    public boolean active() {

      return enabled && serviceId > 0;
    }

    /** Default {@code /reports metrics} cache lifetime in seconds (roadmap R1). */
    public static final int DEFAULT_HEALTH_CACHE_TTL_SECONDS = 60;
  }

  /**
   * Startup update check.
   *
   * <p>On every server start the plugin fetches one small document from {@code endpoint} on a
   * background thread and compares the version it advertises with the running build. Nothing is
   * ever downloaded or installed: the result is a console notice, an optional one-time in-game
   * notice for administrators, and the output of {@code /reports update}.
   *
   * <p>The endpoint accepts either a GitHub release document ({@code tag_name} / {@code html_url},
   * the default) or any JSON/plain-text document that exposes a {@code version} field.
   *
   * @param enabled master switch; {@code false} performs no network request at all
   * @param endpoint absolute {@code http(s)} URL polled once per start
   * @param timeoutSeconds per-request timeout, clamped to a sane range
   * @param notifyAdmins whether administrators are told about a found update when they join
   */
  public record UpdateCheck(boolean enabled, String endpoint, int timeoutSeconds, boolean notifyAdmins) {

    /** Default release document: the project's GitHub "latest release" endpoint. */
    public static final String DEFAULT_ENDPOINT =
        "https://api.github.com/repos/WilliamNexus/ReportDesk/releases/latest";

    /** Default per-request timeout in seconds. */
    public static final int DEFAULT_TIMEOUT_SECONDS = 5;

    public UpdateCheck {

      endpoint = endpoint == null ? "" : endpoint.trim();

      timeoutSeconds = Math.max(1, Math.min(60, timeoutSeconds));
    }

    /** Settings used when the {@code update-check} section is missing from config.yml. */
    public static UpdateCheck defaults() {

      return new UpdateCheck(true, DEFAULT_ENDPOINT, DEFAULT_TIMEOUT_SECONDS, true);
    }

    /** True only when the check is switched on and a usable endpoint is configured. */
    public boolean active() {

      return enabled && !endpoint.isBlank();
    }
  }

  /**
   * Cross-server (server network / 群组服) synchronization settings. Disabled by default; every
   * cross-server feature stays inactive until {@code network.enabled} is true and a valid shared
   * secret is configured.
   */
  public record Network(
      boolean enabled,
      String nodeId,
      String proxyServerName,
      String secret,
      String sharedDirectory,
      int syncIntervalSeconds,
      int heartbeatIntervalSeconds,
      int nodeOfflineSeconds,
      int clockSkewSeconds,
      boolean crossServerOnlineCheck,
      boolean staffNotifications,
      boolean playerNotices,
      String punishRouting,
      boolean crossServerTeleport,
      int teleportTimeoutSeconds,
      int punishRetentionSeconds,
      boolean pluginMessaging,
      boolean syncEvidence,
      String maintenanceNode,
      int compactAfterEvents,
      int maxJournalSizeMb,
      long tombstoneRetentionHours,
      long noticeRetentionHours,
      int maxDedupEntries) {

    public static final String PUNISH_LOCAL = "local";
    public static final String PUNISH_TARGET_SERVER = "target-server";
    public static final String PUNISH_ALL = "all";
    public static final String DEFAULT_SHARED_DIRECTORY = "network-sync";

    public Network {
      nodeId = blankTo(nodeId, "node-1");
      proxyServerName = blankTo(proxyServerName, nodeId);
      secret = secret == null ? "" : secret;
      sharedDirectory = blankTo(sharedDirectory, DEFAULT_SHARED_DIRECTORY);
      punishRouting = blankTo(punishRouting, PUNISH_LOCAL).trim().toLowerCase(java.util.Locale.ROOT);
      if (!PUNISH_LOCAL.equals(punishRouting)
          && !PUNISH_TARGET_SERVER.equals(punishRouting)
          && !PUNISH_ALL.equals(punishRouting)) {
        punishRouting = PUNISH_LOCAL;
      }
      maintenanceNode = maintenanceNode == null ? "" : maintenanceNode.trim();
    }

    /** Safe disabled defaults used when the {@code network} section is absent. */
    public static Network defaults() {
      return new Network(
          false,
          "node-1",
          "node-1",
          "",
          DEFAULT_SHARED_DIRECTORY,
          5,
          15,
          60,
          120,
          true,
          true,
          true,
          PUNISH_LOCAL,
          true,
          60,
          120,
          true,
          true,
          "",
          500,
          16,
          168L,
          24L,
          20000);
    }

    /** True when cross-server maintenance is delegated to a single designated node. */
    public boolean maintenanceAllowedOnThisNode() {
      return maintenanceNode.isBlank() || maintenanceNode.equalsIgnoreCase(nodeId);
    }
  }

  /**
   * Minecraft Java 1.21.6+ native custom dialog (form) support. Enhancement layer, disabled by
   * default. Requires a Paper-family server exposing the {@code io.papermc.paper.dialog} API
   * (Paper 1.21.7+) and a Java client running protocol 1.21.6+ (771+).
   */
  public record NativeForms(
      boolean enabled,
      int callbackLifetimeMinutes,
      int callbackMaxUses,
      int submitCooldownMillis,
      int minClientProtocol,
      int textInputWidth,
      int inputMaxChars,
      boolean multilineDetail,
      int detailMaxLines,
      int detailHeight,
      int bodyMaxChars,
      int menuColumns,
      int listPageSize) {

    public NativeForms {
      callbackLifetimeMinutes = clamp(callbackLifetimeMinutes, 1, 120);
      callbackMaxUses = clamp(callbackMaxUses, 1, 64);
      submitCooldownMillis = clamp(submitCooldownMillis, 200, 10_000);
      minClientProtocol = clamp(minClientProtocol, 1, 5_000);
      textInputWidth = clamp(textInputWidth, 100, 1_024);
      inputMaxChars = clamp(inputMaxChars, 16, 1_024);
      detailMaxLines = clamp(detailMaxLines, 1, 32);
      detailHeight = clamp(detailHeight, 32, 512);
      bodyMaxChars = clamp(bodyMaxChars, 100, 2_000);
      menuColumns = clamp(menuColumns, 1, 6);
      listPageSize = clamp(listPageSize, 1, 24);
    }

    /** Safe defaults used when the {@code native-forms} section is absent. */
    public static NativeForms defaults() {
      return new NativeForms(
          false, 15, 8, 1500, 771, 320, 256, true, 4, 72, 600, 2, 8);
    }

    private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
    }
  }

  private static String blankTo(String value, String fallback) {

    return value == null || value.isBlank() ? fallback : value;
  }
}
