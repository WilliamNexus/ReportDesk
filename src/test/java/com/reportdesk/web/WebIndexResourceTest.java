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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Guards the browser console's resource lookup path.
 *
 * <p>{@code JavaPlugin#getResource(String)} delegates to the plugin class loader, whose resource
 * names are class-relative and must not start with a slash. The earlier tests used {@code
 * Class#getResourceAsStream("/web/index.html")}, which accepts the slash, so they passed while the
 * server always served the "Web UI missing" placeholder. These tests use the class-loader lookup
 * that the runtime actually performs and add a source guard on the constant.
 */
class WebIndexResourceTest {

  private static final String RESOURCE = "web/index.html";

  @Test
  void classLoaderFindsBundledPageWithoutLeadingSlash() throws IOException {
    InputStream stream = WebIndexResourceTest.class.getClassLoader().getResourceAsStream(RESOURCE);
    assertNotNull(stream, "the bundled page must be reachable via the plugin class loader");
    try (stream) {
      String html = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
      assertTrue(html.contains("<html"), "the bundled page must be readable HTML");
    }
  }

  @Test
  void leadingSlashPathIsNotVisibleToClassLoader() {
    assertNull(
        WebIndexResourceTest.class.getClassLoader().getResourceAsStream("/" + RESOURCE),
        "ClassLoader#getResource does not accept leading slashes; this is why the old lookup failed");
  }

  @Test
  void serverUsesClassLoaderCompatiblePath() throws IOException {
    Path source = Path.of("src/main/java/com/reportdesk/web/WebApiServer.java");
    assertTrue(Files.exists(source), "WebApiServer source must be present for the guard");
    String code = Files.readString(source, StandardCharsets.UTF_8);
    assertTrue(
        code.contains("INDEX_RESOURCE = \"" + RESOURCE + "\";"),
        "WebApiServer must look up web/index.html without a leading slash");
  }
}
