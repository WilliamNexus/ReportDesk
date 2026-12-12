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

import com.reportdesk.core.Verdict;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;

/**
 * Write surface for integrations. Every method returns a {@link CompletableFuture} and is safe to
 * call from any thread: when the caller is already on the server main thread the work runs inline
 * and the returned future is already completed; otherwise the work is scheduled on the main thread.
 *
 * <p>All actions delegate to the existing workflow services, so cooldowns, validation, auditing,
 * notifications and lifecycle events behave exactly as they do for the in-game commands.
 *
 * <p><b>Actors</b>: methods that take a {@code String actorName} represent a non-player actor
 * (console, web console or another plugin). Use a recognizable name such as {@code "MyPlugin"};
 * it appears in the audit log. Methods that take a {@link Player} use that player's identity.
 */
public interface ReportActions {

  /** Creates a player report. Applies the same validation and rate limits as {@code /report}. */
  CompletableFuture<ActionResult> submit(
      Player reporter, String targetName, String category, String detail);

  /** Creates a system-generated report (no reporter identity, bypasses player limits). */
  CompletableFuture<ActionResult> submitSystem(String targetName, String category, String detail);

  CompletableFuture<ActionResult> claim(long reportId, Player staff);

  CompletableFuture<ActionResult> claim(long reportId, String actorName);

  CompletableFuture<ActionResult> close(
      long reportId, Verdict verdict, Player staff, String note);

  CompletableFuture<ActionResult> close(
      long reportId, Verdict verdict, String actorName, String note);

  CompletableFuture<ActionResult> reopen(long reportId, String actorName);

  CompletableFuture<ActionResult> addNote(long reportId, String actorName, String text);

  /** @param staff true for a staff reply (notifies the reporter), false for a player reply. */
  CompletableFuture<ActionResult> addReply(
      long reportId, String actorName, String text, boolean staff);

  CompletableFuture<ActionResult> release(long reportId, String actorName);

  CompletableFuture<ActionResult> delete(long reportId, String actorName);

  /** Flushes pending report writes to disk. Safe to call asynchronously. */
  CompletableFuture<Void> flush();

  /** Stable zero UUID used for non-player actors. */
  UUID CONSOLE_UUID = new UUID(0L, 0L);
}
