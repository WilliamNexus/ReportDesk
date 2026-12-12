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

/** Read/write view of one extension registry, exposed to third-party plugins. */
public interface ExtensionRegistry<T> {

  /** Registers a provider keyed by its id; returns true when newly added. */
  boolean register(T provider);

  /** Removes every provider with the given id. */
  void unregister(String id);

  /** Immutable snapshot in registration order. */
  List<T> all();

  int size();

  /** Invokes an operation on every provider with per-provider exception isolation. */
  void dispatch(Consumer<T> operation);
}
