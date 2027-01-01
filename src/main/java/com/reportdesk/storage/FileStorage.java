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
package com.reportdesk.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reportdesk.config.PluginConfig;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.PendingNotice;
import com.reportdesk.core.Report;
import com.reportdesk.core.WatchEntry;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Asynchronous JSON storage. Every public operation runs on a dedicated single-thread executor; the
 * main thread only reads the in-memory repository.
 *
 * <p>Writes are atomic (temp file + move) and reports.json is backed up at a configurable interval
 * before a save.
 */
public final class FileStorage {

  private static final int SCHEMA_VERSION = 2;
  private static final int SCHEMA_VERSION_V1 = 1;
  private static final String REPORTS_FILE = "reports.json";
  private static final String REPORTS_LOG_FILE = "reports.log";
  private static final String PENDING_FILE = "pending-notices.json";
  private static final String WATCHLIST_FILE = "watchlist.json";
  private static final String CONFIG_FILE = "config.yml";

  private final Path configFile;
  private final Path root;
  private final Path dataDir;
  private final Path evidenceDir;
  private final Path backupDir;
  private final Path exportDir;
  private final Consumer<String> warning;
  private final Gson gson;

  /** Compact single-line serializer for write-ahead log entries. */
  private final Gson compactGson;

  private final ExecutorService executor;
  private final long backupIntervalMillis;
  private final int maxBackups;
  private final int shutdownTimeoutSeconds;
  private final boolean backupOnSave;
  private final AtomicLong lastBackupAt = new AtomicLong(0L);
  private final int compactAfterEntries;
  private final long compactIntervalMillis;
  private final PluginConfig.WalFsyncMode walFsyncMode;
  private final int walFsyncIntervalMillis;

  /** Accessed only on the storage executor thread; never from the main thread. */
  private long lastCompactAt;

  /** Accessed only on the storage executor thread; never from the main thread. */
  private int walEntriesSinceCompact;

  /** Long-lived append channel for reports.log; owned by the storage executor. */
  private FileChannel walChannel;

  /** Last WAL fsync timestamp on the storage executor thread. */
  private long lastWalForceAt;

  /**
   * Set when reports.json exists but cannot be read completely; suspends full-snapshot overwrites
   * and WAL deletion until the file is repaired externally. Accessed only on the storage executor.
   */
  private boolean snapshotCorrupt;

  public FileStorage(
      Path pluginDataFolder, PluginConfig.Storage settings, Consumer<String> warning) {
    PluginConfig.Storage effective =
        settings == null ? new PluginConfig.Storage("data", true, 5, 60, 5, 50, 360) : settings;
    this.compactAfterEntries = Math.max(1, effective.compactAfterEntries());
    this.compactIntervalMillis = Math.max(0L, effective.compactIntervalMinutes()) * 60_000L;
    this.walFsyncMode =
        effective.walFsyncMode() == null
            ? PluginConfig.WalFsyncMode.ALWAYS
            : effective.walFsyncMode();
    this.walFsyncIntervalMillis = Math.max(0, effective.walFsyncIntervalMillis());
    this.configFile = pluginDataFolder.resolve(CONFIG_FILE);
    this.root = pluginDataFolder.resolve(effective.directory()).normalize();
    this.dataDir = root;
    this.evidenceDir = root.resolve("evidence");
    this.backupDir = root.resolve("backups");
    this.exportDir = root.resolve("export");
    this.warning = warning == null ? ignored -> {} : warning;
    this.gson = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    this.compactGson = new GsonBuilder().serializeNulls().create();
    this.backupOnSave = effective.backupOnSave();
    this.maxBackups = effective.maxBackups();
    this.backupIntervalMillis = Math.max(0L, effective.backupIntervalMinutes()) * 60_000L;
    this.shutdownTimeoutSeconds = effective.shutdownTimeoutSeconds();
    ThreadFactory factory =
        runnable -> {
          Thread thread = new Thread(runnable, "ReportDesk-Storage");
          thread.setDaemon(true);
          return thread;
        };
    this.executor = Executors.newSingleThreadExecutor(factory);
  }

  public Path root() {
    return root;
  }

  /** Directory holding {@code reports.json}, the WAL and the per-report notices/watchlist files. */
  public Path dataDirectory() {
    return dataDir;
  }

  /** Directory holding the rolling {@code reports.json} backups. */
  public Path backupDirectory() {
    return backupDir;
  }

  public Path evidenceDirectory() {
    return evidenceDir;
  }

  public Path exportDirectory() {
    return exportDir;
  }

  /** Absolute path of a report's local evidence JSON file (never touches disk on caller). */
  public Path evidenceFilePath(long reportId) {
    return evidenceFile(reportId);
  }

