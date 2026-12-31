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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.web.WebApiConfig.WebAccount;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Covers the hardening added to the browser console: bounded bodies and scoped stream tokens. */
class WebSecurityTest {

  private static WebApiConfig config(int maxSseClients) {
    WebAccount account =
        new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin", "evidence"));
    return new WebApiConfig(
        true,
        "127.0.0.1",
        8888,
        List.of(account),
        480,
        120,
        10,
        10,
        65_536,
        20,
        1_000,
        true,
        25,
        maxSseClients,
        false,
        "",
        "",
        "");
  }

  @Test
  void turnstileIsDisabledByDefault() {
    WebApiConfig config = config(25);
    assertEquals(false, config.turnstileEnabled());
    assertEquals("", config.turnstileSiteKey());
    assertEquals("", config.turnstileSecretKey());
  }

  @Test
  void turnstileKeysAreTrimmedAndNullSafe() {
    WebAccount account =
        new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin", "evidence"));
    WebApiConfig config =
        new WebApiConfig(
            true,
            "127.0.0.1",
            8888,
            List.of(account),
            480,
        120,
        10,
        10,
        65_536,
        20,
        1_000,
        true,
        25,
        25,
        true,
        "  SITE_KEY  ",
        "  SECRET_KEY  ",
        "");
    assertEquals(true, config.turnstileEnabled());
    assertEquals("SITE_KEY", config.turnstileSiteKey());
    assertEquals("SECRET_KEY", config.turnstileSecretKey());
  }

  @Test
  void bodyReaderAcceptsExactlyTheConfiguredLimit() throws IOException {
    byte[] payload = "x".repeat(64).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    assertEquals(64, WebApiServer.readLimited(new ByteArrayInputStream(payload), 64).length);
  }

  @Test
  void bodyReaderRejectsOneByteOverTheLimit() {
    byte[] payload = "x".repeat(65).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    assertThrows(
        WebApiServer.PayloadTooLarge.class,
        () -> WebApiServer.readLimited(new ByteArrayInputStream(payload), 64));
  }

  @Test
  void bodyReaderNeverBuffersMoreThanTheLimitPlusOneByte() throws IOException {
    CountingStream stream = new CountingStream(1_048_576);
    assertThrows(
        WebApiServer.PayloadTooLarge.class, () -> WebApiServer.readLimited(stream, 64));
    assertTrue(stream.read <= 65, "read " + stream.read + " bytes, expected at most 65");
  }

  @Test
  void streamTokenIsReadOnlyAndExpiresQuickly() {
    AtomicLong now = new AtomicLong(1_000_000L);
    WebAuth auth = new WebAuth(config(25), now::get);
    String session = auth.login("admin", "pw", "127.0.0.1").token();
    assertNotNull(session);

    String stream = auth.issueStreamToken(session);
    assertNotNull(stream);

    // A stream token only unlocks /api/events; it cannot be used as a normal session token.
    assertNull(auth.authenticate(stream));
    assertNotNull(auth.authenticateStream(stream));

    now.set(now.get() + 121_000L);
    assertNull(auth.authenticateStream(stream));
  }

  @Test
  void logoutRevokesOutstandingStreamTokens() {
    WebAuth auth = new WebAuth(config(25));
    String session = auth.login("admin", "pw", "127.0.0.1").token();
    String stream = auth.issueStreamToken(session);
    assertNotNull(auth.authenticateStream(stream));

    auth.logout(session);
    assertNull(auth.authenticateStream(stream));
    assertNull(auth.authenticate(session));
  }

  @Test
  void sseClientLimitIsClamped() {
    assertEquals(25, config(0).maxSseClients());
    assertEquals(200, config(500).maxSseClients());
    assertEquals(7, config(7).maxSseClients());
  }

  private static final class CountingStream extends InputStream {

    private final int size;

    private int position;

    private int read;

    private CountingStream(int size) {
      this.size = size;
    }

    @Override
    public int read() {
      read++;
      return position++ < size ? 'x' : -1;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) {
      if (position >= size) {
        return -1;
      }
      int count = Math.min(length, size - position);
      java.util.Arrays.fill(buffer, offset, offset + count, (byte) 'x');
      position += count;
      read += count;
      return count;
    }
  }
}
