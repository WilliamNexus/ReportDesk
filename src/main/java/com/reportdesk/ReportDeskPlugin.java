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

package com.reportdesk;

import com.reportdesk.api.CategoryProvider;
import com.reportdesk.api.EvidenceProvider;
import com.reportdesk.api.ReportDeskAPI;
import com.reportdesk.api.SubmitInterceptor;
import com.reportdesk.api.VerdictAdvisor;
import com.reportdesk.api.impl.ReportDeskApiImpl;
import com.reportdesk.command.ReportCommand;
import com.reportdesk.command.ReportsCommand;
import com.reportdesk.config.BukkitConfigSource;
import com.reportdesk.config.ConfigLoader;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.AuditEntry;
import com.reportdesk.core.CategoryRegistry;
import com.reportdesk.core.InputValidator;
import com.reportdesk.core.RateLimiter;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportRepository;
import com.reportdesk.core.ReportSubmissionService;
import com.reportdesk.gui.GuiClickListener;
import com.reportdesk.gui.GuiService;
import com.reportdesk.service.BedrockFormBridge;
import com.reportdesk.i18n.MessageKeys;
import com.reportdesk.i18n.Messages;
import com.reportdesk.listener.BlockBreakEvidenceListener;
import com.reportdesk.listener.ChatEvidenceListener;
import com.reportdesk.listener.ChatInputListener;
import com.reportdesk.listener.MovementEvidenceListener;
import com.reportdesk.listener.PlayerSessionListener;
import com.reportdesk.service.AutoDetectService;
import com.reportdesk.service.ChatInputService;
import com.reportdesk.service.ConfigEditService;
import com.reportdesk.service.EvidenceService;
import com.reportdesk.service.MaintenanceService;
import com.reportdesk.service.MetricsService;
import com.reportdesk.service.NotificationService;
import com.reportdesk.service.PendingNoticeService;
import com.reportdesk.service.PostProcessService;
import com.reportdesk.service.PunishmentService;
import com.reportdesk.service.ReportService;
import com.reportdesk.service.ReportViewService;
import com.reportdesk.service.HealthMetricsService;
import com.reportdesk.service.WatchlistService;
import com.reportdesk.service.WebhookService;
import com.reportdesk.web.WebApiServer;
import com.reportdesk.storage.AuditStorage;
import com.reportdesk.storage.FileStorage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * ReportDesk entry point.
 *
 * <p>Only the base reporting workflow, GUI and command listeners are always registered. The
 * optional evidence layer (block-break, movement, chat capture) is registered only when its own
 * switch is enabled in config.yml.
 */
public final class ReportDeskPlugin extends JavaPlugin implements ReportDeskAPI {

  private volatile PluginConfig config;

  private volatile Messages messages;

  private volatile InputValidator validator;

  private volatile RateLimiter rateLimiter;

  private volatile ReportSubmissionService submissionService;

  private ReportRepository repository;

  private FileStorage storage;

  private AuditStorage auditStorage;

  private EvidenceService evidence;

  private NotificationService notification;

  private com.reportdesk.service.NotificationChannelRegistry notificationChannelRegistry;

  private com.reportdesk.service.PunishmentChannelRegistry punishmentChannelRegistry;

  private PendingNoticeService offlineNotices;

  private WatchlistService watchlist;

  private HealthMetricsService healthMetrics;

  private ConfigEditService configEditor;

  private WebhookService webhook;

  private PunishmentService punishment;

  private PostProcessService postProcess;

  private com.reportdesk.util.TaskScheduler taskScheduler;

  private ChatInputService chatInput;

  private ReportService reportService;

  private volatile com.reportdesk.service.NetworkService networkService;

  private com.reportdesk.core.ReportAssignmentService assignmentService;

  private AutoDetectService autoDetect;

  private MaintenanceService maintenance;

  private GuiService gui;

  private ReportViewService view;

  private BedrockFormBridge bedrockBridge;

  private com.reportdesk.service.BedrockFormService bedrockForm;

  private com.reportdesk.service.NativeDialogBridge nativeFormBridge;

  private com.reportdesk.service.NativeFormService nativeForm;

  private volatile WebApiServer webApiServer;

  // Public integration API. Created in onEnable, registered with ServicesManager so other
  // plugins can discover it without a compile-time dependency on this implementation class.
  private volatile ReportDeskApiImpl api;

  private com.reportdesk.service.GenericRegistry<SubmitInterceptor> submitInterceptors;

  private com.reportdesk.service.GenericRegistry<CategoryProvider> categoryProviders;

  private com.reportdesk.service.GenericRegistry<EvidenceProvider> evidenceProviders;

  private com.reportdesk.service.GenericRegistry<VerdictAdvisor> verdictAdvisors;

  /** Shared across listener rebuilds so a config reload cannot log out browser sessions. */
  private volatile com.reportdesk.web.WebAuth webAuth;

  /** Temporary admin password notice, kept in memory so admins joining later still see it. */
  private volatile com.reportdesk.web.WebBootstrapNotice webBootstrapNotice;

  private MetricsService metricsService;

  private com.reportdesk.service.UpdateService updateService;

  private com.reportdesk.i18n.PlayerLanguageResolver playerLanguageResolver;

  /** Command instances kept as fields so the quit listener can drop their per-player state. */
  private com.reportdesk.command.ReportCommand reportCommand;

  private com.reportdesk.command.ReportsCommand reportsCommand;

  /** Per-language message caches; keyed by bundled language code. Immutable, thread-safe. */
  private final java.util.concurrent.ConcurrentHashMap<String, Messages> languageCache =
      new java.util.concurrent.ConcurrentHashMap<>();

  private final List<Listener> evidenceListeners = new ArrayList<>();

  private BukkitTask chatExpiryTask;

  private BukkitTask maintenanceTask;

  private BukkitTask autoDetectTask;

  private BukkitTask overdueTask;

  private BukkitTask slaWeeklyTask;