  /**
   * Loads the reports snapshot plus any pending write-ahead log entries that have not been
   * compacted yet, so a restart after a crash (or between two compactions) never loses
   * already-confirmed saves.
   */
  public CompletableFuture<List<Report>> loadReports() {
    return supply(
        () -> {
          Map<Long, Report> merged = replayInto(readReportSnapshot(), readWalEntries());
          List<Report> reports = new ArrayList<>(merged.values());
          reports.sort(Comparator.comparingLong(Report::id));
          return List.copyOf(reports);
        });
  }

  /**
   * Full replacement of the reports snapshot. Merges the supplied reports with any pending
   * write-ahead log entries by {@link Report#updatedAt()} so newer WAL entries are preserved while
   * older WAL lines cannot roll back a newer full snapshot, then folds everything into
   * reports.json and clears the log. Prefer {@link #saveReport(Report)} / {@link
   * #deleteReport(long)} for single reports: those only append one line.
   */
  public CompletableFuture<Void> saveReports(Collection<Report> reports) {
    Map<Long, Report> base = new LinkedHashMap<>();
    if (reports != null) {
      for (Report report : reports) {
        if (report != null && report.id() > 0) {
          base.put(report.id(), report);
        }
      }
    }
    return run(
        () -> {
          validateSnapshotHealth();
          Map<Long, Report> merged = mergeSnapshotWithWal(base, readWalEntries());
          writeReportSnapshot(merged);
          clearWal();
        });
  }

  /**
   * Loads notifications queued while reporters were offline. Runs on the storage thread; invalid
   * entries are skipped instead of failing the load.
   */
  public CompletableFuture<List<PendingNotice>> loadPendingNotices() {
    return supply(
        () ->
            readList(
                dataDir.resolve(PENDING_FILE),
                "notices",
                PendingNotice.class,
                PendingNotice::valid,
                "pending notices"));
  }

  public CompletableFuture<Void> savePendingNotices(Collection<PendingNotice> notices) {
    List<PendingNotice> snapshot = notices == null ? List.of() : List.copyOf(notices);
    return run(() -> writeList(dataDir.resolve(PENDING_FILE), "notices", snapshot));
  }

  /**
   * Loads the per-staff watchlist. Target names are matched case-insensitively by the watch
   * service, so the file keeps the canonical display name.
   */
  public CompletableFuture<List<WatchEntry>> loadWatchlist() {
    return supply(
        () ->
            readList(
                dataDir.resolve(WATCHLIST_FILE),
                "watches",
                WatchEntry.class,
                WatchEntry::valid,
                "watchlist entries"));
  }

  public CompletableFuture<Void> saveWatchlist(Collection<WatchEntry> entries) {
    List<WatchEntry> snapshot = entries == null ? List.of() : List.copyOf(entries);
    return run(() -> writeList(dataDir.resolve(WATCHLIST_FILE), "watches", snapshot));
  }

  /**
   * Cheaply persists one report modification: the report is appended to the write-ahead log
   * (reports.log, one compact JSON object per line) and no full-file rewrite happens. A periodic /
   * threshold-based compaction (triggered automatically after {@code compact-after-entries} appends
   * or {@code compact-interval-minutes} of activity, and always on shutdown) folds the log into
   * reports.json.
   */
  public CompletableFuture<Void> saveReport(Report report) {
    if (report == null || report.id() <= 0) {
      return CompletableFuture.completedFuture(null);
    }
    return appendWal(compactGson.toJson(report), report.id());
  }

  /**
   * Removes a report from persistence state. Like {@link #saveReport(Report)} this only appends to
   * the write-ahead log; compaction drops the entry from the snapshot.
   */
  public CompletableFuture<Void> deleteReport(long reportId) {
    if (reportId <= 0) {
      return CompletableFuture.completedFuture(null);
    }
    JsonObject marker = new JsonObject();
    marker.addProperty("op", "delete");
    marker.addProperty("id", reportId);
    marker.addProperty("deletedAt", System.currentTimeMillis());
    return appendWal(marker.toString(), reportId);
  }

  /**
   * Folds the write-ahead log into reports.json: reads the current snapshot, replays pending log
   * entries, atomically writes the snapshot, and truncates the log. Backs up the snapshot first
   * when backup-on-save is enabled. No-op when the log is empty.
   */
  public CompletableFuture<Void> compactReports() {
    return run(() -> compactInPlace());
  }

  /**
   * Folds the write-ahead log into reports.json in place. Must only be called from inside an
   * executor task (which owns the WAL bookkeeping); no-op when the log is empty.
   */
  private void compactInPlace() throws IOException {
    List<String> pending = readWalEntries();
    if (pending.isEmpty()) {
      return;
    }
    Map<Long, Report> base = readReportSnapshot();
    ensureSnapshotWritable();
    Map<Long, Report> merged = replayInto(base, pending);
    writeReportSnapshot(merged);
    clearWal();
  }

