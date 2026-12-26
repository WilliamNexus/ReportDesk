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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentReceiptsTest {

  @TempDir Path dir;

  @Test
  void claimedReceiptSurvivesRestartWithinRetentionWindow() throws Exception {
    Path file = dir.resolve("receipts.log");
    long now = 1_000_000L;

    PunishmentReceipts first = new PunishmentReceipts(100, 120_000L);
    assertFalse(first.hasHandled("env-1", now));
    assertTrue(first.claimAndPersist(file, "env-1", now));
    assertFalse(first.claimAndPersist(file, "env-1", now + 1000L), "second claim is a no-op");
    assertTrue(first.hasHandled("env-1", now + 60_000L));

    // Simulate node restart: reload persisted receipts from disk before polling the shared journal.
    PunishmentReceipts afterRestart = new PunishmentReceipts(100, 120_000L);
    afterRestart.loadFrom(file, now + 60_000L);
    assertTrue(afterRestart.hasHandled("env-1", now + 60_000L));
    assertFalse(afterRestart.claimAndPersist(file, "env-1", now + 60_000L));

    // After retention expires, the entry is pruned and no longer blocks (journal no longer keeps it).
    assertFalse(afterRestart.hasHandled("env-1", now + 121_000L));

    PunishmentReceipts afterExpiryRestart = new PunishmentReceipts(100, 120_000L);
    afterExpiryRestart.loadFrom(file, now + 121_000L);
    assertFalse(afterExpiryRestart.hasHandled("env-1", now + 121_000L));
  }

  @Test
  void blankIdsAreNeverExecutedAndCorruptLinesAreSkipped() throws Exception {
    Path file = dir.resolve("receipts.log");
    java.nio.file.Files.writeString(file, "bad-line\n\t123\tx\tbad\nvalid\t9999999999999\n");
    PunishmentReceipts receipts = new PunishmentReceipts(64, 60_000L);
    receipts.loadFrom(file, 1_000L);
    assertTrue(receipts.hasHandled("valid", 1_000L));
    assertTrue(receipts.hasHandled("", 1_000L));
    assertTrue(receipts.hasHandled(null, 1_000L));
    assertFalse(receipts.hasHandled("other", 1_000L));
  }
}