  @Override
  public void onEnable() {

    saveDefaultResources();

    loadConfiguration();

    repository = new ReportRepository();

    storage = new FileStorage(getDataFolder().toPath(), config.storage(), this::warning);

    // The storage object is always enabled; plugin.audit() checks the live

    // config switch so /reports reload can toggle auditing without recreating

    // the executor.

    auditStorage =
        new AuditStorage(
            getDataFolder().toPath(),
            true,
            config.storage().shutdownTimeoutSeconds(),
            this::warning);

    rebuildCoreServices();

    evidence = new EvidenceService(this);

    webhook = new WebhookService(this);

    offlineNotices = new PendingNoticeService(this);

    watchlist = new WatchlistService(this);

    healthMetrics = new HealthMetricsService(this);

    configEditor = new ConfigEditService(this);

    taskScheduler = new com.reportdesk.util.TaskScheduler(this);

    notification = new NotificationService(this);

    notificationChannelRegistry =
        new com.reportdesk.service.NotificationChannelRegistry(
            java.util.logging.Logger.getLogger("ReportDesk"));

    punishmentChannelRegistry =
        new com.reportdesk.service.PunishmentChannelRegistry(
            java.util.logging.Logger.getLogger("ReportDesk"));

    initializeApi();

    punishment = new PunishmentService(this);

    postProcess = new PostProcessService(this);

    chatInput = new ChatInputService(this);

    autoDetect = new AutoDetectService(this, evidence);

    maintenance = new MaintenanceService(this);

    reportService = new ReportService(this);

    networkService = new com.reportdesk.service.NetworkService(this);

    assignmentService =
        new com.reportdesk.core.ReportAssignmentService(this.repository, java.time.Clock.systemUTC());

    gui = new GuiService(this);

    view = new ReportViewService(this);

    // Bedrock Forms enhancement layer (default off). The bridge probes Geyser/Floodgate/Cumulus
    // reflectively; it reports "unavailable" on plain Java servers and all calls no-op.
    bedrockBridge = new BedrockFormBridge();

    bedrockForm = new com.reportdesk.service.BedrockFormService(this, bedrockBridge);

    getLogger()
        .info(
            "Bedrock forms bridge: backend="
                + bedrockBridge.backend()
                + ", available="
                + bedrockBridge.available());

    // Java 1.21.6+ native dialog form enhancement layer (default off). Pure reflection bridge:
    // never links Paper Dialog or server Adventure classes at compile time, so Spigot 1.20.1 and
    // Paper 1.20.x stay fully compatible and fall back to the Inventory GUI.
    nativeFormBridge = new com.reportdesk.service.NativeDialogBridge(getLogger());
    nativeForm = new com.reportdesk.service.NativeFormService(this, nativeFormBridge);

    getLogger()
        .info(
            "Java native dialog bridge: available="
                + nativeFormBridge.available()
                + ", detail="
                + nativeFormBridge.statusDetail());

    // Per-player language detection: resolve on join, serve cached Messages per player. The
    // 12 bundled languages are pre-warmed asynchronously so the first join never pays file IO.
    playerLanguageResolver = new com.reportdesk.i18n.PlayerLanguageResolver();

    warmLanguageCache();

    // Created before the listeners so a join during enable can never see a null service; the
    // network request itself is only started once the rest of the plugin is ready.
    updateService = new com.reportdesk.service.UpdateService(this);

    registerPermissions();

    registerCommands();

    registerBaseListeners();

    applyEvidenceListeners();

    scheduleTasks();

    CompletableFuture<Void> initialDataLoad = loadData();

    // Cross-server mode starts only after local storage seeding finished, and only on the main
    // thread (Bukkit messenger/task registration). With network.enabled=false this is a no-op.
    initialDataLoad.thenRun(
        () -> {
          try {
            Bukkit.getScheduler()
                .runTask(
                    this,
                    () -> {
                      if (networkService != null) {
                        networkService.reconfigure(config.network());
                      }
                    });
          } catch (RuntimeException exception) {
            warning("Could not start network service: " + exception.getMessage());
          }
        });

    offlineNotices.load();

    watchlist.load();

    configEditor.load();

    startWebApi();

    startMetrics();

    startUpdateCheck();

    getLogger()
        .info(
            "ReportDesk enabled with "
                + config.categories().size()
                + " categories; evidence layer "
                + (config.evidence().enabled() ? "enabled" : "disabled")
                + "; server core: "
                + com.reportdesk.util.ServerCoreDetector.label(
                    com.reportdesk.util.ServerCoreDetector.detect()));
  }

  @Override
  public void onDisable() {

    try {
      getServer().getServicesManager().unregister(ReportDeskAPI.class, this);
    } catch (Throwable ignored) {
      // Server tearing down; nothing to unregister.
    }

    if (webApiServer != null) {

      webApiServer.stop();

      webApiServer = null;
    }

    if (webAuth != null) {
      webAuth.invalidateAll();
      webAuth = null;
    }

    if (metricsService != null) {

      metricsService.shutdown();

      metricsService = null;
    }

    if (updateService != null) {

      updateService.shutdown();

      updateService = null;
    }

    cancelTasks();

    if (networkService != null) {

      networkService.shutdown();

      networkService = null;
    }

    if (chatInput != null) {

      chatInput.clear();
    }

    if (evidence != null) {

      evidence.shutdown();
    }

    if (reportService != null && repository != null) {

      // Persist the pending write-ahead log into reports.json before the

      // storage executor is torn down, so the on-disk state is clean.

      reportService.flush();
    }

    if (offlineNotices != null) {

      offlineNotices.save();
    }

    if (watchlist != null) {

      watchlist.save();
    }

    if (auditStorage != null) {

      auditStorage.shutdown();
    }

    if (storage != null) {

      storage.shutdown();
    }
  }

  // ---------------------------------------------------------------------

  // Lifecycle helpers

  // ---------------------------------------------------------------------

  /** Builds the public API object, its extension registries and the Bukkit service registration. */
  private void initializeApi() {
    java.util.logging.Logger apiLogger = java.util.logging.Logger.getLogger("ReportDesk");
    this.submitInterceptors =
        new com.reportdesk.service.GenericRegistry<>(
            SubmitInterceptor::id, apiLogger, "submit-interceptor");
    this.categoryProviders =
        new com.reportdesk.service.GenericRegistry<>(
            CategoryProvider::id, apiLogger, "category-provider");
    this.evidenceProviders =
        new com.reportdesk.service.GenericRegistry<>(
            EvidenceProvider::id, apiLogger, "evidence-provider");
    this.verdictAdvisors =
        new com.reportdesk.service.GenericRegistry<>(
            VerdictAdvisor::id, apiLogger, "verdict-advisor");

    this.api = new ReportDeskApiImpl(this);

    getServer()
        .getServicesManager()
        .register(ReportDeskAPI.class, api, this, org.bukkit.plugin.ServicePriority.Normal);
  }

