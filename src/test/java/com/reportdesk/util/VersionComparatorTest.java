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

package com.reportdesk.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Pins the version comparison the update check relies on. A wrong answer here either hides a
 * real update or nags every server owner about an update that does not exist, so the cases cover
 * the tag shapes a release page actually publishes.
 */
class VersionComparatorTest {

  @Test
  void equalVersionsCompareAsZero() {

    assertEquals(0, VersionComparator.compare("1.3.0", "1.3.0"));

    assertEquals(0, VersionComparator.compare("v1.3.0", "1.3.0"));

    // A missing numeric segment counts as zero.
    assertEquals(0, VersionComparator.compare("1.3", "1.3.0"));

    assertEquals(0, VersionComparator.compare("1.3.0.0", "1.3"));
  }

  @Test
  void newerVersionsAreDetected() {

    assertTrue(VersionComparator.isNewer("1.4.0", "1.3.0"));

    assertTrue(VersionComparator.isNewer("1.3.1", "1.3.0"));

    assertTrue(VersionComparator.isNewer("2.0", "1.9.9"));

    assertTrue(VersionComparator.isNewer("v1.10.0", "1.9.0"));

    assertTrue(VersionComparator.isNewer("1.3.0", "1.2.9"));

    // Numeric comparison, not string comparison: 10 > 9.
    assertTrue(VersionComparator.isNewer("1.10", "1.9"));
  }

  @Test
  void olderAndEqualVersionsAreNotReportedAsUpdates() {

    assertFalse(VersionComparator.isNewer("1.2.0", "1.3.0"));

    assertFalse(VersionComparator.isNewer("1.3.0", "1.3.0"));

    assertFalse(VersionComparator.isNewer("v1.3.0", "1.3.0"));

    assertFalse(VersionComparator.isNewer("1.9", "1.10"));
  }

  @Test
  void prereleaseSortsBelowTheRelease() {

    assertTrue(VersionComparator.isNewer("1.3.0", "1.3.0-beta"));

    assertFalse(VersionComparator.isNewer("1.3.0-beta", "1.3.0"));

    assertTrue(VersionComparator.isNewer("1.3.0-beta.2", "1.3.0-beta.1"));

    assertTrue(VersionComparator.isNewer("1.3.0-rc1", "1.3.0-beta"));

    assertFalse(VersionComparator.isNewer("1.3.0-beta", "1.3.0-rc1"));
  }

  @Test
  void blankAndMalformedInputNeverThrows() {

    assertEquals(0, VersionComparator.compare("", ""));

    assertEquals(0, VersionComparator.compare(null, null));

    assertTrue(VersionComparator.isNewer("1.0", ""));

    assertFalse(VersionComparator.isNewer("", "1.0"));

    assertFalse(VersionComparator.isNewer(null, "1.0"));

    // Garbage that cannot be ordered is treated as zero, never as an update.
    assertFalse(VersionComparator.isNewer("not-a-version", "1.0"));

    assertTrue(VersionComparator.isNewer("1.0", "not-a-version"));
  }

  @Test
  void snapshotStyleSuffixesStayOlderThanTheRelease() {

    assertTrue(VersionComparator.isNewer("1.3.0", "1.3.0-SNAPSHOT"));

    assertFalse(VersionComparator.isNewer("1.3.0-SNAPSHOT", "1.3.0"));
  }
}