  /**
   * Runs one compaction round when either the entry-count threshold or the time-based interval has
   * been exceeded since the last compaction. No-op otherwise; called at the end of every WAL append
   * so the log stays small.
   */
  private void maybeCompactAfterAppend() throws IOException {
    long now = System.currentTimeMillis();
    boolean entryThreshold = walEntriesSinceCompact >= compactAfterEntries;
    boolean timeThreshold =
        compactIntervalMillis > 0L
            && lastCompactAt > 0L
            && now - lastCompactAt >= compactIntervalMillis;
    if (!entryThreshold && !timeThreshold) {
      return;
    }
    compactInPlace();
  }

  /** Appends one line to the write-ahead log. Runs on the executor. */
  private CompletableFuture<Void> appendWal(String line, long reportId) {
    return run(
        () -> {
          Path logFile = dataDir.resolve(REPORTS_LOG_FILE);
          Files.createDirectories(logFile.getParent());
          if (lastCompactAt == 0L) {
            // Seed the time baseline on the first append since start (or
            // since the last compaction cleared the log), so the interval
            // threshold can fire even when a pre-existing log was left
            // behind by a crash.
            lastCompactAt = System.currentTimeMillis();
          }
          walEntriesSinceCompact++;
          appendLine(logFile, line);
          forceWalIfNeeded();
          maybeCompactAfterAppend();
        });
  }

  /**
   * Deletes the write-ahead log; called right after a successful compaction so the snapshot on disk
   * is the complete state. Any unforced bytes are flushed and the append channel is closed first so
   * Windows permits deletion.
   */
  private void clearWal() throws IOException {
    try {
      forceWalIfNeeded();
    } finally {
      closeWalChannel();
    }
    Files.deleteIfExists(dataDir.resolve(REPORTS_LOG_FILE));
    walEntriesSinceCompact = 0;
    lastCompactAt = System.currentTimeMillis();
    lastWalForceAt = 0L;
  }

  /** Writes the snapshot file atomically after optionally backing up the current one. */
  private void writeReportSnapshot(Map<Long, Report> snapshot) throws IOException {
    ensureSnapshotWritable();
    Files.createDirectories(dataDir);
    Path target = dataDir.resolve(REPORTS_FILE);
    if (backupOnSave) {
      backupIfNeeded(target);
    }
    JsonObject rootObject = new JsonObject();
    rootObject.addProperty("schema", SCHEMA_VERSION);
    rootObject.addProperty("savedAt", Instant.now().toString());
    JsonArray array = new JsonArray();
    List<Long> ids = new ArrayList<>(snapshot.keySet());
    ids.sort(Long::compare);
    for (Long id : ids) {
      array.add(gson.toJsonTree(snapshot.get(id)));
    }
    rootObject.add("reports", array);
    writeAtomically(target, writer -> gson.toJson(rootObject, writer));
  }

  /**
   * Merges log entries into the report snapshot: {@code op} markers delete entries, plain JSON
   * objects are upserts by id.
   */
  private Map<Long, Report> replayInto(Map<Long, Report> snapshot, List<String> walLines) {
    Map<Long, Report> merged = new LinkedHashMap<>(snapshot);
    for (String line : walLines) {
      if (line.isBlank()) {
        continue;
      }
      try {
        JsonElement element = JsonParser.parseString(line);
        if (!element.isJsonObject()) {
          continue;
        }
        JsonObject object = element.getAsJsonObject();
        // A WAL line is either a delete marker ({"op":"delete","id":N,"deletedAt":T},
        // with deletedAt optional for legacy logs) or a plain serialized Report object.
        // Delete markers carry an "op" field; reports never do.
        if (object.has("op")) {
          merged.remove(object.get("id").getAsLong());
        } else {
          Report report = gson.fromJson(object, Report.class);
          if (report != null && report.id() > 0 && !report.targetName().isBlank()) {
            merged.put(report.id(), report);
          } else {
            warn("Skipped an invalid write-ahead log entry");
          }
        }
      } catch (RuntimeException exception) {
        warn("Skipped a corrupt write-ahead log line: " + exception.getMessage());
      }
    }
    return merged;
  }