  private void saveDefaultResources() {

    saveDefaultConfig();

    ensureConfigDefaults();

    saveResourceIfMissing("lang/zh_CN.yml");

    saveResourceIfMissing("lang/en_US.yml");

    saveResourceIfMissing("lang/pt_BR.yml");

    saveResourceIfMissing("lang/es_ES.yml");

    saveResourceIfMissing("lang/ru_RU.yml");

    saveResourceIfMissing("lang/de_DE.yml");

    saveResourceIfMissing("lang/fr_FR.yml");

    saveResourceIfMissing("lang/tr_TR.yml");

    saveResourceIfMissing("lang/pl_PL.yml");

    saveResourceIfMissing("lang/ja_JP.yml");

    saveResourceIfMissing("lang/ko_KR.yml");

    saveResourceIfMissing("lang/zh_TW.yml");
  }

  private void saveResourceIfMissing(String resourcePath) {

    Path target = getDataFolder().toPath().resolve(resourcePath);

    if (Files.isRegularFile(target)) {

      return;
    }

    try {

      saveResource(resourcePath, false);

    } catch (IllegalArgumentException exception) {

      getLogger()
          .warning("Bundled resource " + resourcePath + " is missing: " + exception.getMessage());
    }
  }

  /**
   * Existing installations keep their old config.yml, which may predate a whole section. Add only
   * the missing keys so upgrades work without wiping operator edits: the browser console
   * ({@code web-api}) and the startup update check ({@code update-check}) both fall back to safe
   * defaults when absent, but an operator can only discover a key that is actually written out.
   * This is the same startup file IO the plugin already does for saveDefaultConfig().
   */
  private void ensureConfigDefaults() {
    File file = new File(getDataFolder(), "config.yml");
    if (!file.isFile()) {
      return;
    }

    YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

    boolean changed =
        applyDefaults(
            yaml,
            "web-api",
            new Object[][] {
              {"enabled", Boolean.TRUE},
              {"bind", "127.0.0.1"},
              {"port", 8888},
              {"sse-enabled", Boolean.TRUE},
              {"sse-heartbeat-seconds", 25},
              {"token-ttl-minutes", 480},
              {"rate-limit-per-minute", 120},
              {"login-limit-per-minute", 10},
              {"max-body-bytes", 65536},
              {"page-size", 20},
              {"snapshot-limit", 1000},
              {"accounts", new LinkedHashMap<String, Object>()}
            });

    changed |=
        applyDefaults(
            yaml,
            "update-check",
            new Object[][]             {
              {"enabled", Boolean.TRUE},
              {"endpoint", PluginConfig.UpdateCheck.DEFAULT_ENDPOINT},
              {"timeout-seconds", PluginConfig.UpdateCheck.DEFAULT_TIMEOUT_SECONDS},
              {"notify-admins", Boolean.TRUE}
            });

    changed |= applyDefaults(yaml, "network", networkDefaultPairs());
    changed |= applyDefaults(yaml, "native-forms", nativeFormDefaultPairs());

    if (changed) {
      try {
        yaml.save(file);
      } catch (IOException exception) {
        warning("Could not add missing defaults to config.yml: " + exception.getMessage());
      }
    }
  }

  private Object[][] networkDefaultPairs() {
    PluginConfig.Network defaults = PluginConfig.Network.defaults();
    return new Object[][] {
      {"enabled", defaults.enabled()},
      {"node-id", ""},
      {"proxy-server-name", ""},
      {"secret", ""},
      {"shared-directory", defaults.sharedDirectory()},
      {"sync-interval-seconds", defaults.syncIntervalSeconds()},
      {"heartbeat-interval-seconds", defaults.heartbeatIntervalSeconds()},
      {"node-offline-seconds", defaults.nodeOfflineSeconds()},
      {"clock-skew-seconds", defaults.clockSkewSeconds()},
      {"cross-server-online-check", defaults.crossServerOnlineCheck()},
      {"staff-notifications", defaults.staffNotifications()},
      {"player-notices", defaults.playerNotices()},
      {"punish-routing", defaults.punishRouting()},
      {"cross-server-teleport", defaults.crossServerTeleport()},
      {"teleport-timeout-seconds", defaults.teleportTimeoutSeconds()},
      {"punish-retention-seconds", defaults.punishRetentionSeconds()},
      {"plugin-messaging", defaults.pluginMessaging()},
      {"sync-evidence", defaults.syncEvidence()},
      {"maintenance-node", defaults.maintenanceNode()},
      {"compact-after-events", defaults.compactAfterEvents()},
      {"max-journal-size-mb", defaults.maxJournalSizeMb()},
      {"tombstone-retention-hours", defaults.tombstoneRetentionHours()},
      {"notice-retention-hours", defaults.noticeRetentionHours()},
      {"max-dedup-entries", defaults.maxDedupEntries()}
    };
  }

  private Object[][] nativeFormDefaultPairs() {
    PluginConfig.NativeForms defaults = PluginConfig.NativeForms.defaults();
    return new Object[][] {
      {"enabled", defaults.enabled()},
      {"callback-lifetime-minutes", defaults.callbackLifetimeMinutes()},
      {"callback-max-uses", defaults.callbackMaxUses()},
      {"submit-cooldown-millis", defaults.submitCooldownMillis()},
      {"min-client-protocol", defaults.minClientProtocol()},
      {"text-input-width", defaults.textInputWidth()},
      {"input-max-chars", defaults.inputMaxChars()},
      {"multiline-detail", defaults.multilineDetail()},
      {"detail-max-lines", defaults.detailMaxLines()},
      {"detail-height", defaults.detailHeight()},
      {"body-max-chars", defaults.bodyMaxChars()},
      {"menu-columns", defaults.menuColumns()},
      {"list-page-size", defaults.listPageSize()}
    };
  }

  /** Writes every key of {@code defaults} that the file does not have yet. */
  private boolean applyDefaults(
      YamlConfiguration yaml, String section, Object[][] defaults) {
    boolean changed = false;

    for (Object[] entry : defaults) {
      String path = section + "." + entry[0];
      if (!yaml.isSet(path)) {
        yaml.set(path, entry[1]);
        changed = true;
      }
    }

    return changed;
  }

