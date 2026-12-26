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

package com.reportdesk.network;

import com.google.gson.JsonObject;
import com.reportdesk.config.PluginConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Per-node append-only cross-server journal stored in {@code <shared>/nodes/<nodeId>.log}.
 *
 * <p>Concurrency contract: every file read/write happens on this instance's single daemon thread
 * ({@code ReportDesk-Network-<nodeId>}); callers only receive futures. A node ONLY appends to and
 * compacts its own file, so nodes never truncate or overwrite each other's write-ahead logs.
 *
 * <p>Deduplication across compaction: every envelope carries a monotonically increasing per-origin
 * {@code seq} that is never reset by compaction. Readers skip lines whose {@code seq} is not greater
 * than the last verified sequence number seen for that origin, and track byte offsets only up to
 * the last newline so a partially written trailing line is never consumed prematurely.
 */
public final class NetworkJournal {

  private static final String LOG_SUFFIX = ".log";
  private static final String TMP_SUFFIX = ".log.tmp";
  /** Technical IO buffer size (not a business threshold). */
  private static final int READ_BUFFER_BYTES = 32 * 1024;

  private final Path sharedDir;
  private final Path nodesDir;
  private final Path ownFile;
  private final Path tmpFile;
  private final String nodeId;
  private final String secret;
  private final PluginConfig.Network settings;
  private final Consumer<String> warning;
  private final LongSupplier clock;
  private final int shutdownTimeoutSeconds;
  private final ExecutorService executor;

  // ---- Only touched on the executor thread ----
  private boolean initialized;
  private final AtomicLong nextSeq = new AtomicLong(1L);
  private int appendedSinceCompact;
  private final Map<String, Long> readOffsets = new HashMap<>();
  private final Map<String, Long> lastSeqByOrigin = new HashMap<>();

  private final AtomicLong rejectedSignatureLines = new AtomicLong();

  public NetworkJournal(
      Path sharedDir,
      PluginConfig.Network settings,
      Consumer<String> warning,
      LongSupplier clock,
      int shutdownTimeoutSeconds) {
    this.sharedDir = sharedDir;
    this.settings = settings;
    this.nodeId = NetworkProtocol.normalizeNodeId(settings.nodeId());
    this.nodesDir = sharedDir.resolve("nodes");
    this.ownFile = nodesDir.resolve(this.nodeId + LOG_SUFFIX);
    this.tmpFile = nodesDir.resolve(this.nodeId + TMP_SUFFIX);
    this.secret = settings.secret();
    this.warning = warning == null ? ignored -> {} : warning;
    this.clock = clock == null ? System::currentTimeMillis : clock;
    this.shutdownTimeoutSeconds = Math.max(1, shutdownTimeoutSeconds);
    ThreadFactory factory =
        runnable -> {
          Thread thread = new Thread(runnable, "ReportDesk-Network-" + this.nodeId);
          thread.setDaemon(true);
          return thread;
        };
    this.executor = Executors.newSingleThreadExecutor(factory);
  }

  public String nodeId() {
    return nodeId;
  }

  public Path sharedDir() {
    return sharedDir;
  }

  public Path sharedEvidenceDirectory() {
    return sharedDir.resolve("evidence");
  }

