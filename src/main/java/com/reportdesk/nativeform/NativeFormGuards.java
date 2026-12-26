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

package com.reportdesk.nativeform;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side anti-double-submit guards for native dialog callbacks.
 *
 * <p>Paper's {@code ClickCallback.Options.uses} may be set &gt; 1 so a form can re-submit after a
 * validation error. That means the same callback can legally fire more than once. Each dialog
 * instance mints one token per logical action; consuming a token succeeds at most once, and an
 * in-memory per-player cooldown blocks rapid cross-form spam. All state is pure memory and bounded.
 */
public final class NativeFormGuards {

  public static final int DEFAULT_MAX_TOKENS = 8192;

  private final int maxTokens;

  private final Map<String, Boolean> consumedTokens;

  private final Map<UUID, Long> lastSubmitAt = new ConcurrentHashMap<>();

  public NativeFormGuards() {
    this(DEFAULT_MAX_TOKENS);
  }

  public NativeFormGuards(int maxTokens) {
    this.maxTokens = Math.max(16, maxTokens);
    this.consumedTokens =
        new LinkedHashMap<>(64, 0.75f, true) {
          @Override
          protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > NativeFormGuards.this.maxTokens;
          }
        };
  }

  /** Marks {@code token} consumed; returns true exactly once for a given non-blank token. */
  public synchronized boolean tryConsume(String token) {
    if (token == null || token.isBlank()) {
      return false;
    }
    if (consumedTokens.containsKey(token)) {
      return false;
    }
    consumedTokens.put(token, Boolean.TRUE);
    return true;
  }

  public synchronized boolean isConsumed(String token) {
    return token != null && consumedTokens.containsKey(token);
  }

  /** Returns true and records the attempt when outside the cooldown window; false otherwise. */
  public boolean checkAndMarkCooldown(UUID playerId, long cooldownMillis, long nowMillis) {
    if (playerId == null) {
      return false;
    }
    if (cooldownMillis <= 0L) {
      lastSubmitAt.put(playerId, nowMillis);
      return true;
    }
    boolean[] allowed = {false};
    lastSubmitAt.compute(
        playerId,
        (id, last) -> {
          if (last == null || nowMillis - last >= cooldownMillis || nowMillis < last) {
            allowed[0] = true;
            return nowMillis;
          }
          return last;
        });
    return allowed[0];
  }

  public Long lastSubmitAt(UUID playerId) {
    return playerId == null ? null : lastSubmitAt.get(playerId);
  }

  public void forget(UUID playerId) {
    if (playerId != null) {
      lastSubmitAt.remove(playerId);
    }
  }

  /** Drops cooldown entries older than {@code maxIdleMillis} to bound memory between quits. */
  public void pruneCooldowns(long nowMillis, long maxIdleMillis) {
    if (maxIdleMillis <= 0L) {
      return;
    }
    lastSubmitAt.entrySet().removeIf(e -> nowMillis - e.getValue() > maxIdleMillis);
  }

  public synchronized int consumedTokenCount() {
    return consumedTokens.size();
  }
}