  /** Creates and starts the browser console once all services are ready. */
  private void startWebApi() {
    if (webApiServer != null) {
      webApiServer.stop();
      webApiServer = null;
    }

    if (config == null || !config.webApi().enabled()) {
      webAuth = null;
      webBootstrapNotice = null;
      deleteBootstrapCredentialsAsync();
      getLogger()
          .info(
              "[web-api] console disabled (web-api.enabled=false); "
                  + "re-enable in game with /reports config set web-api.enabled true");
      return;
    }

    com.reportdesk.web.WebApiConfig webConfig = config.webApi();
    com.reportdesk.web.WebAuth auth =
        webAuth != null ? webAuth : new com.reportdesk.web.WebAuth(webConfig);
    // A reload may have edited accounts or rate limits: apply them without dropping live sessions.
    auth.syncAccounts(webConfig.users());
    auth.syncConfig(webConfig);
    WebApiServer server = new WebApiServer(this, webConfig, auth);
    String generated = server.start();
    webApiServer = server;
    webAuth = auth;

    com.reportdesk.web.WebBootstrapNotice notice =
        com.reportdesk.web.WebBootstrapNotice.of(generated);
    if (notice != null) {
      // A brand-new temporary password: show it once and refresh the credentials file.
      webBootstrapNotice = notice;
      String bind = webConfig.bind();
      String url =
          "http://"
              + ("0.0.0.0".equals(bind) || bind.isBlank() ? "127.0.0.1" : bind)
              + ":"
              + webConfig.port();
      for (String line : notice.consoleLines(url)) {
        getLogger().warning(line);
      }
      writeBootstrapCredentialsAsync(notice, url);
      return;
    }
    if (auth.temporaryAccount()) {
      // Rebuilt with the existing generated password: keep the notice and credentials file,
      // otherwise the password the admin already used would be replaced under them.
      return;
    }
    // Permanent accounts are configured: drop any stale clear-text credentials file.
    webBootstrapNotice = null;
    deleteBootstrapCredentialsAsync();
  }

  /** Returns the current temporary-login notice, or {@code null} when accounts are configured. */
  public com.reportdesk.web.WebBootstrapNotice webBootstrapNotice() {
    return webBootstrapNotice;
  }

  /** Writes the one-time credentials file off the main thread; failures never block startup. */
  private void writeBootstrapCredentialsAsync(
      com.reportdesk.web.WebBootstrapNotice notice, String url) {
    byte[] bytes = notice.credentialsFile(url);
    CompletableFuture.runAsync(
        () -> {
          try {
            Files.write(
                getDataFolder()
                    .toPath()
                    .resolve(com.reportdesk.web.WebBootstrapNotice.CREDENTIALS_FILE),
                bytes);
          } catch (IOException exception) {
            warning("[web-api] cannot write credentials file: " + exception.getMessage());
          }
        });
  }

  /** Removes a stale credentials file once real accounts are configured. */
  private void deleteBootstrapCredentialsAsync() {
    CompletableFuture.runAsync(
        () -> {
          try {
            Files.deleteIfExists(
                getDataFolder()
                    .toPath()
                    .resolve(com.reportdesk.web.WebBootstrapNotice.CREDENTIALS_FILE));
          } catch (IOException exception) {
            warning("[web-api] cannot remove stale credentials file: " + exception.getMessage());
          }
        });
  }

  /**
   * Starts bStats telemetry once the rest of the plugin is ready. The service decides on its own
   * whether to create a client (see {@code metrics.enabled} / {@code metrics.service-id}) and
   * never throws, so telemetry can not affect startup.
   */
  private void startMetrics() {
    metricsService = new MetricsService(this);
    metricsService.start();
  }

  /**
   * Runs the startup update check. The service schedules its own background request, so this call
   * returns immediately and the server start is never delayed by the network.
   */
  private void startUpdateCheck() {
    updateService.start();
  }

  /** Restarts the console after a reload; deferred so the in-flight HTTP response can finish. */
  private void refreshWebApi() {
    Bukkit.getScheduler()
        .runTaskLater(
            this,
            () -> {
              startWebApi();
              getLogger().info("[web-api] configuration reloaded");
            },
            20L);
  }

  public WebApiServer webApi() {
    return webApiServer;
  }

  /** Startup update checker; never {@code null} once the plugin finished enabling. */
  public com.reportdesk.service.UpdateService updates() {
    return updateService;
  }

  /**
   * Loads config.yml and the selected language. Called during startup and by
   *
   * <p>/reports reload. Never touches report storage.
   */
  private void loadConfiguration() {

    reloadConfig();

    PluginConfig loaded = new ConfigLoader(this::warning).load(new BukkitConfigSource(getConfig()));

    this.config = loaded;

    loadMessages(loaded);
  }

  /**
   * Loads the language file for a validated config. Called on startup, on
   *
   * <p>/reports reload and when an in-game edit switches the language.
   */
  private void loadMessages(PluginConfig loaded) {

    Path primary = getDataFolder().toPath().resolve("lang").resolve(loaded.language() + ".yml");

    Path fallback = getDataFolder().toPath().resolve("lang").resolve("en_US.yml");

    if (!Files.isRegularFile(primary)) {

      warning("Language file " + primary.getFileName() + " not found; using en_US.yml");

      primary = fallback;
    }

    this.messages = Messages.load(primary, fallback, this::warning);
  }

  private void rebuildCoreServices() {

    PluginConfig current = config;

    this.validator = new InputValidator(current.validatorSettings());

    this.rateLimiter =
        new RateLimiter(
            current.rateLimitPolicy(), Clock.systemDefaultZone(), ZoneId.systemDefault());

    if (repository != null) {

      this.rateLimiter.seed(repository.all());
    }

    this.submissionService =
        new ReportSubmissionService(
            repository,
            rateLimiter,
            validator,
            current.categoryRegistry(),
            current.submissionSettings(),
            Clock.systemDefaultZone());
  }

  /**
   * Pre-warms the per-language {@link Messages} cache by loading all bundled language files on a
   * background thread, so the first player join that needs a specific language never blocks the
   * main thread on file IO. Called on enable and re-called after a reload that changes the
   * language. The cache is rebuilt from the current config's default language plus every bundled
   * language; a failure to read one file just leaves that entry missing (lookups then fall back
   * to the default).
   */
  private void warmLanguageCache() {

    languageCache.clear();

    Path langDir = getDataFolder().toPath().resolve("lang");

    Path fallback = langDir.resolve("en_US.yml");

    Bukkit.getScheduler().runTaskAsynchronously(
        this,
        () -> {
          for (String code : com.reportdesk.i18n.PlayerLanguageResolver.SUPPORTED) {

            Path primary = langDir.resolve(code + ".yml");

            if (!Files.isRegularFile(primary)) {

              continue;
            }

            try {

              languageCache.put(code, Messages.load(primary, fallback, this::warning));

            } catch (RuntimeException exception) {

              warning("Failed to pre-load language " + code + ": " + exception.getMessage());
            }
          }
        });
  }

  private CompletableFuture<Void> loadData() {

    return storage
        .loadReports()
        .whenComplete(
            (loaded, throwable) -> {
              if (throwable != null) {

                warning("Failed to load reports: " + rootMessage(throwable));

                repository.seed(List.of());

                return;
              }

              repository.seed(loaded);

              rateLimiter.seed(loaded);

              getLogger().info("Loaded " + loaded.size() + " reports");
            })
        .thenApply(ignored -> null);
  }

