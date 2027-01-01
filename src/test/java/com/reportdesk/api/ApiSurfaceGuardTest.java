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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Source guards for the public API contract. These fail fast if a future refactor removes the
 * documented entry point, the service registration, or an event/SPI hook that integrations rely on.
 */
class ApiSurfaceGuardTest {

  private static String source(String relative) throws IOException {
    Path path = Path.of("src", "main", "java", "com", "reportdesk").resolve(relative);
    return Files.readString(path);
  }

  @Test
  void pluginExposesDocumentedStaticEntryPointAndServiceRegistration() throws IOException {
    String plugin = source("ReportDeskPlugin.java");
    assertTrue(plugin.contains("public static ReportDeskPlugin reportDesk()"));
    assertTrue(plugin.contains("getServicesManager()"));
    assertTrue(plugin.contains("register(ReportDeskAPI.class"));
    assertTrue(plugin.contains("implements ReportDeskAPI"));
  }

  @Test
  void reportServiceFiresNewEventsAndRunsInterceptors() throws IOException {
    String service = source("service/ReportService.java");
    assertTrue(service.contains("new ReportPreCloseEvent"));
    assertTrue(service.contains("new ReportReopenedEvent"));
    assertTrue(service.contains("new ReportDeletedEvent"));
    assertTrue(service.contains("new ReportNoteAddedEvent"));
    assertTrue(service.contains("new ReportReplyAddedEvent"));
    assertTrue(service.contains("new ReportBulkClosedEvent"));
    assertTrue(service.contains("runSubmitInterceptors"));
    assertTrue(service.contains("applyEvidenceProviders"));
  }

  @Test
  void noHighFrequencyEventsIntroducedInApiLayer() throws IOException {
    String apiDir = "src/main/java/com/reportdesk/api";
    StringBuilder all = new StringBuilder();
    try (var paths = Files.walk(Path.of(apiDir))) {
      for (Path path : paths.filter(Files::isRegularFile).toList()) {
        all.append(Files.readString(path));
      }
    }
    assertTrue(!all.toString().contains("PlayerMoveEvent"));
    assertTrue(!all.toString().contains("BlockBreakEvent"));
  }

  @Test
  void sampleIntegrationPluginShipsAndTouchesOnlyThePublicSurface() throws IOException {
    Path sample =
        Path.of(
            "examples",
            "sample-integration",
            "src",
            "main",
            "java",
            "com",
            "reportdesk",
            "example",
            "SampleIntegrationPlugin.java");
    assertTrue(Files.exists(sample), "the example plugin must ship with the repository");
    String source = Files.readString(sample);
    // The five documented touchpoints must all appear in the example.
    assertTrue(source.contains("ReportDeskAPIProvider.get()"), "obtaining the API");
    assertTrue(source.contains("queries()"), "read-only queries");
    assertTrue(source.contains("actions()"), "async writes");
    assertTrue(source.contains("SubmitInterceptor"), "SPI registration");
    assertTrue(source.contains("ReportSubmittedEvent"), "lifecycle event listener");
    // It must never import implementation classes outside com.reportdesk.api / events.
    for (String line : source.split("\n", -1)) {
      String trimmed = line.trim();
      if (trimmed.startsWith("import com.reportdesk.")
          && !trimmed.startsWith("import com.reportdesk.api.")
          && !trimmed.startsWith("import com.reportdesk.event.")) {
        throw new AssertionError("example imports a ReportDesk internal: " + trimmed);
      }
    }
  }
}
