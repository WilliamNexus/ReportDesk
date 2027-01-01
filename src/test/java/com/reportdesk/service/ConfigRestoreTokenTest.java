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

package com.reportdesk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Token resolution tests for {@code /reports config restore} (roadmap R2). */
class ConfigRestoreTokenTest {

  private static final List<String> BACKUPS =
      List.of("config-20270101-120000-000.yml", "config-20261231-090000-123.yml");

  @Test
  void latestResolvesToTheNewestBackup() {

    assertEquals("config-20270101-120000-000.yml", ConfigEditService.resolveBackupToken(BACKUPS, "latest"));

    assertEquals(
        "config-20270101-120000-000.yml", ConfigEditService.resolveBackupToken(BACKUPS, "LATEST"));
  }

  @Test
  void numericTokensIndexNewestFirstOneBased() {

    assertEquals(
        "config-20270101-120000-000.yml", ConfigEditService.resolveBackupToken(BACKUPS, "1"));

    assertEquals(
        "config-20261231-090000-123.yml", ConfigEditService.resolveBackupToken(BACKUPS, "2"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "0"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "3"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "-1"));
  }

  @Test
  void literalNamesAndTimestampsResolveExactly() {

    assertEquals(
        "config-20261231-090000-123.yml",
        ConfigEditService.resolveBackupToken(BACKUPS, "20261231-090000-123"));

    assertEquals(
        "config-20261231-090000-123.yml",
        ConfigEditService.resolveBackupToken(BACKUPS, "config-20261231-090000-123.yml"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "20261231-090000-999"));
  }

  @Test
  void traversalAndAbsolutePathsNeverResolve() {

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "../config-20270101-120000-000.yml"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "/etc/passwd"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "C:\\backups\\config.yml"));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, ".."));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "latest/../../x"));
  }

  @Test
  void blankTokensAndEmptyListsYieldNothing() {

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, null));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, ""));

    assertNull(ConfigEditService.resolveBackupToken(BACKUPS, "   "));

    assertNull(ConfigEditService.resolveBackupToken(List.of(), "latest"));

    assertNull(ConfigEditService.resolveBackupToken(List.of(), "1"));
  }
}