  public void reloadAll() {

    PluginConfig previous = config;

    loadConfiguration();

    PluginConfig updated = config;

    if (!previous.storage().directory().equals(updated.storage().directory())) {

      warning("storage.directory changed; a server restart is required to move existing data");
    }

    // A reload may have changed the default language or the bundled lang files; re-warm the
    // per-language cache so player lookups keep serving the freshest translations.
    warmLanguageCache();

    rebuildCoreServices();

    reconfigureNetwork();

    applyEvidenceListeners();

    scheduleTasks();

    if (configEditor != null) {

      configEditor.load();
    }

    refreshWebApi();

    if (metricsService != null) {

      metricsService.reload();
    }

    if (updateService != null) {

      updateService.reload();
    }
  }

  /**
   * Applies an already validated config. Used by the in-game editor after it
   *
   * <p>has confirmed the value; no file is read here, so it is safe on the main
   *
   * <p>thread.
   */
  public void applyConfig(PluginConfig updated) {

    applyConfig(updated, false);
  }

  /**
   * Applies a validated config, optionally rebuilding the browser console.
   *
   * <p>The online editor passes {@code webConfigChanged=true} when the edited key lives under
   * {@code web-api.*}. The running {@link WebApiServer} captures its settings at construction, so
   * a live edit would otherwise only change {@code config.yml} on disk without affecting the
   * listener. Deferring the rebuild keeps the in-flight HTTP response intact.
   */
  public void applyConfig(PluginConfig updated, boolean webConfigChanged) {

    if (updated == null) {

      return;
    }

    PluginConfig previous = config;

    this.config = updated;

    if (previous == null || !previous.language().equals(updated.language())) {

      loadMessages(updated);

      // The default language changed; re-warm so per-player caches reflect the new default.
      warmLanguageCache();
    }

    rebuildCoreServices();

    reconfigureNetwork();

    applyEvidenceListeners();

    scheduleTasks();

    if (webConfigChanged) {

      refreshWebApi();
    }

    if (metricsService != null) {

      metricsService.reload();
    }

    if (updateService != null) {

      updateService.reload();
    }
  }

  private void reconfigureNetwork() {
    if (networkService == null) {
      return;
    }
    if (com.reportdesk.util.PrimaryThread.isPrimaryThread()) {
      networkService.reconfigure(config.network());
    } else if (taskScheduler != null) {
      taskScheduler.mainTask(() -> {
        if (networkService != null) {
          networkService.reconfigure(config.network());
        }
      });
    }
  }

  private void registerPermissions() {

    permission("reportdesk.report", "Create player reports", PermissionDefault.TRUE);

    permission("reportdesk.admin", "Access the ReportDesk admin workflow", PermissionDefault.OP);

    permission("reportdesk.admin.close", "Close and reopen reports", PermissionDefault.OP);

    permission("reportdesk.admin.assign", "Assign and transfer reports between admins",
        PermissionDefault.OP);

    permission("reportdesk.admin.delete", "Delete and purge reports", PermissionDefault.OP);

    permission("reportdesk.notify", "Receive new report notifications", PermissionDefault.OP);

    permission(
        "reportdesk.watch", "Follow players with the report watchlist", PermissionDefault.OP);

    permission("reportdesk.evidence", "Read captured evidence", PermissionDefault.OP);

    permission("reportdesk.reload", "Reload ReportDesk", PermissionDefault.OP);

    permission(
        "reportdesk.config", "View and edit ReportDesk settings in game", PermissionDefault.OP);

    permission("reportdesk.bypass.limits", "Bypass report limits", PermissionDefault.FALSE);

    permission(
        "reportdesk.bypass.evidence", "Excluded from evidence capture", PermissionDefault.FALSE);
  }

  private void permission(String name, String description, PermissionDefault defaultValue) {

    if (Bukkit.getPluginManager().getPermission(name) != null) {

      return;
    }

    Bukkit.getPluginManager().addPermission(new Permission(name, description, defaultValue));
  }

  private void registerCommands() {

    this.reportCommand = new ReportCommand(this);

    this.reportsCommand = new ReportsCommand(this);

    ReportCommand reportCommand = this.reportCommand;

    ReportsCommand reportsCommand = this.reportsCommand;

    com.reportdesk.command.CommandRegistrar.register(
        this,
        "report",
        reportCommand,
        reportCommand,
        List.of("rdreport", "jb"),
        "Open the report desk or report a player.",
        "/report [player] [category] [details...]");

    com.reportdesk.command.CommandRegistrar.register(
        this,
        "reports",
        reportsCommand,
        reportsCommand,
        List.of("reportdesk", "rd"),
        "Manage player reports.",
        "/reports help");

    // Keep plugin.yml-declared aliases working even when they were not

    // installed by the descriptor, and set executors when they were.

    for (String alias : List.of("rdreport", "jb")) {

      PluginCommand command = com.reportdesk.command.CommandRegistrar.findCommand(this, alias);

      if (command != null && command.getExecutor() != reportCommand) {

        command.setExecutor(reportCommand);

        command.setTabCompleter(reportCommand);
      }
    }

    for (String alias : List.of("reportdesk", "rd")) {

      PluginCommand command = com.reportdesk.command.CommandRegistrar.findCommand(this, alias);

      if (command != null && command.getExecutor() != reportsCommand) {

        command.setExecutor(reportsCommand);

        command.setTabCompleter(reportsCommand);
      }
    }
  }

  private void registerBaseListeners() {

    getServer().getPluginManager().registerEvents(new ChatInputListener(this), this);

    getServer().getPluginManager().registerEvents(new PlayerSessionListener(this), this);

    getServer().getPluginManager().registerEvents(new GuiClickListener(gui), this);
  }

  /**
   * Rebuilds the optional listeners from the current config. When an
   *
   * <p>enhancement is disabled, no listener for it is registered at all.
   */
  private void applyEvidenceListeners() {

    for (Listener listener : new ArrayList<>(evidenceListeners)) {

      HandlerList.unregisterAll(listener);
    }

    evidenceListeners.clear();

    if (!config.evidence().enabled()) {

      return;
    }

    if (config.evidence().blockBreak().enabled()) {

      registerEvidenceListener(new BlockBreakEvidenceListener(this));
    }

    if (config.evidence().movement().enabled()) {

      registerEvidenceListener(new MovementEvidenceListener(this));
    }

    if (config.evidence().captureChatLog()) {

      registerEvidenceListener(new ChatEvidenceListener(this));
    }

    // Optional GUI entry via marked head/item (roadmap R3): not registered at all when off.
    if (config.gui().reportEntryHeadEnabled()) {

      registerEvidenceListener(new com.reportdesk.listener.ReportEntryHeadListener(this));
    }
  }

