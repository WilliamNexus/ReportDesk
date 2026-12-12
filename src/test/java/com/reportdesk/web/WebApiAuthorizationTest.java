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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for the missing authorization on the two read-only bulk endpoints. Every other
 * mutating or data-rich route in {@code route(...)} is gated by {@code require(session, ...)}; the
 * audit trail and the full CSV export were the only two that read the complete repository/audit
 * log without any permission check, letting a restricted account exfiltrate data.
 *
 * <p>The checks are source guards in the spirit of {@code GuiBinaryCompatibilityTest}: a real HTTP
 * integration test needs a live plugin instance, but a source assertion is enough to keep the
 * require() call coupled to the endpoint definition.
 */
class WebApiAuthorizationTest {

  private static final Path SOURCE =
      Path.of("src", "main", "java", "com", "reportdesk", "web", "WebApiServer.java");

  @Test
  void auditEndpointRequiresAdminPermission() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    assertTrue(
        routeBlock(source, "/api/audit").contains("require(session, \"admin\")"),
        "/api/audit exposes the full audit log and must require the admin permission");
  }

  @Test
  void exportEndpointRequiresMaintenancePermission() throws IOException {
    String source = Files.readString(SOURCE, StandardCharsets.UTF_8);

    assertTrue(
        routeBlock(source, "/api/export").contains("require(session, \"maintenance\")"),
        "/api/export exports all reports including IP hashes and must require the maintenance permission");
  }

  /** Returns the source window from an endpoint's route branch up to its closing brace. */
  private static String routeBlock(String source, String endpoint) {
    int at = source.indexOf("\"" + endpoint + "\".equals(path)");
    assertTrue(at >= 0, "endpoint not found: " + endpoint);

    int open = source.indexOf('{', at);
    assertTrue(open >= 0, "no block for " + endpoint);

    int depth = 0;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) {
          return source.substring(open, i + 1);
        }
      }
    }
    return source.substring(open);
  }
}
