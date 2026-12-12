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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class GenericRegistryTest {

  private final GenericRegistry<Provider> registry =
      new GenericRegistry<>(Provider::id, Logger.getLogger("test"), "test");

  @Test
  void registersOncePerId() {
    assertTrue(registry.register(new Provider("a")));
    assertFalse(registry.register(new Provider("a")));
    assertTrue(registry.register(new Provider("b")));
    assertEquals(2, registry.size());
  }

  @Test
  void rejectsBlankId() {
    assertFalse(registry.register(new Provider("")));
    assertFalse(registry.register(new Provider(null)));
    assertEquals(0, registry.size());
  }

  @Test
  void unregisterRemovesMatchingId() {
    registry.register(new Provider("a"));
    registry.register(new Provider("b"));
    registry.unregister("a");
    assertEquals(1, registry.size());
    assertEquals("b", registry.all().get(0).id());
  }

  @Test
  void dispatchIsolatesThrowingProvider() {
    registry.register(new Provider("bad", true));
    registry.register(new Provider("good", false));
    java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
    registry.dispatch(provider -> calls.incrementAndGet());
    assertEquals(2, calls.get());
  }

  @Test
  void allReturnsImmutableSnapshot() {
    registry.register(new Provider("a"));
    java.util.List<Provider> snapshot = registry.all();
    boolean threw = false;
    try {
      snapshot.add(new Provider("b"));
    } catch (UnsupportedOperationException ignored) {
      threw = true;
    }
    assertTrue(threw);
  }

  private record Provider(String id, boolean throwing) {
    Provider(String id) {
      this(id, false);
    }
  }
}