  private void registerEvidenceListener(Listener listener) {

    getServer().getPluginManager().registerEvents(listener, this);

    evidenceListeners.add(listener);
  }

  private void scheduleTasks() {

    cancelTasks();

    chatExpiryTask = Bukkit.getScheduler().runTaskTimer(this, () -> chatInput.expire(), 20L, 20L);

    int maintenanceMinutes = config.reports().maintenanceIntervalMinutes();

    long maintenanceTicks = Math.max(20L * 60L, maintenanceMinutes * 60L * 20L);

    maintenanceTask =
        Bukkit.getScheduler()
            .runTaskTimerAsynchronously(
                this,
                () -> {
                  try {

                    if (networkService != null && !networkService.allowsMaintenance()) {
                      return;
                    }

                    // Bound native-form cooldown state left behind by abnormal disconnects.
                    // Single switch check at the maintenance cadence; zero work when disabled.
                    if (config.nativeForms().enabled() && nativeForm != null) {
                      nativeForm
                          .guards()
                          .pruneCooldowns(
                              System.currentTimeMillis(),
                              config.nativeForms().callbackLifetimeMinutes() * 60_000L);
                    }

                    maintenance
                        .runOnce()
                        .whenComplete(
                            (result, throwable) -> {
                              if (throwable != null) {

                                warning("Maintenance task failed: " + rootMessage(throwable));

                              } else if (result != null && result.changed()) {

                                getLogger()
                                    .info(
                                        "Maintenance: auto-closed "
                                            + result.autoClosed()
                                            + ", purged reports "
                                            + result.purgedReports()
                                            + ", evidence "
                                            + result.purgedEvidence()
                                            + ", audit files "
                                            + result.purgedAudit());
                              }
                            });

                  } catch (RuntimeException exception) {

                    warning("Maintenance task failed: " + exception.getMessage());
                  }
                },
                maintenanceTicks,
                maintenanceTicks);

    PluginConfig.Priority priority = config.reports().priority();

    if (priority.enabled() && priority.overdueAlertEnabled()) {

      long overdueTicks = Math.max(20L * 60L, priority.overdueCheckMinutes() * 60L * 20L);

      overdueTask =
          Bukkit.getScheduler()
              .runTaskTimerAsynchronously(
                  this,
                  () -> {
                    try {

                      if (networkService != null && !networkService.allowsMaintenance()) {
                        return;
                      }

                      maintenance
                          .alertOverdue()
                          .whenComplete(
                              (count, throwable) -> {
                                if (throwable != null) {

                                  warning("Overdue check failed: " + rootMessage(throwable));

                                } else if (count != null && count > 0) {

                                  getLogger()
                                      .info("Sent overdue alerts for " + count + " report(s)");
                                }
                              });

                    } catch (RuntimeException exception) {

                      warning("Overdue check failed: " + exception.getMessage());
                    }
                  },
                  overdueTicks,
                  overdueTicks);
    }

    PluginConfig.AutoDetect auto = config.evidence().autoDetect();

    if (config.evidence().enabled()
        && auto.enabled()
        && (config.evidence().blockBreak().enabled() || auto.chatSpamEnabled())) {

      long autoTicks = Math.max(20L, auto.checkIntervalSeconds() * 20L);

      autoDetectTask =
          Bukkit.getScheduler()
              .runTaskTimerAsynchronously(
                  this,
                  () -> {
                    try {

                      autoDetect.check();

                    } catch (RuntimeException exception) {

                      warning("Auto-detection task failed: " + exception.getMessage());
                    }
                  },
                  autoTicks,
                  autoTicks);
    }

    PluginConfig.Sla sla = config.notifications().sla();

    if (sla.weeklyEnabled() && config.notifications().webhook().enabled()) {

      long slaWeeklyTicks =
          Math.max(20L * 60L, (long) sla.weeklyIntervalHours() * 60L * 60L * 20L);

      slaWeeklyTask =
          Bukkit.getScheduler()
              .runTaskTimerAsynchronously(
                  this,
                  () -> {
                    try {

                      if (networkService != null && !networkService.allowsMaintenance()) {
                        return;
                      }

                      maintenance
                          .pushSlaWeekly()
                          .whenComplete(
                              (ignored, throwable) -> {
                                if (throwable != null) {

                                  warning("SLA weekly push failed: " + rootMessage(throwable));
                                }
                              });

                    } catch (RuntimeException exception) {

                      warning("SLA weekly push failed: " + exception.getMessage());
                    }
                  },
                  slaWeeklyTicks,
                  slaWeeklyTicks);
    }
  }

  private void cancelTasks() {

    cancelTask(chatExpiryTask);

    cancelTask(maintenanceTask);

    cancelTask(autoDetectTask);

    cancelTask(overdueTask);

    cancelTask(slaWeeklyTask);

    chatExpiryTask = null;

    maintenanceTask = null;

    autoDetectTask = null;

    overdueTask = null;

    slaWeeklyTask = null;
  }

  private void cancelTask(BukkitTask task) {

    if (task != null) {

      task.cancel();
    }
  }

  // ---------------------------------------------------------------------

  // Shared services / helpers used by commands, GUI and services

  // ---------------------------------------------------------------------

  public PluginConfig config() {

    return config;
  }

  public Messages messages() {

    return messages;
  }

  /**
   * The messages a given sender should see. For a player, when per-player detection is enabled and
   * the player's client language was resolved on join, returns that player's language cache;
   * otherwise (console, unsupported or undetectable language, detection off) the server default.
   *
   * <p>Pure in-memory and self-healing: it reads the {@code languageCache} and re-probes the
   * client language on a throttled basis when no language is cached yet, so a locale packet that
   * arrived after join is picked up on the first command or GUI open. It never performs file IO on
   * the calling (main) thread.
   */
  public Messages messagesFor(CommandSender sender) {

    if (sender instanceof Player player && config().languageSettings().perPlayerEnabled()) {

      String language =
          playerLanguageResolver.resolveIfStale(
              player, config().languageSettings().detectJava());

      if (language != null) {

        Messages cached = languageCache.get(language);

        if (cached != null) {

          return cached;
        }
      }
    }

    return messages;
  }

  /** Reflective bridge + resolver for per-player client language detection. */
  public com.reportdesk.i18n.PlayerLanguageResolver playerLanguage() {

    return playerLanguageResolver;
  }

  /** The /report command instance, kept accessible so the quit listener can drop its per-player state. */
  public com.reportdesk.command.ReportCommand reportCommand() {

    return reportCommand;
  }