  /**
   * Merges a supplied full snapshot with pending WAL entries by report version ({@code updatedAt}).
   * A WAL upsert wins only when it is at least as new as the supplied report, so stale WAL lines
   * cannot roll back a newer full snapshot while in-flight newer saves are still preserved. A WAL
   * delete marker wins unless the supplied report is strictly newer than the deletion; legacy
   * markers without {@code deletedAt} always win to stay conservative.
   */
  private Map<Long, Report> mergeSnapshotWithWal(
      Map<Long, Report> supplied, List<String> walLines) {
    Map<Long, Report> fromWal = replayInto(Map.of(), walLines);
    Map<Long, Long> walDeleteAt = new HashMap<>();
    for (String line : walLines) {
      if (line.isBlank()) {
        continue;
      }
      try {
        JsonElement element = JsonParser.parseString(line);
        if (!element.isJsonObject()) {
          continue;
        }
        JsonObject object = element.getAsJsonObject();
        if (object.has("op")) {
          long id = object.get("id").getAsLong();
          JsonElement deletedAt = object.get("deletedAt");
          // Legacy delete markers carry no timestamp: assume they are the newest event.
          walDeleteAt.put(
              id,
              deletedAt != null && deletedAt.isJsonPrimitive()
                  ? deletedAt.getAsLong()
                  : Long.MAX_VALUE);
        } else {
          Report report = gson.fromJson(object, Report.class);
          if (report != null && report.id() > 0 && !report.targetName().isBlank()) {
            walDeleteAt.remove(report.id());
          }
        }
      } catch (RuntimeException ignored) {
        // replayInto already warned about malformed lines.
      }
    }

    Map<Long, Report> merged = new LinkedHashMap<>(fromWal);
    Set<Long> resolved = new HashSet<>(fromWal.keySet());
    for (Map.Entry<Long, Report> entry : supplied.entrySet()) {
      long id = entry.getKey();
      Report candidate = entry.getValue();
      Long deleteAt = walDeleteAt.get(id);
      if (deleteAt != null) {
        if (deleteAt != Long.MAX_VALUE && candidate.updatedAt() > deleteAt) {
          merged.put(id, candidate);
        }
        continue;
      }
      Report walReport = fromWal.get(id);
      if (!resolved.contains(id) || candidate.updatedAt() > walReport.updatedAt()) {
        merged.put(id, candidate);
      }
    }
    return merged;
  }

