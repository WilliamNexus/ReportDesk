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

package com.reportdesk.web;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded, in-memory status history for web-console export and maintenance tasks (roadmap R6).
 *
 * <p>Tasks are recorded when an HTTP request starts asynchronous work and completed (or failed)
 * when that work returns. Nothing is persisted and no IO or Bukkit call happens here, so the
 * registry stays off the main thread and costs O(1) per request. Capacity comes from
 * {@code web-api.task-history-limit} in {@code config.yml}.
 */
public final class WebTaskRegistry {

  /** Non-secret status snapshot of one task; never carries a session token. */
  public record Task(
      String id,
      String type,
      String owner,
      String status,
      long createdAt,
      long finishedAt,
      String message) {

    public boolean ok() {
      return "SUCCESS".equals(status);
    }
  }

  private final int capacity;

  private final Deque<Task> tasks = new ConcurrentLinkedDeque<>();

  private final AtomicLong sequence = new AtomicLong();

  private final java.util.function.LongSupplier now;

  public WebTaskRegistry(int capacity) {
    this(capacity, System::currentTimeMillis);
  }

  public WebTaskRegistry(int capacity, java.util.function.LongSupplier now) {
    this.capacity = Math.max(1, capacity);
    this.now = now == null ? System::currentTimeMillis : now;
  }

  /** Registers a task in the {@code RUNNING} state and returns its opaque id. */
  public String begin(String type, String owner) {
    long current = now.getAsLong();
    String id = Long.toString(sequence.incrementAndGet(), 36);
    String cleanType = type == null ? "task" : type.trim().toLowerCase(Locale.ROOT);
    String cleanOwner = owner == null ? "" : owner.trim();
    tasks.push(new Task(id, cleanType, cleanOwner, "RUNNING", current, 0L, ""));
    trim();
    return id;
  }

  public void succeed(String id, String message) {
    finish(id, "SUCCESS", message);
  }

  public void fail(String id, String message) {
    finish(id, "FAILED", message);
  }

  private void finish(String id, String status, String message) {
    if (id == null) {
      return;
    }
    for (Task task : tasks) {
      if (task.id().equals(id) && "RUNNING".equals(task.status())) {
        tasks.remove(task);
        tasks.push(
            new Task(
                task.id(),
                task.type(),
                task.owner(),
                status,
                task.createdAt(),
                now.getAsLong(),
                message == null ? "" : message.trim()));
        return;
      }
    }
  }

  /**
   * Newest first. Restricted accounts only see their own tasks; sessions with {@code admin} may
   * pass {@code includeAll = true} to inspect the whole console.
   */
  public List<Map<String, Object>> snapshot(String owner, boolean includeAll) {
    List<Map<String, Object>> result = new ArrayList<>();
    String normalized = owner == null ? "" : owner.trim();
    for (Task task : tasks) {
      if (!includeAll && !task.owner().equals(normalized)) {
        continue;
      }
      Map<String, Object> item = new java.util.LinkedHashMap<>();
      item.put("id", task.id());
      item.put("type", task.type());
      item.put("owner", task.owner());
      item.put("status", task.status());
      item.put("createdAt", task.createdAt());
      item.put("finishedAt", task.finishedAt());
      item.put("message", task.message());
      result.add(item);
    }
    return result;
  }

  private void trim() {
    while (tasks.size() > capacity) {
      tasks.pollLast();
    }
  }
}
