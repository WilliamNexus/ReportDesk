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

package com.reportdesk.api;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ReportDeskAPIProviderTest {

  @Test
  void providerReturnsEmptyWithoutServer() {
    // No Bukkit server in unit tests: resolution must be graceful, never throw.
    assertTrue(ReportDeskAPIProvider.get().isEmpty());
  }

  @Test
  void getOrThrowThrowsWhenUnavailable() {
    assertThrows(IllegalStateException.class, ReportDeskAPIProvider::getOrThrow);
  }
}
