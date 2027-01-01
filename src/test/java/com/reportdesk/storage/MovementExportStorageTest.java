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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.PluginConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Storage tests for trajectory JSON export and evidence retention reuse (roadmap R4). */
class MovementExportStorageTest {

  @TempDir Path temp;

  private final List<String> warnings = new java.util.ArrayList<>();

  private FileStorage storage;

  @BeforeEach
  void setUp() {

    PluginConfig.Storage settings =
        new PluginConfig.Storage("data", false, 0, 60, 5, 1_000_000, 0L);

    storage = new FileStorage(temp, settings, warnings::add);
  }

  @AfterEach
  void tearDown() {

    if (storage != null) {

      storage.shutdown();
    }
  }

  @Test
  void writesAndReadsMovementJsonAndReturnsEmptyForMissingOrCorruptFiles() {

    String name = "movement-Steve-20270101-120000-000.json";

    String json = "{\"schema\":\"movement-export-v1\",\"samples\":[{\"t\":1}]}";

    assertEquals("", storage.readMovementExport(name).join(), "missing file yields empty");

    Path written = storage.writeMovementExport(name, json).join();

    assertEquals(name, written.getFileName().toString());

    assertEquals(json, storage.readMovementExport(name).join());

    storage.writeMovementExport(name, "{corrupt").join();

    // Corrupt JSON is returned as text; MovementExport.parse turns it into an empty document.
    assertEquals("{corrupt", storage.readMovementExport(name).join());
  }

  @Test
  void rejectsPathTraversalInExportNames() {

    assertThrows(
        CompletionException.class,
        () -> storage.writeMovementExport("../escape.json", "{}").join());

    assertThrows(
        CompletionException.class,
        () -> storage.writeMovementExport("movement-..-x.json", "{}").join());

    assertThrows(
        CompletionException.class,
        () -> storage.writeMovementExport("/tmp/movement-x.json", "{}").join());
  }

  @Test
  void movementExportsShareEvidenceRetentionPolicy() throws Exception {

    String oldName = "movement-Steve-20260101-000000-000.json";

    Path old = storage.writeMovementExport(oldName, "{}").join();

    Files.setLastModifiedTime(old, FileTime.fromMillis(System.currentTimeMillis() - 86_400_000L * 30L));

    Path fresh = storage.writeMovementExport("movement-Alex-20270101-000000-000.json", "{}").join();

    int removed = storage.purgeEvidenceBefore(System.currentTimeMillis() - 86_400_000L * 7L).join();

    assertEquals(1, removed, "only the expired movement export is removed");

    assertTrue(!Files.exists(old));

    assertTrue(Files.exists(fresh));
  }
}