  /** The /reports command instance, kept accessible so the quit listener can drop its per-player state. */
  public com.reportdesk.command.ReportsCommand reportsCommand() {

    return reportsCommand;
  }

  public InputValidator validator() {

    return validator;
  }

  public RateLimiter rateLimiter() {

    return rateLimiter;
  }

  public ReportRepository repository() {

    return repository;
  }

  public ReportSubmissionService submissionService() {

    return submissionService;
  }

  public FileStorage storage() {

    return storage;
  }

  /** Cross-server (群组服) coordinator; never null once onEnable assigned it. */
  public com.reportdesk.service.NetworkService network() {
    return networkService;
  }

  /** Read-only {@code /reports metrics} aggregation (roadmap R1); stateless beyond its TTL cache. */
  public HealthMetricsService healthMetrics() {

    return healthMetrics;
  }

  /**
   * Persists a local report modification asynchronously and publishes it to the cluster journal
   * when network mode is active. Remote-merged reports must call {@link FileStorage#saveReport}
   * directly to avoid publishing loops.
   */
  public CompletableFuture<Void> persistReport(Report report) {
    CompletableFuture<Void> future = storage.saveReport(report);
    if (networkService != null) {
      networkService.onLocalReportSaved(report, future);
    }
    return future;
  }

  /** Persists a local report deletion and publishes a cross-server delete tombstone. */
  public CompletableFuture<Void> persistDelete(long reportId) {
    long deletedAt = System.currentTimeMillis();
    CompletableFuture<Void> future = storage.deleteReport(reportId);
    if (networkService != null) {
      networkService.onLocalReportDeleted(reportId, deletedAt);
    }
    return future;
  }

  public AuditStorage auditStorage() {

    return auditStorage;
  }

  /**
   * Runs the task on the main/global scheduler. Silently drops the task when the plugin is
   * already disabled (shutdown race), matching how the command layer guards its callbacks.
   */
  public void runOnMain(Runnable task) {

    if (!isEnabled()) {

      return;
    }

    try {

      org.bukkit.Bukkit.getScheduler().runTask(this, task);

    } catch (RuntimeException exception) {

      warning("Could not run scheduled callback: " + exception.getMessage());
    }
  }

  public EvidenceService evidence() {

    return evidence;
  }

  /** SPI registry for third-party notification channels; register channels here. */
  public com.reportdesk.service.NotificationChannelRegistry notificationChannelRegistry() {

    return notificationChannelRegistry;
  }

  /** SPI registry for third-party punishment channels; register channels here. */
  public com.reportdesk.service.PunishmentChannelRegistry punishmentChannelRegistry() {

    return punishmentChannelRegistry;
  }

  /** Region-aware scheduler adapter; on Folia routes entity-bound tasks to the owning thread. */
  public com.reportdesk.util.TaskScheduler taskScheduler() {

    return taskScheduler;
  }

  public NotificationService notification() {

    return notification;
  }

  public PendingNoticeService offlineNotices() {

    return offlineNotices;
  }

  public WatchlistService watchlist() {

    return watchlist;
  }

  public ConfigEditService configEditor() {

    return configEditor;
  }

  public WebhookService webhook() {

    return webhook;
  }

  public PunishmentService punishment() {

    return punishment;
  }

  public PostProcessService postProcess() {

    return postProcess;
  }

  public ChatInputService chatInput() {

    return chatInput;
  }

  public ReportService reportService() {

    return reportService;
  }

  /** Pure assign/transfer rules; the Bukkit layer (ReportService) adds persistence and audits. */
  public com.reportdesk.core.ReportAssignmentService assignmentService() {

    return assignmentService;
  }

  public AutoDetectService autoDetect() {

    return autoDetect;
  }

  public MaintenanceService maintenance() {

    return maintenance;
  }

  public GuiService gui() {

    return gui;
  }

  public ReportViewService view() {

    return view;
  }

  /** Reflective bridge to the GeyserMC Cumulus form stack; reports unavailable on plain Java. */
  public BedrockFormBridge bedrockBridge() {

    return bedrockBridge;
  }

  /** Bedrock form dispatch layer for Bedrock clients joining through Geyser + Floodgate. */
  public com.reportdesk.service.BedrockFormService bedrockForm() {

    return bedrockForm;
  }

  /** Native Java 1.21.6+ custom dialog dispatch layer (default off; falls back to GUI/text). */
  public com.reportdesk.service.NativeFormService nativeForm() {

    return nativeForm;
  }

  /**
   * Static entry point kept for compatibility with the documented integration snippets. Returns
   * the enabled plugin instance, or {@code null} when ReportDesk is not loaded.
   *
   * <p>New integrations should prefer {@link com.reportdesk.api.ReportDeskAPIProvider#get()}, which
   * resolves through Bukkit's ServicesManager and never throws when ReportDesk is absent.
   */
  public static ReportDeskPlugin reportDesk() {
    try {
      return getPlugin(ReportDeskPlugin.class);
    } catch (Throwable ignored) {
      return null;
    }
  }

  /** The stable public API. Available once {@link #onEnable()} created it. */
  public ReportDeskAPI api() {
    return api;
  }

  // ReportDeskAPI implementation - delegates to the impl so this class is itself a discoverable
  // service instance.
  @Override
  public String apiVersion() {
    return api == null ? ReportDeskAPI.API_VERSION : api.apiVersion();
  }

  @Override
  public boolean isReady() {
    return api != null && api.isReady();
  }

  @Override
  public com.reportdesk.api.ReportQueries queries() {
    return api == null ? null : api.queries();
  }

  @Override
  public com.reportdesk.api.ReportActions actions() {
    return api == null ? null : api.actions();
  }

  @Override
  public com.reportdesk.api.ExtensionRegistries extensions() {
    return api == null ? null : api.extensions();
  }

  public com.reportdesk.service.GenericRegistry<SubmitInterceptor> submitInterceptors() {
    return submitInterceptors;
  }

  public com.reportdesk.service.GenericRegistry<CategoryProvider> categoryProviders() {
    return categoryProviders;
  }

  public com.reportdesk.service.GenericRegistry<EvidenceProvider> evidenceProviders() {
    return evidenceProviders;
  }

  public com.reportdesk.service.GenericRegistry<VerdictAdvisor> verdictAdvisors() {
    return verdictAdvisors;
  }

  public CategoryRegistry categories() {

    return config.categoryRegistry();
  }

