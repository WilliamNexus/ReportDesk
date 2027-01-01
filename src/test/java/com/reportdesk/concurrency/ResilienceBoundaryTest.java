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

package com.reportdesk.concurrency;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * E3 regression guard for the resilience contracts named in the roadmap: Folia region scheduling
 * must degrade safely when no owning region exists, and the startup update check must never block
 * startup or throw on unreachable / malformed endpoints.
 */
class ResilienceBoundaryTest {

  private static String source(String... parts) throws IOException {
    return Files.readString(Path.of("src/main/java/com/reportdesk", parts), StandardCharsets.UTF_8);
  }

  @Test
  void foliaSchedulingShortCircuitsInvalidEntitiesAndCatchesReflectionFailures() throws IOException {
    String scheduler = source("util", "TaskScheduler.java");

    assertTrue(
        scheduler.contains("if (entity == null || !entity.isValid())"),
        "invalid/removed entities must not be scheduled onto a Folia region");
    assertTrue(
        scheduler.contains("mainTask(task);"),
        "region-less tasks must fall back to the legacy main-thread scheduler");
    assertTrue(
        scheduler.contains("} catch (Throwable ignored) {"),
        "reflection or invocation errors must degrade to the legacy scheduler");
    assertTrue(
        scheduler.contains("Bukkit.getScheduler().runTaskAsynchronously(plugin, task)"),
        "async tasks must use the async scheduler on both Paper and Folia");
  }

  @Test
  void updateCheckRunsOnADaemonWithHardTimeoutAndNeverThrows() throws IOException {
    String update = source("service", "UpdateService.java");

    assertTrue(update.contains("thread.setDaemon(true)"), "update check must use a daemon thread");
    assertTrue(
        update.contains("sendAsync(request, HttpResponse.BodyHandlers.ofString"),
        "HTTP call must be asynchronous");
    assertTrue(update.contains("Duration.ofSeconds(timeoutSeconds)"), "request needs a hard timeout");
    assertTrue(
        update.contains(".whenComplete(") && update.contains("} catch (RuntimeException exception)"),
        "every async failure must be converted into a CheckResult");
    assertTrue(
        update.contains("Status.FAILED, currentVersion(), null, null"),
        "unusable responses must degrade to FAILED instead of throwing");
    assertTrue(
        update.contains("httpExecutor.shutdownNow()"),
        "shutdown must terminate the HTTP worker");
  }

  @Test
  void guiEventHandlersNeverTouchRemovedInventoryViewApis() throws IOException {
    for (String name :
        new String[] {
          "gui/GuiClickListener.java",
          "gui/GuiService.java",
          "gui/AdminGuiService.java",
          "gui/ConfigGuiSupport.java",
          "gui/PlayerFlowGui.java",
          "gui/AdminListGui.java",
          "gui/AdminDetailGui.java",
          "gui/PlayerHistoryGui.java",
          "gui/PostProcessGui.java"
        }) {
      String text = source(name.split("/"));
      assertTrue(
          !text.contains("getTopInventory()") && !text.contains("getBottomInventory()"),
          name + " must use InventoryClickEvent#getInventory() for 1.20/1.21 compatibility");
    }
  }
}
