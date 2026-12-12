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
 * Covers {@link ServerCoreDetector#classify} and {@link ServerCoreDetector#label} without a live
 * server, plus the never-throwing behavior of the real probes.
 */
class ServerCoreDetectorTest {

  @Test
  void leavesMarkerWinsOverAllPaperMarkers() {

    // Leaves is a Paper fork: a real Leaves server has the Leaves marker AND the Paper marker.
    assertEquals(
        ServerCoreDetector.Core.LEAVES,
        ServerCoreDetector.classify(true, false, false, true, true));
  }

  @Test
  void foliaMarkerWinsOverPaperMarkers() {

    // Folia is a Paper fork: Folia marker present together with the Paper marker.
    assertEquals(
        ServerCoreDetector.Core.FOLIA,
        ServerCoreDetector.classify(false, true, false, true, true));
  }

  @Test
  void purpurMarkerBeatsGenericPaper() {

    assertEquals(
        ServerCoreDetector.Core.PURPUR,
        ServerCoreDetector.classify(false, false, true, true, true));
  }

  @Test
  void plainPaperIsReportedAsPaperFamily() {

    // No Leaves/Folia/Purpur marker, but the Paper marker is present.
    assertEquals(
        ServerCoreDetector.Core.PAPER,
        ServerCoreDetector.classify(false, false, false, true, true));
  }

  @Test
  void spigotIsDetectedWhenNoPaperMarkerExists() {

    // Only the Spigot floor marker is present.
    assertEquals(
        ServerCoreDetector.Core.SPIGOT,
        ServerCoreDetector.classify(false, false, false, false, true));
  }

  @Test
  void headlessRunClassifiesAsUnknown() {

    // No marker is loadable (unit-test JVM, no server): everything false.
    assertEquals(ServerCoreDetector.Core.UNKNOWN, ServerCoreDetector.classify(false, false, false, false, false));
  }

  @Test
  void precedenceIsMostSpecificFirst() {

    // Even when several markers coexist, the most-specific wins.
    assertEquals(ServerCoreDetector.Core.LEAVES, ServerCoreDetector.classify(true, true, true, true, true));
    assertEquals(ServerCoreDetector.Core.FOLIA, ServerCoreDetector.classify(false, true, true, true, true));
    assertEquals(ServerCoreDetector.Core.PURPUR, ServerCoreDetector.classify(false, false, true, true, true));
  }

  @Test
  void labelsAreStableAndNullSafe() {

    assertEquals("Leaves", ServerCoreDetector.label(ServerCoreDetector.Core.LEAVES));
    assertEquals("Folia", ServerCoreDetector.label(ServerCoreDetector.Core.FOLIA));
    assertEquals("Purpur", ServerCoreDetector.label(ServerCoreDetector.Core.PURPUR));
    assertEquals("Spigot", ServerCoreDetector.label(ServerCoreDetector.Core.SPIGOT));
    assertEquals("unknown", ServerCoreDetector.label(ServerCoreDetector.Core.UNKNOWN));
    assertEquals("unknown", ServerCoreDetector.label(null));
  }

  @Test
  void realProbesNeverThrowHeadless() {

    // On a bare test JVM no server class is present; the probes must return false, not throw.
    assertFalse(ServerCoreDetector.hasRegionScheduler());
    assertFalse(ServerCoreDetector.classExists("com.reportdesk.util.DoesNotExist"));
    assertTrue(ServerCoreDetector.classExists("com.reportdesk.util.ServerCoreDetector"));

    // detect() must complete without throwing and resolve to a concrete enum constant.
    ServerCoreDetector.Core detected = ServerCoreDetector.detect();

    assertEquals(ServerCoreDetector.Core.UNKNOWN, detected);
  }
}