  public String categoryDisplay(String id) {

    // The selected language may provide a localized category name that wins over
    // the config display value, so the GUI and command output always follow it.

    String localized = id == null ? null : messages.categoryName(id);

    if (localized != null) {

      return localized;
    }

    return config
        .category(id)
        .map(category -> com.reportdesk.i18n.Messages.stripColors(messages.render(category.display(), Map.of())))
        .filter(value -> !value.isBlank())
        .orElse(id == null ? "" : id);
  }

  /**
   * Category display name in one of the bundled languages. Reads only the pre-warmed in-memory
   * language cache and falls back to the current language when that cache entry is not ready, so
   * it is safe to call from an HTTP worker thread. Used by the browser console to render category
   * names in the operator's selected language.
   */
  public String categoryDisplay(String id, String language) {
    if (language == null || language.isBlank() || language.equals(config().language())) {
      return categoryDisplay(id);
    }
    Messages selected = languageCache.get(language);
    if (selected == null) {
      return categoryDisplay(id);
    }
    String localized = id == null ? null : selected.categoryName(id);
    if (localized != null) {
      return localized;
    }
    return config()
        .category(id)
        .map(category -> Messages.stripColors(selected.render(category.display(), Map.of())))
        .filter(value -> !value.isBlank())
        .orElseGet(() -> categoryDisplay(id));
  }

  /**
   * Appends an audit entry asynchronously. Never performs file IO on the
   *
   * <p>calling thread.
   */
  public void audit(String action, Player staff, long reportId, String detail) {

    logStaff(action, staff, reportId, detail);
  }

  public void audit(String action, Player staff, Report report, String detail) {

    audit(action, staff, report == null ? 0L : report.id(), detail);
  }

  /**
   * Appends an audit entry on behalf of a non-player actor (console, web console, automation).
   * Uses the same async storage path as the player overload; no file IO on the caller.
   */
  public void auditActor(String action, String actorName, long reportId, String detail) {

    String name = actorName == null || actorName.isBlank() ? "console" : actorName.trim();

    AuditEntry.ActorType type =
        "console".equals(name) ? AuditEntry.ActorType.CONSOLE : AuditEntry.ActorType.STAFF;

    logNamed(type, name, action, reportId, detail);
  }

  public void logStaff(String action, Player staff, long reportId, String detail) {

    log(AuditEntry.ActorType.STAFF, staff, action, reportId, detail);
  }

  public void logPlayer(String action, Player player, long reportId, String detail) {

    log(AuditEntry.ActorType.PLAYER, player, action, reportId, detail);
  }

  public void logPlayer(String action, Player player, Report report, String detail) {

    logPlayer(action, player, report == null ? 0L : report.id(), detail);
  }

  /** Records a player view action when {@code audit.log-views} is enabled. */
  public void logPlayerView(String action, Player player, long reportId, String detail) {

    if (config != null && config.audit().logViews()) {

      logPlayer(action, player, reportId, detail);
    }
  }

  /** Records a rejected player action when {@code audit.log-rejected} is enabled. */
  public void logPlayerRejected(String action, Player player, long reportId, String detail) {

    if (config != null && config.audit().logRejected()) {

      logPlayer(action, player, reportId, detail);
    }
  }

  /** Records an automated system action (maintenance, auto-close, smart-priority, punishments). */
  public void logSystem(String action, String actorName, long reportId, String detail) {

    logNamed(AuditEntry.ActorType.SYSTEM, actorName, action, reportId, detail);
  }

  /** Records an action performed from the browser administration console. */
  public void logWeb(String action, String username, long reportId, String detail) {

    logNamed(AuditEntry.ActorType.WEB, username, action, reportId, detail);
  }

  /** Generic player-backed entry point used by the typed log methods. */
  public void log(
      AuditEntry.ActorType type, Player player, String action, long reportId, String detail) {

    if (config == null || !config.audit().enabled() || auditStorage == null || !typeEnabled(type)) {

      return;
    }

    UUID actorId = player == null ? new UUID(0L, 0L) : player.getUniqueId();

    String actorName =
        player == null ? messages.plain(MessageKeys.ADMIN_CONSOLE_ACTOR, Map.of()) : player.getName();

    appendLogEntry(System.currentTimeMillis(), actorId, actorName, action, reportId, detail, type);
  }

  /** Generic non-player entry point used by the typed log methods. */
  public void logNamed(
      AuditEntry.ActorType type, String actorName, String action, long reportId, String detail) {

    logNamed(type, new UUID(0L, 0L), actorName, action, reportId, detail);
  }

  /** Generic named-actor entry point that preserves the actor's UUID when available. */
  public void logNamed(
      AuditEntry.ActorType type,
      UUID actorId,
      String actorName,
      String action,
      long reportId,
      String detail) {

    if (config == null || !config.audit().enabled() || auditStorage == null || !typeEnabled(type)) {

      return;
    }

    String name = actorName == null || actorName.isBlank() ? "console" : actorName.trim();

    appendLogEntry(
        System.currentTimeMillis(),
        actorId == null ? new UUID(0L, 0L) : actorId,
        name,
        action,
        reportId,
        detail,
        type);
  }

  private boolean typeEnabled(AuditEntry.ActorType type) {

    var settings = config.audit();

    return switch (type) {
      case STAFF, CONSOLE, WEB -> settings.staffEnabled();
      case PLAYER -> settings.playerEnabled();
      case SYSTEM -> settings.systemEnabled();
      case UNKNOWN -> true;
    };
  }

  private void appendLogEntry(
      long timestamp,
      UUID actorId,
      String actorName,
      String action,
      long reportId,
      String detail,
      AuditEntry.ActorType type) {

    String text = detail == null ? "" : detail;

    int limit = config.audit().detailMaxChars();

    if (text.length() > limit) {

      text = text.substring(0, limit);
    }

    AuditEntry entry =
        new AuditEntry(timestamp, actorId, actorName, action, reportId, text, type);

    auditStorage
        .append(entry)
        .whenComplete(
            (ignored, throwable) -> {
              if (throwable != null) {

                warning("Failed to write activity log entry: " + rootMessage(throwable));
              }
            });
  }

  public void warning(String message) {

    getLogger().warning(message);
  }

  private static String rootMessage(Throwable throwable) {

    Throwable current = throwable;

    while (current instanceof CompletionException && current.getCause() != null) {

      current = current.getCause();
    }

    return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
  }

  /** Utility for command/GUI code that needs a stable order of placeholders. */
  public static Map<String, String> placeholders(String... keyValues) {

    Map<String, String> map = new LinkedHashMap<>();

    for (int index = 0; index + 1 < keyValues.length; index += 2) {

      map.put(keyValues[index], keyValues[index + 1] == null ? "" : keyValues[index + 1]);
    }

    return map;
  }
}