  /** Runs a blocking IO supplier on this journal's background executor. */
  public <T> CompletableFuture<T> submitIo(Supplier<T> supplier) {
    try {
      return CompletableFuture.supplyAsync(supplier, executor);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  /** Appends one signed event to this node's journal and compacts when thresholds are exceeded. */
  public CompletableFuture<NetworkEnvelope> append(String type, JsonObject payload) {
    return append(type, () -> payload);
  }

  /** Same as {@link #append(String, JsonObject)} but serializes the payload off the caller thread. */
  public CompletableFuture<NetworkEnvelope> append(
      String type, Supplier<JsonObject> payloadSupplier) {
    try {
      return CompletableFuture.supplyAsync(
          () -> {
            try {
              ensureInitialized();
              JsonObject payload = payloadSupplier.get();
              NetworkEnvelope signed =
                  NetworkCodec.sign(
                      secret,
                      new NetworkEnvelope(
                          NetworkProtocol.VERSION,
                          nodeId,
                          nextSeq.getAndIncrement(),
                          UUID.randomUUID().toString(),
                          type,
                          clock.getAsLong(),
                          payload == null ? new JsonObject() : payload,
                          ""));
              appendLine(signed);
              return signed;
            } catch (IOException | RuntimeException exception) {
              throw new CompletionException(exception);
            }
          },
          executor);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  /** Polls all peer journals for new verified envelopes (skips own file and already-seen seqs). */
  public CompletableFuture<List<NetworkEnvelope>> poll() {
    try {
      return CompletableFuture.supplyAsync(
          () -> {
            try {
              ensureInitialized();
              return pollSync();
            } catch (IOException | RuntimeException exception) {
              throw new CompletionException(exception);
            }
          },
          executor);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  public CompletableFuture<Void> compactNow() {
    try {
      return CompletableFuture.runAsync(
          () -> {
            try {
              ensureInitialized();
              compactSync();
            } catch (IOException | RuntimeException exception) {
              throw new CompletionException(exception);
            }
          },
          executor);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  public long rejectedSignatureCount() {
    return rejectedSignatureLines.get();
  }

  public void shutdown() {
    executor.shutdown();
    try {
      if (!executor.awaitTermination(shutdownTimeoutSeconds, TimeUnit.SECONDS)) {
        executor.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      executor.shutdownNow();
    }
  }

  // ---------------------------------------------------------------------
  // Executor-thread internals
  // ---------------------------------------------------------------------

  private void ensureInitialized() throws IOException {
    if (initialized) {
      return;
    }
    Files.createDirectories(nodesDir);
    Files.deleteIfExists(tmpFile);
    long maxSeq = 0L;
    if (Files.isRegularFile(ownFile)) {
      for (NetworkEnvelope envelope : readCompleteEnvelopes(ownFile)) {
        maxSeq = Math.max(maxSeq, envelope.seq());
      }
    }
    nextSeq.set(maxSeq + 1L);
    initialized = true;
  }

  private void appendLine(NetworkEnvelope envelope) throws IOException {
    Files.createDirectories(nodesDir);
    byte[] bytes = (NetworkCodec.encode(envelope) + "\n").getBytes(StandardCharsets.UTF_8);
    Files.write(ownFile, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

    appendedSinceCompact++;
    long maxBytes = settings.maxJournalSizeMb() * 1024L * 1024L;
    if (appendedSinceCompact >= settings.compactAfterEvents()
        || (Files.isRegularFile(ownFile) && Files.size(ownFile) >= maxBytes)) {
      compactSync();
    }
  }

  private List<NetworkEnvelope> pollSync() throws IOException {
    List<NetworkEnvelope> result = new ArrayList<>();
    if (!Files.isDirectory(nodesDir)) {
      return result;
    }
    List<Path> files = new ArrayList<>();
    try (var stream = Files.list(nodesDir)) {
      stream
          .filter(path -> path.getFileName().toString().endsWith(LOG_SUFFIX))
          .filter(Files::isRegularFile)
          .sorted(Comparator.comparing(path -> path.getFileName().toString()))
          .forEach(files::add);
    }
    long maxReadBytes = settings.maxJournalSizeMb() * 1024L * 1024L;

    for (Path file : files) {
      String fileName = file.getFileName().toString();
      // Own file is also read so own NOTICE/ACK entries reach this node when a player rejoins
      // here; the merger ignores self UPSERT/DELETE/HEARTBEAT/PUNISH/TP_REQUEST envelopes.
      String expectedOrigin =
          fileName.substring(0, fileName.length() - LOG_SUFFIX.length()).toLowerCase(Locale.ROOT);
      readFromFile(file, fileName, expectedOrigin, maxReadBytes, result);
    }
    return List.copyOf(result);
  }

  private void readFromFile(
      Path file,
      String fileName,
      String expectedOrigin,
      long maxReadBytes,
      List<NetworkEnvelope> out)
      throws IOException {
    long size = Files.size(file);
    long position = readOffsets.getOrDefault(fileName, 0L);
    if (size < position) {
      // Peer compacted its journal via atomic replacement and the file shrank: re-read from 0.
      // Monotonic per-origin seq deduplication prevents re-applying already-processed events.
      position = 0L;
    }
    if (size <= position) {
      readOffsets.put(fileName, size);
      return;
    }

    long targetEnd = position + Math.min(size - position, maxReadBytes);
    long cursor = position;
    long lastCompleteOffset = position;
    // Read in bounded chunks until targetEnd is reached or EOF encountered.
    long readBudget = targetEnd - position;
    try (InputStream input = Files.newInputStream(file)) {
      input.skipNBytes(position);
      byte[] buffer = new byte[READ_BUFFER_BYTES];
      ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();
      boolean overflow = false;
      int chunkRemaining = (int) Math.min(READ_BUFFER_BYTES, Math.max(1L, readBudget));
      while (cursor < targetEnd) {
        int toRead = (int) Math.min((long) chunkRemaining, targetEnd - cursor);
        int read = input.read(buffer, 0, toRead);
        if (read <= 0) {
          break;
        }
        for (int i = 0; i < read; i++) {
          byte b = buffer[i];
          cursor++;
          if (b == '\n') {
            if (!overflow) {
              byte[] lineBytes = lineBuffer.toByteArray();
              int length = lineBytes.length;
              if (length > 0 && lineBytes[length - 1] == '\r') {
                length--;
              }
              if (length > 0) {
                handleLine(new String(lineBytes, 0, length, StandardCharsets.UTF_8), expectedOrigin, out);
              }
            }
            lineBuffer.reset();
            overflow = false;
            lastCompleteOffset = cursor;
          } else if (!overflow) {
            if (lineBuffer.size() < maxReadBytes) {
              lineBuffer.write(b);
            } else {
              // Absurdly long line: drop it until newline so memory stays bounded.
              lineBuffer.reset();
              overflow = true;
            }
          }
        }
      }
      readOffsets.put(fileName, lastCompleteOffset);
    }
  }

  private void handleLine(String line, String expectedOrigin, List<NetworkEnvelope> out) {
    NetworkEnvelope envelope = NetworkCodec.decode(line);
    if (envelope == null) {
      return;
    }
    if (!NetworkCodec.verify(secret, envelope)) {
      rejectedSignatureLines.incrementAndGet();
      return;
    }
    String origin = envelope.origin().toLowerCase(Locale.ROOT);
    if (origin.isBlank() || !origin.equals(expectedOrigin)) {
      return;
    }
    if (envelope.version() < 1 || envelope.version() > NetworkProtocol.VERSION) {
      return;
    }
    Long lastSeq = lastSeqByOrigin.get(origin);
    if (lastSeq != null && envelope.seq() <= lastSeq) {
      return;
    }
    lastSeqByOrigin.put(origin, envelope.seq());
    out.add(envelope);
  }

  /**
   * Atomically compacts this node's own file while preserving each kept envelope's original {@code
   * seq} and signature and keeping {@link #nextSeq} monotonically increasing. Retains the latest
   * upsert per report (unless superseded by a delete), non-expired delete tombstones, only the
   * latest heartbeat, and unexpired pending notices/punishments/teleport requests. Other event
   * types (ACKs, PINGs) are ephemeral and dropped once compacted.
   */
  private void compactSync() throws IOException {
    if (!Files.isRegularFile(ownFile)) {
      appendedSinceCompact = 0;
      return;
    }
    long now = clock.getAsLong();
    long tombstoneRetentionMs = settings.tombstoneRetentionHours() * 3_600_000L;
    long noticeRetentionMs = settings.noticeRetentionHours() * 3_600_000L;
    long punishRetentionMs = settings.punishRetentionSeconds() * 1_000L;
    long tpRetentionMs = settings.teleportTimeoutSeconds() * 1_000L;

    Map<Long, NetworkEnvelope> upserts = new HashMap<>();
    Map<Long, NetworkEnvelope> deletes = new HashMap<>();
    NetworkEnvelope heartbeat = null;
    Map<String, NetworkEnvelope> notices = new HashMap<>();
    Map<String, NetworkEnvelope> punishments = new HashMap<>();
    Map<String, NetworkEnvelope> teleports = new HashMap<>();

    for (NetworkEnvelope env : readCompleteEnvelopes(ownFile)) {
      switch (env.type()) {
        case NetworkProtocol.TYPE_UPSERT -> {
          long id = reportIdOf(env);
          if (id > 0) {
            upserts.merge(id, env, (a, b) -> b.seq() >= a.seq() ? b : a);
          }
        }
        case NetworkProtocol.TYPE_DELETE -> {
          long id = env.payload().has(NetworkProtocol.FIELD_ID)
              ? env.payload().get(NetworkProtocol.FIELD_ID).getAsLong()
              : -1L;
          if (id > 0 && now - env.at() < tombstoneRetentionMs) {
            deletes.merge(id, env, (a, b) -> b.seq() >= a.seq() ? b : a);
          }
        }
        case NetworkProtocol.TYPE_HEARTBEAT -> {
          if (heartbeat == null || env.seq() > heartbeat.seq()) {
            heartbeat = env;
          }
        }
        case NetworkProtocol.TYPE_NOTICE -> {
          if (now - env.at() < noticeRetentionMs) {
            notices.put(env.id(), env);
          }
        }
        case NetworkProtocol.TYPE_PUNISH -> {
          if (now - env.at() < punishRetentionMs) {
            punishments.put(env.id(), env);
          }
        }
        case NetworkProtocol.TYPE_TP_REQUEST -> {
          if (now - env.at() < tpRetentionMs) {
            teleports.put(env.id(), env);
          }
        }
        default -> {
          // ACK and other ephemeral markers are not retained past compaction.
        }
      }
    }

    Map<Long, NetworkEnvelope> keptBySeq = new TreeMap<>();
    for (Map.Entry<Long, NetworkEnvelope> entry : upserts.entrySet()) {
      NetworkEnvelope delete = deletes.get(entry.getKey());
      if (delete == null || delete.seq() <= entry.getValue().seq()) {
        keptBySeq.put(entry.getValue().seq(), entry.getValue());
      }
    }
    for (NetworkEnvelope delete : deletes.values()) {
      keptBySeq.put(delete.seq(), delete);
    }
    if (heartbeat != null) {
      keptBySeq.put(heartbeat.seq(), heartbeat);
    }
    for (NetworkEnvelope env : notices.values()) {
      keptBySeq.put(env.seq(), env);
    }
    for (NetworkEnvelope env : punishments.values()) {
      keptBySeq.put(env.seq(), env);
    }
    for (NetworkEnvelope env : teleports.values()) {
      keptBySeq.put(env.seq(), env);
    }

    Path tmp = tmpFile;
    Files.createDirectories(nodesDir);
    try (var writer =
        Files.newBufferedWriter(
            tmp,
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE)) {
      for (NetworkEnvelope env : keptBySeq.values()) {
        writer.write(NetworkCodec.encode(env));
        writer.write('\n');
      }
    }
    try {
      Files.move(
          tmp,
          ownFile,
          StandardCopyOption.REPLACE_EXISTING,
          StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException exception) {
      Files.move(tmp, ownFile, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
    appendedSinceCompact = 0;
  }

  private static long reportIdOf(NetworkEnvelope env) {
    try {
      if (env.payload().has(NetworkProtocol.FIELD_REPORT_ID)) {
        return env.payload().get(NetworkProtocol.FIELD_REPORT_ID).getAsLong();
      }
      if (env.payload().has(NetworkProtocol.FIELD_REPORT)
          && env.payload().get(NetworkProtocol.FIELD_REPORT).isJsonObject()) {
        JsonObject report = env.payload().getAsJsonObject(NetworkProtocol.FIELD_REPORT);
        return report.get("id").getAsLong();
      }
    } catch (RuntimeException ignored) {
      // Malformed optional payload field; skip compaction entry.
    }
    return -1L;
  }

  /** Reads complete newline-terminated lines of a file (drops a trailing partial line). */
  private List<NetworkEnvelope> readCompleteEnvelopes(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    long size = Files.size(file);
    if (size > 0 && !endsWithNewline(file, size)) {
      if (!lines.isEmpty()) {
        lines = new ArrayList<>(lines);
        lines.remove(lines.size() - 1);
      }
    } else {
      // A trailing blank line is just the terminator after the last newline; remove empties.
      while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
        lines = new ArrayList<>(lines);
        lines.remove(lines.size() - 1);
      }
    }
    List<NetworkEnvelope> envelopes = new ArrayList<>(lines.size());
    for (String line : lines) {
      NetworkEnvelope env = NetworkCodec.decode(line);
      if (env != null
          && NetworkCodec.verify(secret, env)
          && env.origin().equalsIgnoreCase(nodeId)) {
        envelopes.add(env);
      } else if (env != null) {
        rejectedSignatureLines.incrementAndGet();
      }
    }
    envelopes.sort(Comparator.comparingLong(NetworkEnvelope::seq));
    return envelopes;
  }

  private static boolean endsWithNewline(Path file, long size) throws IOException {
    try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ)) {
      channel.position(size - 1L);
      ByteBuffer buffer = ByteBuffer.allocate(1);
      int read = channel.read(buffer);
      return read == 1 && buffer.array()[0] == '\n';
    }
  }
}
