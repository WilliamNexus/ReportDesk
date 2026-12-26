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

import com.reportdesk.core.Report;
import com.reportdesk.core.ReportRepository;

/**
 * Allocates positive {@code long} report ids that never collide across backend servers without a
 * central lock or shared database. The top 20 bits hold a stable hash of the node id; the low 32
 * bits hold a local sequence counter initialized from the highest local value seen for that prefix
 * and checked against the repository for collisions.
 */
public final class NetworkIdGenerator {

  private static final int NODE_BITS = 20;
  private static final int LOW_MASK_BITS = 32;
  private static final long LOW_MASK = 0xFFFFFFFFL;

  private final long prefix;
  private long nextLow;
  private boolean initialized;

  public NetworkIdGenerator(String nodeId) {
    String normalized = NetworkProtocol.normalizeNodeId(nodeId);
    this.prefix = Math.floorMod(normalized.hashCode(), 1 << NODE_BITS);
  }

  /** Generates the next unused positive id for this node. */
  public synchronized long nextId(ReportRepository repository) {
    if (!initialized) {
      long maxLow = 0L;
      if (repository != null) {
        for (Report existing : repository.snapshot()) {
          if (existing.id() > 0L && (existing.id() >> LOW_MASK_BITS) == prefix) {
            maxLow = Math.max(maxLow, existing.id() & LOW_MASK);
          }
        }
      }
      nextLow = maxLow + 1L;
      initialized = true;
    }
    long candidate;
    do {
      candidate = (prefix << LOW_MASK_BITS) | (nextLow & LOW_MASK);
      nextLow = (nextLow + 1L) & LOW_MASK;
    } while (repository != null && repository.contains(candidate));
    return candidate;
  }
}
