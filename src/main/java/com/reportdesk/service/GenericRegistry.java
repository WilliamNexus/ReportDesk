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

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Explicit, order-preserving registry for one extension SPI. Registration is keyed by a stable
 * id (duplicates ignored). Dispatch isolates exceptions per provider so one misbehaving extension
 * never breaks the core workflow or other providers.
 *
 * @param <T> the SPI type
 */
public final class GenericRegistry<T> implements ExtensionRegistry<T> {

  private final java.util.concurrent.CopyOnWriteArrayList<T> providers =
      new java.util.concurrent.CopyOnWriteArrayList<>();

  private final Function<T, String> idOf;

  private final java.util.logging.Logger logger;

  private final String label;

  public GenericRegistry(
      Function<T, String> idOf, java.util.logging.Logger logger, String label) {
    this.idOf = idOf;
    this.logger = logger;
    this.label = label;
  }

  /** Registers a provider; returns true when a new provider was added. */
  public boolean register(T provider) {
    if (provider == null) {
      return false;
    }
    String id;
    try {
      id = idOf.apply(provider);
    } catch (Throwable throwable) {
      logger.warning(label + " provider rejected: id() failed: " + throwable.getMessage());
      return false;
    }
    if (id == null || id.isBlank()) {
      return false;
    }
    for (T existing : providers) {
      try {
        if (id.equals(idOf.apply(existing))) {
          return false;
        }
      } catch (Throwable ignored) {
        // Skip a broken existing entry during the duplicate check.
      }
    }
    providers.add(provider);
    return true;
  }

  /** Removes every provider with the given id. */
  public void unregister(String id) {
    if (id == null) {
      return;
    }
    providers.removeIf(provider -> {
      try {
        return id.equals(idOf.apply(provider));
      } catch (Throwable ignored) {
        return false;
      }
    });
  }

  /** Immutable snapshot of the registered providers in registration order. */
  public List<T> all() {
    return List.copyOf(providers);
  }

  public int size() {
    return providers.size();
  }

  /** Invokes an operation on every provider, isolating failures individually. */
  public void dispatch(Consumer<T> operation) {
    for (T provider : providers) {
      String id = "<unknown>";
      try {
        id = idOf.apply(provider);
        operation.accept(provider);
      } catch (Throwable throwable) {
        logger.warning(label + " provider '" + id + "' failed: " + throwable.getMessage());
      }
    }
  }
}