  /**
   * Reads the reports.json snapshot (v1 or v2 format) into a plain map. When the file exists but
   * cannot be read completely (IO failure, malformed JSON, or invalid entries), the original bytes
   * are quarantined once and full-snapshot overwrites are suspended so a later compaction cannot
   * replace them with a partial snapshot plus the pending WAL tail.
   */
  private Map<Long, Report> readReportSnapshot() {
    Path file = dataDir.resolve(REPORTS_FILE);
    if (!Files.isRegularFile(file)) {
      return Map.of();
    }
    Map<Long, Report> snapshot = new LinkedHashMap<>();
    boolean partial = false;
    String failure = null;
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      JsonObject rootObject = JsonParser.parseReader(reader).getAsJsonObject();
      int version =
          rootObject.has("schema") ? rootObject.get("schema").getAsInt() : SCHEMA_VERSION_V1;
      JsonArray array =
          rootObject.has("reports") && rootObject.get("reports").isJsonArray()
              ? rootObject.getAsJsonArray("reports")
              : new JsonArray();
      for (JsonElement element : array) {
        try {
          Report report = gson.fromJson(element, Report.class);
          if (report != null && report.id() > 0 && !report.targetName().isBlank()) {
            snapshot.put(report.id(), report);
          } else {
            partial = true;
            warn("Skipped an invalid report entry in reports.json");
          }
        } catch (RuntimeException exception) {
          partial = true;
          warn("Skipped a corrupt report entry: " + exception.getMessage());
        }
      }
      if (version != SCHEMA_VERSION && version != SCHEMA_VERSION_V1) {
        warn("reports.json has unknown schema " + version + "; treating it as a v1 snapshot");
      }
    } catch (IOException | RuntimeException exception) {
      failure = "Failed to read reports.json: " + exception.getMessage();
      warn(failure);
    }
    if (partial || failure != null) {
      suspendSnapshotWrites(
          file,
          failure != null ? failure : "reports.json contains invalid or corrupt report entries");
    }
    return snapshot;
  }

  /**
   * Preserves the original snapshot bytes outside the interval-throttled backup rotation and
   * suspends writes that would replace reports.json or delete reports.log.
   */
  private void suspendSnapshotWrites(Path file, String reason) {
    String quarantine = quarantineCorruptSnapshot(file);
    snapshotCorrupt = true;
    warn(
        reason
            + "; original file preserved at "
            + quarantine
            + "; snapshot writes are suspended until it is repaired");
  }

  private String quarantineCorruptSnapshot(Path file) {
    if (snapshotCorrupt) {
      return "(already quarantined)";
    }
    String timestamp =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
            .withZone(ZoneId.systemDefault())
            .format(Instant.now());
    Path target = dataDir.resolve("reports-corrupt-" + timestamp + ".json");
    try {
      Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
      return target.toAbsolutePath().toString();
    } catch (IOException exception) {
      warn("Failed to quarantine corrupt reports.json: " + exception.getMessage());
      return "(quarantine failed)";
    }
  }

  /** Validates the on-disk snapshot before a full replacement that bypasses readReportSnapshot(). */
  private void validateSnapshotHealth() throws IOException {
    if (!snapshotCorrupt) {
      readReportSnapshot();
    }
    ensureSnapshotWritable();
  }

  /** Fails fast when reports.json is known to be incomplete, preserving the file and WAL. */
  private void ensureSnapshotWritable() throws IOException {
    if (snapshotCorrupt) {
      throw new IOException(
          "Refusing to overwrite reports.json or clear reports.log: the snapshot is corrupt or "
              + "incomplete; restore reports.json from the preserved copy and restart");
    }
  }

  /**
   * Reads pending write-ahead log lines; a truncated last line is dropped so an interrupted write
   * cannot corrupt the replay.
   */
  private List<String> readWalEntries() {
    Path file = dataDir.resolve(REPORTS_LOG_FILE);
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    List<String> lines = new ArrayList<>();
    try {
      lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
    } catch (IOException exception) {
      warn("Failed to read " + REPORTS_LOG_FILE + ": " + exception.getMessage());
      return List.of();
    }
    while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) {
      lines.remove(lines.size() - 1);
    }
    return lines;
  }

  /**
   * Appends a single line terminated by {@code \n} through a long-lived {@link FileChannel}. A torn
   * final line is dropped by {@link #readWalEntries()}. Runs on the executor.
   */
  private void appendLine(Path target, String line) throws IOException {
    if (walChannel == null || !walChannel.isOpen()) {
      Files.createDirectories(target.getParent());
      walChannel =
          FileChannel.open(
              target,
              StandardOpenOption.CREATE,
              StandardOpenOption.WRITE,
              StandardOpenOption.APPEND);
    }
    ByteBuffer buffer = ByteBuffer.wrap((line + "\n").getBytes(StandardCharsets.UTF_8));
    while (buffer.hasRemaining()) {
      walChannel.write(buffer);
    }
  }

  /** Forces pending WAL bytes to stable storage according to the configured durability policy. */
  private void forceWalIfNeeded() throws IOException {
    if (walChannel == null
        || !walChannel.isOpen()
        || walFsyncMode == PluginConfig.WalFsyncMode.OFF) {
      return;
    }
    long now = System.currentTimeMillis();
    boolean due =
        walFsyncMode == PluginConfig.WalFsyncMode.ALWAYS
            || lastWalForceAt == 0L
            || walFsyncIntervalMillis == 0
            || now - lastWalForceAt >= walFsyncIntervalMillis;
    if (due) {
      walChannel.force(true);
      lastWalForceAt = now;
    }
  }

  private void closeWalChannel() throws IOException {
    if (walChannel != null) {
      try {
        walChannel.close();
      } finally {
        walChannel = null;
      }
    }
  }

  /** Best-effort directory fsync so a renamed snapshot survives power loss on POSIX systems. */
  private void fsyncDirectory(Path directory) {
    if (walFsyncMode == PluginConfig.WalFsyncMode.OFF) {
      return;
    }
    try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
      channel.force(true);
    } catch (IOException ignored) {
      // Directory fsync is unsupported on some platforms (e.g. Windows).
    }
  }

  /**
   * Reads config.yml for the in-game editor. Runs on the storage thread; the returned text is the
   * source of truth for comment-preserving edits.
   */
  public CompletableFuture<String> readConfigText() {
    return supply(
        () -> {
          try {
            return Files.isRegularFile(configFile)
                ? Files.readString(configFile, StandardCharsets.UTF_8)
                : "";
          } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
          }
        });
  }

  /**
   * Writes config.yml atomically after optionally creating a timestamped backup. Never called from
   * the main thread.
   */
  public CompletableFuture<Void> writeConfigText(String text, boolean backup, int keepBackups) {
    String content = text == null ? "" : text;
    return run(
        () -> {
          if (backup && keepBackups > 0 && Files.isRegularFile(configFile)) {
            backupConfig(keepBackups);
          }
          writeAtomically(configFile, writer -> writer.write(content));
        });
  }

  /**
   * Lists the config.yml backups, newest first, as plain file names (roadmap R2). Because only
   * plain names are returned, absolute paths and {@code ..} traversal can never resolve.
   */
  public CompletableFuture<List<String>> listConfigBackups() {
    return supply(
        () -> {
          if (!Files.isDirectory(backupDir)) {
            return List.<String>of();
          }
          try (var stream = Files.list(backupDir)) {
            return stream
                .map(path -> path.getFileName().toString())
                .filter(name -> name.startsWith("config-") && name.endsWith(".yml"))
                .sorted(Comparator.reverseOrder())
                .toList();
          } catch (IOException exception) {
            warn("Failed to list config backups: " + exception.getMessage());
            return List.<String>of();
          }
        });
  }

  /**
   * Reads one config backup by exact file name (roadmap R2). The name must match the generated
   * {@code config-<timestamp>.yml} shape, so path components like {@code /}, {@code \} or
   * {@code ..} are rejected before any filesystem access.
   */
  public CompletableFuture<String> readConfigBackup(String fileName) {
    return supply(
        () -> {
          Path resolved = resolveConfigBackup(fileName);
          if (resolved == null) {
            throw new IllegalArgumentException("invalid backup name: " + fileName);
          }
          try {
            return Files.readString(resolved, StandardCharsets.UTF_8);
          } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
          }
        });
  }

  /**
   * Restores one config backup by exact file name (roadmap R2): backs up the current config first,
   * then overwrites config.yml atomically with the backup content. If anything fails before or
   * during the atomic write, the previous file stays untouched. Never called from the main thread.
   */
  public CompletableFuture<Void> restoreConfigBackup(String fileName, int keepBackups) {
    return run(
        () -> {
          Path resolved = resolveConfigBackup(fileName);
          if (resolved == null) {
            throw new IllegalArgumentException("invalid backup name: " + fileName);
          }
          String content;
          try {
            content = Files.readString(resolved, StandardCharsets.UTF_8);
          } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
          }
          if (keepBackups > 0 && Files.isRegularFile(configFile)) {
            backupConfig(keepBackups);
          }
          writeAtomically(configFile, writer -> writer.write(content));
        });
  }

  /** Validates a backup file name against the generated pattern and resolves it inside backupDir. */
  private Path resolveConfigBackup(String fileName) {
    if (fileName == null
        || !java.util.regex.Pattern.matches("config-\\d{8}-\\d{6}-\\d{3}\\.yml", fileName)
        || fileName.contains("/")
        || fileName.contains("\\")) {
      return null;
    }
    Path resolved = backupDir.resolve(fileName).normalize();
    return resolved.getParent().equals(backupDir) ? resolved : null;
  }

  public CompletableFuture<Void> saveEvidence(Evidence evidence) {
    return run(
        () -> {
          if (evidence == null || evidence.reportId() <= 0) {
            return;
          }
          Files.createDirectories(evidenceDir);
          JsonObject rootObject = new JsonObject();
          rootObject.addProperty("schema", SCHEMA_VERSION);
          rootObject.add("evidence", gson.toJsonTree(evidence));
          writeAtomically(
              evidenceFile(evidence.reportId()), writer -> gson.toJson(rootObject, writer));
        });
  }

  public CompletableFuture<Optional<Evidence>> loadEvidence(long reportId) {
    return supply(
        () -> {
          Path file = evidenceFile(reportId);
          if (!Files.isRegularFile(file)) {
            return Optional.empty();
          }
          try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject rootObject = JsonParser.parseReader(reader).getAsJsonObject();
            JsonElement element = rootObject.get("evidence");
            if (element == null || element.isJsonNull()) {
              return Optional.empty();
            }
            return Optional.ofNullable(gson.fromJson(element, Evidence.class));
          } catch (IOException | RuntimeException exception) {
            warn("Failed to read evidence #" + reportId + ": " + exception.getMessage());
            return Optional.empty();
          }
        });
  }

  /**
   * Writes one trajectory JSON export atomically into the export folder (roadmap R4). Only a plain
   * {@code movement-*.json} file name is accepted, so path traversal cannot escape {@code exportDir}.
   */
  public CompletableFuture<java.nio.file.Path> writeMovementExport(String fileName, String json) {

    return supply(
        () -> {
          Path target = resolveMovementExport(fileName);
          if (target == null) {
            throw new IllegalArgumentException("invalid movement export name: " + fileName);
          }
          try {

            Files.createDirectories(exportDir);

            writeAtomically(target, writer -> writer.write(json == null ? "" : json));

          } catch (IOException exception) {

            throw new java.io.UncheckedIOException(exception);
          }

          return target;
        });
  }

  /**
   * Reads one trajectory JSON export; a missing or unreadable file yields an empty string rather
   * than failing the caller.
   */
  public CompletableFuture<String> readMovementExport(String fileName) {

    return supply(
        () -> {
          Path target = resolveMovementExport(fileName);
          if (target == null || !Files.isRegularFile(target)) {
            return "";
          }
          try {
            return Files.readString(target, StandardCharsets.UTF_8);
          } catch (IOException exception) {
            warn("Failed to read movement export " + fileName + ": " + exception.getMessage());
            return "";
          }
        });
  }

  private Path resolveMovementExport(String fileName) {

    if (fileName == null
        || !java.util.regex.Pattern.matches("movement-[A-Za-z0-9_.-]+\\.json", fileName)
        || fileName.contains("..")) {
      return null;
    }
    Path resolved = exportDir.resolve(fileName).normalize();
    return resolved.getParent().equals(exportDir) ? resolved : null;
  }

  public CompletableFuture<Boolean> deleteEvidence(long reportId) {
    return supply(
        () -> {
          try {
            return Files.deleteIfExists(evidenceFile(reportId));
          } catch (IOException exception) {
            warn("Failed to delete evidence #" + reportId + ": " + exception.getMessage());
            return false;
          }
        });
  }

  /**
   * Deletes expired evidence files using {@code evidence.retention-days}. Trajectory JSON exports
   * ({@code movement-*.json} in exportDir) share the same retention policy (roadmap R4).
   */
  public CompletableFuture<Integer> purgeEvidenceBefore(long cutoffMillis) {
    return supply(
        () -> {
          int deleted = 0;
          deleted += purgeOldFiles(evidenceDir, cutoffMillis, null);
          deleted += purgeOldFiles(exportDir, cutoffMillis, "movement-");
          return deleted;
        });
  }

  private int purgeOldFiles(Path directory, long cutoffMillis, String prefix) {

    if (!Files.isDirectory(directory)) {

      return 0;
    }

    int deleted = 0;

    try (var stream = Files.list(directory)) {

      for (Path file :
          stream
              .filter(Files::isRegularFile)
              .filter(
                  path ->
                      prefix == null
                          || path.getFileName().toString().startsWith(prefix))
              .toList()) {

        try {

          if (Files.getLastModifiedTime(file).toMillis() < cutoffMillis
              && Files.deleteIfExists(file)) {

            deleted++;
          }

        } catch (IOException exception) {

          warn(
              "Failed to purge evidence "
                  + file.getFileName()
                  + ": "
                  + exception.getMessage());
        }
      }

    } catch (IOException exception) {

      warn("Failed to scan evidence directory: " + exception.getMessage());
    }

    return deleted;
  }

  public CompletableFuture<Path> exportCsv(Collection<Report> reports) {
    List<Report> snapshot = reports == null ? List.of() : List.copyOf(reports);
    return supply(
        () -> {
          try {
            Files.createDirectories(exportDir);
            String timestamp =
                DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.now());
            Path target = exportDir.resolve("reports-" + timestamp + ".csv");
            writeAtomically(
                target,
                writer -> {
                  writer.write('\ufeff');
                  writer.write(com.reportdesk.storage.CsvExporter.toCsv(snapshot));
                });
            return target;
          } catch (IOException exception) {
            throw new CompletionException(exception);
          }
        });
  }

  public CompletableFuture<Integer> purgeBackups() {
    return supply(
        () -> {
          if (!Files.isDirectory(backupDir)) {
            return 0;
          }
          int deleted = 0;
          try (var stream = Files.list(backupDir)) {
            for (Path file :
                stream.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
              if (Files.deleteIfExists(file)) {
                deleted++;
              }
            }
          } catch (IOException exception) {
            warn("Failed to purge backups: " + exception.getMessage());
          }
          return deleted;
        });
  }

  /**
   * Stops the executor. Tasks queued before this call (including a final compaction scheduled by
   * the caller) drain first; any write-ahead log entries left uncompacted are still replayed by
   * {@link #loadReports()} on the next startup.
   */
  public void shutdown() {
    try {
      // Queue a final compaction and channel close before draining; if the
      // timeout expires the log survives on disk and the next startup replays it.
      run(
          () -> {
            try {
              compactInPlace();
              forceWalIfNeeded();
            } finally {
              closeWalChannel();
            }
          });
    } catch (java.util.concurrent.RejectedExecutionException ignored) {
      // The executor already stopped; the WAL remains replayable.
    }
    executor.shutdown();
    try {
      if (!executor.awaitTermination(Math.max(1, shutdownTimeoutSeconds), TimeUnit.SECONDS)) {
        warn(
            "Storage did not finish within "
                + shutdownTimeoutSeconds
                + "s; pending writes may be lost");
        executor.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      executor.shutdownNow();
    }
  }

  /** Test/shutdown helper: waits for queued work to finish. */
  public boolean awaitIdle(long timeout, TimeUnit unit) {
    try {
      return executor.awaitTermination(timeout, unit);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  private Path evidenceFile(long reportId) {
    return evidenceDir.resolve("evidence-" + reportId + ".json");
  }

  private <T> List<T> readList(
      Path file, String field, Class<T> type, Predicate<T> valid, String label) {
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      JsonObject rootObject = JsonParser.parseReader(reader).getAsJsonObject();
      JsonArray array =
          rootObject.has(field) && rootObject.get(field).isJsonArray()
              ? rootObject.getAsJsonArray(field)
              : new JsonArray();
      List<T> values = new ArrayList<>();
      for (JsonElement element : array) {
        try {
          T value = gson.fromJson(element, type);
          if (value != null && valid.test(value)) {
            values.add(value);
          } else {
            warn("Skipped an invalid entry in " + label);
          }
        } catch (RuntimeException exception) {
          warn("Skipped a corrupt entry in " + label + ": " + exception.getMessage());
        }
      }
      return List.copyOf(values);
    } catch (IOException | RuntimeException exception) {
      warn("Failed to read " + label + ": " + exception.getMessage());
      return List.of();
    }
  }

  private <T> void writeList(Path target, String field, Collection<T> values) throws IOException {
    JsonObject rootObject = new JsonObject();
    rootObject.addProperty("schema", SCHEMA_VERSION);
    rootObject.addProperty("savedAt", Instant.now().toString());
    JsonArray array = new JsonArray();
    for (T value : values) {
      array.add(gson.toJsonTree(value));
    }
    rootObject.add(field, array);
    writeAtomically(target, writer -> gson.toJson(rootObject, writer));
  }

  private void backupIfNeeded(Path reportsFile) {
    if (!Files.isRegularFile(reportsFile) || maxBackups <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    long last = lastBackupAt.get();
    if (last != 0L && now - last < backupIntervalMillis) {
      return;
    }
    try {
      Files.createDirectories(backupDir);
      String timestamp =
          DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
              .withZone(ZoneId.systemDefault())
              .format(Instant.ofEpochMilli(now));
      Path backup = backupDir.resolve("reports-" + timestamp + ".json");
      Files.copy(reportsFile, backup, StandardCopyOption.REPLACE_EXISTING);
      lastBackupAt.set(now);
      rotateBackups();
    } catch (IOException exception) {
      warn("Failed to create reports backup: " + exception.getMessage());
    }
  }

  private void rotateBackups() {
    try (var stream = Files.list(backupDir)) {
      List<Path> backups =
          stream
              .filter(path -> path.getFileName().toString().startsWith("reports-"))
              .filter(path -> path.getFileName().toString().endsWith(".json"))
              .sorted(
                  Comparator.comparing(
                      path -> path.getFileName().toString(), Comparator.reverseOrder()))
              .toList();
      for (int index = maxBackups; index < backups.size(); index++) {
        Files.deleteIfExists(backups.get(index));
      }
    } catch (IOException exception) {
      warn("Failed to rotate backups: " + exception.getMessage());
    }
  }

  private void backupConfig(int keep) throws IOException {
    Files.createDirectories(backupDir);
    String timestamp =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
            .withZone(ZoneId.systemDefault())
            .format(Instant.now());
    Path backup = backupDir.resolve("config-" + timestamp + ".yml");
    Files.copy(configFile, backup, StandardCopyOption.REPLACE_EXISTING);
    try (var stream = Files.list(backupDir)) {
      List<Path> backups =
          stream
              .filter(path -> path.getFileName().toString().startsWith("config-"))
              .filter(path -> path.getFileName().toString().endsWith(".yml"))
              .sorted(
                  Comparator.comparing(
                      path -> path.getFileName().toString(), Comparator.reverseOrder()))
              .toList();
      for (int index = keep; index < backups.size(); index++) {
        Files.deleteIfExists(backups.get(index));
      }
    }
  }

  private void writeAtomically(Path target, ContentWriter writer) throws IOException {
    Files.createDirectories(target.getParent());
    Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
    try (Writer output =
        Files.newBufferedWriter(
            temporary,
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE)) {
      writer.write(output);
    }
    if (walFsyncMode != PluginConfig.WalFsyncMode.OFF) {
      try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
        channel.force(true);
      }
    }
    try {
      Files.move(
          temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException exception) {
      Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temporary);
    }
    fsyncDirectory(target.getParent());
  }

  private CompletableFuture<Void> run(IoRunnable task) {
    return CompletableFuture.runAsync(
        () -> {
          try {
            task.run();
          } catch (Throwable throwable) {
            warn("Storage write failed: " + throwable.getMessage());
            throw new CompletionException(throwable);
          }
        },
        executor);
  }

  private <T> CompletableFuture<T> supply(Supplier<T> task) {
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            return task.get();
          } catch (Throwable throwable) {
            warn("Storage read failed: " + throwable.getMessage());
            throw new CompletionException(throwable);
          }
        },
        executor);
  }

  private void warn(String message) {
    warning.accept("[storage] " + message);
  }

  @FunctionalInterface
  private interface IoRunnable {
    void run() throws IOException;
  }

  @FunctionalInterface
  private interface ContentWriter {
    void write(Writer writer) throws IOException;
  }
}
