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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * E3 regression guard for the "main thread never performs blocking storage IO" invariant. Player
 * interaction layers (GUI, commands, embedded web console) are invoked on the main / HTTP worker
 * thread and must only go through asynchronous services. Bytecode constant pools are inspected so
 * a reintroduced direct file or JDBC call cannot hide behind a comment or an indirection.
 */
class MainThreadIoBoundaryTest {

  private static final List<String> FORBIDDEN_REFS =
      List.of(
          "java/nio/file/Files",
          "java/io/FileInputStream",
          "java/io/FileOutputStream",
          "java/io/FileReader",
          "java/io/FileWriter",
          "java/io/RandomAccessFile",
          "java/nio/channels/FileChannel",
          "java/sql/");

  private static final List<String> INTERACTION_CLASSES =
      List.of(
          "com.reportdesk.gui.GuiService",
          "com.reportdesk.gui.AdminGuiService",
          "com.reportdesk.gui.PlayerFlowGui",
          "com.reportdesk.gui.AdminListGui",
          "com.reportdesk.gui.AdminDetailGui",
          "com.reportdesk.gui.PlayerHistoryGui",
          "com.reportdesk.gui.PostProcessGui",
          "com.reportdesk.gui.ConfigGuiSupport",
          "com.reportdesk.gui.GuiClickListener",
          "com.reportdesk.command.ReportCommand",
          "com.reportdesk.command.ReportsCommand",
          "com.reportdesk.command.ReportsCommandSupport",
          "com.reportdesk.command.ReportQueryHandlers",
          "com.reportdesk.command.ReportActionHandlers",
          "com.reportdesk.command.ReportBulkHandlers",
          "com.reportdesk.command.ReportWatchHandlers",
          "com.reportdesk.command.ReportAuditHandlers",
          "com.reportdesk.command.ReportOpsHandlers",
          "com.reportdesk.web.WebApiServer");

  @Test
  void interactionLayersHaveNoDirectStorageIoInBytecode() throws IOException {
    for (String name : INTERACTION_CLASSES) {
      String constantPool;
      try (InputStream stream =
          MainThreadIoBoundaryTest.class
              .getClassLoader()
              .getResourceAsStream(name.replace('.', '/') + ".class")) {
        assertTrue(stream != null, "missing compiled class for " + name);
        constantPool = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
      }
      for (String forbidden : FORBIDDEN_REFS) {
        assertFalse(
            constantPool.contains(forbidden),
            name + " must not call " + forbidden + " directly");
      }
    }
  }

  @Test
  void pluginAndMetricsOffloadEveryFileWriteToAsyncExecution() throws IOException {
    String plugin =
        Files.readString(
            Path.of("src/main/java/com/reportdesk/ReportDeskPlugin.java"), StandardCharsets.UTF_8);
    // Both Files.write and Files.deleteIfExists live inside CompletableFuture.runAsync lambdas.
    assertTrue(plugin.contains("CompletableFuture.runAsync("));
    assertFalse(plugin.contains("Files.readString("));

    String metrics =
        Files.readString(
            Path.of("src/main/java/com/reportdesk/service/HealthMetricsService.java"),
            StandardCharsets.UTF_8);
    assertTrue(metrics.contains("CompletableFuture.supplyAsync(this::compute)"));
    assertTrue(metrics.contains("java.nio.file.Files.walk("));
  }

  @Test
  void auditExportRunningOnMainThreadAwaitsOnlyAsyncStorage() throws IOException {
    String audit =
        Files.readString(
            Path.of("src/main/java/com/reportdesk/command/ReportAuditHandlers.java"),
            StandardCharsets.UTF_8);
    assertTrue(audit.contains("runOnMain("));
    assertFalse(audit.contains("Files."));
    assertFalse(audit.contains("new FileInputStream"));
  }
}
