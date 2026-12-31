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

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Resolves the effective client IP behind an optional reverse proxy.
 *
 * <p>Forwarded headers are only honoured when the TCP peer itself is listed in the configured
 * trusted-proxy set (empty by default). In that case the rightmost non-trusted literal IP from
 * {@code X-Forwarded-For} is used, so a client-supplied prefix cannot replace the address appended
 * by the proxy. No DNS lookup is performed: every candidate must be an IP literal, and malformed
 * entries are ignored rather than becoming rate-limit keys.
 */
public final class ClientIpResolver {

  private ClientIpResolver() {}

  /**
   * Returns the normalized client IP to use as a login rate-limit key.
   *
   * @param directAddress the TCP peer address reported by the HTTP server
   * @param forwardedFor the raw {@code X-Forwarded-For} header, may be null
   * @param trustedProxies normalized IP literals of trusted reverse proxies
   * @return the resolved client IP literal, or {@code ""} when the direct address is unusable
   */
  public static String resolve(
      String directAddress, String forwardedFor, Set<String> trustedProxies) {
    String direct = normalizeIp(directAddress);
    if (direct == null) {
      return "";
    }
    if (trustedProxies == null || trustedProxies.isEmpty() || !trustedProxies.contains(direct)) {
      return direct;
    }
    if (forwardedFor == null || forwardedFor.isBlank()) {
      return direct;
    }
    String[] hops = forwardedFor.split(",", -1);
    for (int index = hops.length - 1; index >= 0; index--) {
      String candidate = normalizeIp(hops[index]);
      if (candidate == null || trustedProxies.contains(candidate)) {
        continue;
      }
      return candidate;
    }
    return direct;
  }

  /** Parses and normalizes a comma-separated list of trusted proxy IP literals. */
  public static Set<String> parseTrustedProxies(String raw, Consumer<String> warn) {
    Set<String> result = new LinkedHashSet<>();
    if (raw == null || raw.isBlank()) {
      return result;
    }
    for (String part : raw.split(",", -1)) {
      String trimmed = part.trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      String normalized = normalizeIp(trimmed);
      if (normalized == null) {
        if (warn != null) {
          warn.accept("web-api.trusted-proxy-ips: ignoring invalid IP '" + trimmed + "'");
        }
      } else {
        result.add(normalized);
      }
    }
    return result;
  }

  /** Canonical comma-separated representation of the valid entries in {@code raw}. */
  public static String canonicalTrustedProxies(String raw, Consumer<String> warn) {
    return String.join(", ", parseTrustedProxies(raw, warn));
  }

  /**
   * Normalizes an IP literal without any DNS resolution. Bracketed IPv6, zone suffixes and
   * IPv4-mapped IPv6 addresses are folded to their canonical textual form; hostnames, malformed
   * literals and non-IP strings return {@code null}.
   */
  public static String normalizeIp(String raw) {
    if (raw == null) {
      return null;
    }
    String value = raw.trim();
    if (value.startsWith("[") && value.endsWith("]")) {
      value = value.substring(1, value.length() - 1);
    }
    int zone = value.indexOf('%');
    if (zone >= 0) {
      value = value.substring(0, zone);
    }
    if (value.isEmpty()) {
      return null;
    }
    if (isIpv4Literal(value)) {
      return value;
    }
    if (value.indexOf(':') < 0) {
      return null;
    }
    for (int index = 0; index < value.length(); index++) {
      char character = value.charAt(index);
      boolean allowed =
          (character >= '0' && character <= '9')
              || (character >= 'a' && character <= 'f')
              || (character >= 'A' && character <= 'F')
              || character == ':'
              || character == '.';
      if (!allowed) {
        return null;
      }
    }
    try {
      InetAddress address = InetAddress.getByName(value);
      byte[] bytes = address.getAddress();
      if (bytes.length == 16
          && bytes[0] == 0
          && bytes[1] == 0
          && bytes[2] == 0
          && bytes[3] == 0
          && bytes[4] == 0
          && bytes[5] == 0
          && bytes[6] == 0
          && bytes[7] == 0
          && bytes[8] == 0
          && bytes[9] == 0
          && bytes[10] == (byte) 0xFF
          && bytes[11] == 0) {
        return (bytes[12] & 0xFF)
            + "."
            + (bytes[13] & 0xFF)
            + "."
            + (bytes[14] & 0xFF)
            + "."
            + (bytes[15] & 0xFF);
      }
      return address.getHostAddress();
    } catch (UnknownHostException exception) {
      return null;
    }
  }

  private static boolean isIpv4Literal(String value) {
    String[] parts = value.split("\\.", -1);
    if (parts.length != 4) {
      return false;
    }
    for (String part : parts) {
      if (part.isEmpty() || part.length() > 3) {
        return false;
      }
      if (part.length() > 1 && part.charAt(0) == '0') {
        return false;
      }
      int number = 0;
      for (int index = 0; index < part.length(); index++) {
        char character = part.charAt(index);
        if (character < '0' || character > '9') {
          return false;
        }
        number = number * 10 + (character - '0');
      }
      if (number > 255) {
        return false;
      }
    }
    return true;
  }
}
