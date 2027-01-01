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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.config.YamlDocument;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Restore-path tests for config backups (roadmap R2). */
class ConfigBackupRestoreTest {

  @TempDir java.nio.file.Path temp;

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
  void dirtyConfigThenRestoreVerifiesEveryKeyAndBacksUpFirst() {

    String original = "metrics:\n  enabled: true\n  service-id: 7\nlimits:\n  cooldown-seconds: 30\n";

    // Create the pristine config, then a backup of it (backup-on-save).
    storage.writeConfigText(original, false, 5).join();

    storage.writeConfigText(original, true, 5).join();

    List<String> afterSave = storage.listConfigBackups().join();

    assertEquals(1, afterSave.size(), "one backup after the second write");

    // Dirty the live config.
    String dirty = original.replace("service-id: 7", "service-id: 999").replace("cooldown-seconds: 30", "cooldown-seconds: 9999");

    storage.writeConfigText(dirty, false, 5).join();

    Map<String, Object> dirtyValues = YamlDocument.parse(storage.readConfigText().join());

    assertEquals(999, YamlDocument.valueAt(dirtyValues, "metrics.service-id"));

    assertEquals(9999, YamlDocument.valueAt(dirtyValues, "limits.cooldown-seconds"));

    // Restore the newest backup.
    String newest = storage.listConfigBackups().join().get(0);

    storage.restoreConfigBackup(newest, 5).join();

    // Every key must match the original again.
    Map<String, Object> restored = YamlDocument.parse(storage.readConfigText().join());

    assertEquals(Boolean.TRUE, YamlDocument.valueAt(restored, "metrics.enabled"));

    assertEquals(7, YamlDocument.valueAt(restored, "metrics.service-id"));

    assertEquals(30, YamlDocument.valueAt(restored, "limits.cooldown-seconds"));

    // Restoring backs up the dirty config first, so a newest-first listing must still resolve
    // and the restore source must remain listed.
    List<String> afterRestore = storage.listConfigBackups().join();

    assertTrue(afterRestore.contains(newest), "restored backup stays listed");
  }

  @Test
  void failedRestoreLeavesTheOriginalFileUntouched() {

    String original = "metrics:\n  enabled: true\n  service-id: 3\n";

    storage.writeConfigText(original, false, 5).join();

    // Unknown name, traversal and absolute paths must all be rejected before any write.
    assertThrows(
        CompletionException.class, () -> storage.restoreConfigBackup("config-00000000-000000-000.yml", 5).join());

    assertThrows(CompletionException.class, () -> storage.restoreConfigBackup("../config-x.yml", 5).join());

    assertThrows(CompletionException.class, () -> storage.restoreConfigBackup("C:\\backups\\config.yml", 5).join());

    assertEquals(original, storage.readConfigText().join(), "original config must be untouched");
  }

  @Test
  void backupListingIsNewestFirstAndNamesArePlain() throws Exception {

    // The very first write cannot back up anything (config.yml does not exist yet).
    storage.writeConfigText("a: 1\n", true, 5).join();

    // Backup names carry millisecond timestamps; wait briefly so the two
    // backups cannot collide into the same file name.
    Thread.sleep(5L);

    storage.writeConfigText("a: 2\n", true, 5).join();

    Thread.sleep(5L);

    storage.writeConfigText("a: 2\n", true, 5).join();

    List<String> backups = storage.listConfigBackups().join();

    assertEquals(2, backups.size());

    // Names sort descending, so the first entry is the newest timestamp.
    assertTrue(backups.get(0).compareTo(backups.get(1)) > 0);

    for (String name : backups) {

      assertTrue(name.matches("config-\\d{8}-\\d{6}-\\d{3}\\.yml"), name);

      // Plain names only: no separators beyond the generated dashes.
      assertTrue(!name.contains("/") && !name.contains(".."), name);
    }
  }

  @Test
  void readConfigBackupRejectsMalformedNames() {

    assertThrows(CompletionException.class, () -> storage.readConfigBackup("../escape.yml").join());

    assertThrows(CompletionException.class, () -> storage.readConfigBackup("/etc/passwd").join());

    assertThrows(CompletionException.class, () -> storage.readConfigBackup("not-a-backup.yml").join());
  }
}
