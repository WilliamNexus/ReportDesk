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

package com.reportdesk.nativeform;

/**
 * Pure helpers for Java native custom dialogs (MiniMessage escaping, protocol compatibility and text
 * bounds). Contains no Bukkit or Paper types so it runs on any JVM in unit tests.
 */
public final class NativeFormSupport {

  /** Minecraft Java Edition 1.21.6 wire protocol number. */
  public static final int PROTOCOL_1_21_6 = 771;

  private NativeFormSupport() {}

  /**
   * Returns true when a client protocol can render native dialogs. A protocol of {@code -1} means
   * the server did not expose a version (e.g. unknown ViaVersion mapping); since the server already
   * exposes the native Dialog API and native dialogs are gated by client handshake packets, unknown
   * is allowed only when the server API is present (callers check that separately).
   */
  public static boolean isClientProtocolCompatible(int protocolVersion, int minClientProtocol) {
    if (protocolVersion < 0) {
      return true;
    }
    return protocolVersion >= Math.max(1, minClientProtocol);
  }

  /**
   * Escapes literal text so it cannot inject MiniMessage tags (such as {@code <click:...>} or
   * {@code <open_url:...>}) when embedded into a MiniMessage template.
   */
  public static String escapeMm(String text) {
    if (text == null || text.isEmpty()) {
      return "";
    }
    StringBuilder out = new StringBuilder(text.length() + 8);
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\\' || c == '<') {
        out.append('\\');
      }
      out.append(c);
    }
    return out.toString();
  }

  /** Truncates text to at most {@code maxChars} characters (no-op when non-positive limit). */
  public static String truncate(String text, int maxChars) {
    if (text == null || maxChars <= 0 || text.length() <= maxChars) {
      return text == null ? "" : text;
    }
    return text.substring(0, maxChars);
  }

  /**
   * Cleans a user string for single-line label use: removes ISO control characters and newlines so
   * labels stay on one line, then truncates.
   */
  public static String cleanLabel(String text, int maxChars) {
    if (text == null) {
      return "";
    }
    StringBuilder cleaned = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (Character.isISOControl(c) || c == '\n' || c == '\r') {
        cleaned.append(' ');
      } else {
        cleaned.append(c);
      }
    }
    return truncate(cleaned.toString().trim(), maxChars);
  }
}
