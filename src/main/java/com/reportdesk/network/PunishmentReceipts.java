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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Node-local persistent receipt ledger of recently executed cross-server punishment envelope ids.
 *
 * <p>Punishment retention in the shared journal ({@code network.punish-retention-seconds}) exceeds
 * a node restart, and an in-memory deduplication set would forget delivered envelopes on reboot.
 * Persisting each executed envelope id BEFORE running its command closes that double-execution
 * window. All methods must be called off the server main thread (on the journal executor).
 */
public final class PunishmentReceipts {

  private final int maxEntries;
  private final long retentionMillis;
  private final LinkedHashMap<String, Long> entries = new LinkedHashMap<>();

  public PunishmentReceipts(int maxEntries, long retentionMillis) {
    this.maxEntries = Math.max(64, maxEntries);
    this.retentionMillis = Math.max(1_000L, retentionMillis);
  }

  /** In-memory check; blank ids are treated as already handled (never executed). */
  public synchronized boolean hasHandled(String id, long now) {
    if (id == null || id.isBlank()) {
      return true;
    }
    Long expiresAt = entries.get(id);
    if (expiresAt == null) {
      return false;
    }
    if (now >= expiresAt) {
      entries.remove(id);
      return false;
    }
    return true;
  }

  /**
   * Atomically persists the receipt for {@code id} and returns true iff this call claimed it (the
   * caller should execute the command). Returns false without writing when already present.
   */
  public synchronized boolean claimAndPersist(Path file, String id, long now) throws IOException {
    String cleanId = NetworkProtocol.clean(id, 64);
    if (cleanId.isEmpty() || file == null) {
      return false;
    }
    prune(now);
    Long existing = entries.get(cleanId);
    if (existing != null && existing > now) {
      return false;
    }
    entries.put(cleanId, now + retentionMillis);
    trimLocked();
    saveLocked(file);
    return true;
  }

  /** Loads unexpired receipts from disk. Corrupt lines are skipped; unreadable files start empty. */
  public synchronized void loadFrom(Path file, long now) {
    entries.clear();
    if (file == null || !Files.isRegularFile(file)) {
      return;
    }
    List<String> lines;
    try {
      lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    } catch (IOException | RuntimeException exception) {
      return;
    }
    for (String line : lines) {
      if (line == null) {
        continue;
      }
      int tab = line.indexOf('\t');
      if (tab <= 0) {
        continue;
      }
      String id = NetworkProtocol.clean(line.substring(0, tab), 64);
      long expiresAt;
      try {
        expiresAt = Long.parseLong(line.substring(tab + 1).trim());
      } catch (NumberFormatException | IndexOutOfBoundsException exception) {
        continue;
      }
      if (!id.isEmpty() && expiresAt > now) {
        entries.put(id, expiresAt);
      }
    }
    trimLocked();
  }

  public synchronized int size() {
    return entries.size();
  }

  private void prune(long now) {
    entries.entrySet().removeIf(entry -> entry.getValue() <= now);
  }

  private void trimLocked() {
    while (entries.size() > maxEntries) {
      Iterator<String> it = entries.keySet().iterator();
      it.next();
      it.remove();
    }
  }

  private void saveLocked(Path file) throws IOException {
    Path parent = file.getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
    StringBuilder body = new StringBuilder();
    for (var entry : entries.entrySet()) {
      body.append(entry.getKey()).append('\t').append(entry.getValue()).append('\n');
    }
    Files.writeString(
        tmp,
        body.toString(),
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING,
        StandardOpenOption.WRITE);
    try {
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException exception) {
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }
}
