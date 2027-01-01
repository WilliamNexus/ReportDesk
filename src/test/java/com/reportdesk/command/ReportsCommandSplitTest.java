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

package com.reportdesk.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import org.junit.jupiter.api.Test;

/**
 * E2 regression guard: /reports subcommands are isolated into focused handlers that share one
 * validation / permission / cooldown support base, while the command's public surface stays intact.
 */
class ReportsCommandSplitTest {

  private static final Path CMD_DIR = Path.of("src/main/java/com/reportdesk/command");

  private static final List<String> HANDLERS =
      List.of(
          "ReportsCommandSupport.java",
          "ReportQueryHandlers.java",
          "ReportActionHandlers.java",
          "ReportBulkHandlers.java",
          "ReportWatchHandlers.java",
          "ReportAuditHandlers.java",
          "ReportOpsHandlers.java");

  private static final int MAX_FILE_LINES = 2000;

  @Test
  void commandAndHandlersStayWithinTheSplitSizeBudget() throws IOException {
    assertTrue(
        Files.readAllLines(CMD_DIR.resolve("ReportsCommand.java")).size() < MAX_FILE_LINES,
        "ReportsCommand.java grew back into a monolith");
    for (String name : HANDLERS) {
      Path file = CMD_DIR.resolve(name);
      assertTrue(Files.isRegularFile(file), "missing /reports handler: " + name);
      assertTrue(
          Files.readAllLines(file).size() < MAX_FILE_LINES, name + " exceeded the size budget");
    }
  }

  @Test
  void publicCommandSurfaceIsPreserved() throws NoSuchMethodException {
    assertTrue(CommandExecutor.class.isAssignableFrom(ReportsCommand.class));
    assertTrue(TabCompleter.class.isAssignableFrom(ReportsCommand.class));
    assertEquals(1, ReportsCommand.class.getConstructors().length);
    assertEquals(1, ReportsCommand.class.getConstructor(com.reportdesk.ReportDeskPlugin.class)
        .getParameterCount());
    assertTrue(
        List.of(ReportsCommand.class.getMethods()).stream()
            .anyMatch(m -> m.getName().equals("forget") && m.getParameterCount() == 1));
  }

  @Test
  void allHandlersShareTheSameCooldownState() throws Exception {
    // The constructor only wires handlers; it never touches Bukkit or the plugin.
    ReportsCommand command = new ReportsCommand(null);
    Field lastUseField = ReportsCommandSupport.class.getDeclaredField("lastUse");
    lastUseField.setAccessible(true);
    Object shared = lastUseField.get(command);

    for (Field field : ReportsCommand.class.getDeclaredFields()) {
      if (ReportsCommandSupport.class.isAssignableFrom(field.getType())) {
        field.setAccessible(true);
        assertSame(
            shared,
            lastUseField.get(field.get(command)),
            field.getName() + " has a separate cooldown bucket");
      }
    }
    assertTrue(shared instanceof Map<?, ?>);
  }

  @Test
  void permissionsCooldownAndBulkCapRemainConfigDriven() throws IOException {
    String support =
        Files.readString(CMD_DIR.resolve("ReportsCommandSupport.java"), StandardCharsets.UTF_8);
    assertTrue(support.contains("adminCooldownMillis()"), "cooldown must stay config-driven");
    assertTrue(support.contains("boolean require(CommandSender sender, String permission)"));
    assertTrue(support.contains("boolean allowAction(CommandSender sender)"));
    assertTrue(support.contains("Report report(CommandSender sender, String[] args, int index)"));

    String bulk =
        Files.readString(CMD_DIR.resolve("ReportBulkHandlers.java"), StandardCharsets.UTF_8);
    assertTrue(bulk.contains("plugin.config().reports().bulkMax()"), "bulk cap must stay in config");
  }
}
