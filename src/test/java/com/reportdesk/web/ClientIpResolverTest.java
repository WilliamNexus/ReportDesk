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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Covers proxy-aware client IP resolution and strict literal validation. */
class ClientIpResolverTest {

  @Test
  void emptyTrustedProxiesNeverReadsForwardedHeader() {
    assertEquals(
        "127.0.0.1",
        ClientIpResolver.resolve("127.0.0.1", "203.0.113.9", Set.of()));
  }

  @Test
  void untrustedDirectPeerCannotSpoofForwardedHeader() {
    assertEquals(
        "203.0.113.9",
        ClientIpResolver.resolve("203.0.113.9", "198.51.100.7, 127.0.0.1", Set.of("127.0.0.1")));
  }

  @Test
  void trustedProxyUsesRightmostUntrustedHop() {
    assertEquals(
        "203.0.113.9",
        ClientIpResolver.resolve(
            "127.0.0.1", "198.51.100.7, 203.0.113.9", Set.of("127.0.0.1")));
  }

  @Test
  void trustedProxySkipsAllTrustedHops() {
    assertEquals(
        "203.0.113.9",
        ClientIpResolver.resolve(
            "127.0.0.1",
            "203.0.113.9, 10.0.0.2, 127.0.0.1",
            Set.of("127.0.0.1", "10.0.0.2")));
  }

  @Test
  void trustedProxyFallsBackToDirectWhenHeaderHasNoUsableClient() {
    assertEquals(
        "127.0.0.1",
        ClientIpResolver.resolve("127.0.0.1", "10.0.0.2, 127.0.0.1", Set.of("127.0.0.1", "10.0.0.2")));
    assertEquals("127.0.0.1", ClientIpResolver.resolve("127.0.0.1", "  ", Set.of("127.0.0.1")));
    assertEquals("127.0.0.1", ClientIpResolver.resolve("127.0.0.1", null, Set.of("127.0.0.1")));
  }

  @Test
  void invalidForwardedEntriesAreIgnoredInsteadOfBecomingKeys() {
    assertEquals(
        "203.0.113.9",
        ClientIpResolver.resolve(
            "127.0.0.1", "not-an-ip, <script>, 203.0.113.9", Set.of("127.0.0.1")));
  }

  @Test
  void normalizeIpFoldsMappedIpv6AndRejectsHostnames() {
    assertEquals("127.0.0.1", ClientIpResolver.normalizeIp("::ffff:127.0.0.1"));
    assertEquals("2001:db8:0:0:0:0:0:1", ClientIpResolver.normalizeIp("[2001:db8::1]"));
    assertEquals("2001:db8:0:0:0:0:0:1", ClientIpResolver.normalizeIp("2001:db8::1%eth0"));
    assertEquals("192.0.2.5", ClientIpResolver.normalizeIp(" 192.0.2.5 "));
    assertNull(ClientIpResolver.normalizeIp("example.com"));
    assertNull(ClientIpResolver.normalizeIp("999.1.2.3"));
    assertNull(ClientIpResolver.normalizeIp("01.2.3.4"));
    assertNull(ClientIpResolver.normalizeIp("127.0.0.1:8080"));
    assertNull(ClientIpResolver.normalizeIp(""));
  }

  @Test
  void canonicalTrustedProxiesDropsInvalidEntriesAndWarns() {
    List<String> warnings = new ArrayList<>();
    String canonical =
        ClientIpResolver.canonicalTrustedProxies(
            " 127.0.0.1 , example.com, ::1, bad entry, ::ffff:10.0.0.5 ", warnings::add);
    assertEquals("127.0.0.1, 0:0:0:0:0:0:0:1, 10.0.0.5", canonical);
    assertEquals(2, warnings.size());
    assertTrue(warnings.get(0).contains("example.com"));
    assertTrue(warnings.get(1).contains("bad entry"));
  }
}
