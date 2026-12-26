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

package com.reportdesk.network;

import java.util.List;
import java.util.UUID;

/** Wire constants, event types and payload keys for the cross-server (群组服) protocol. */
public final class NetworkProtocol {

  public static final int VERSION = 1;

  /** BungeeCord / Velocity built-in proxy plugin message channel. */
  public static final String BUNGEE_CHANNEL = "BungeeCord";

  /** Custom inner channel forwarded by the proxy to ReportDesk on other backends. */
  public static final String INNER_CHANNEL = "reportdesk:net";

  /** Special target server name broadcast by BungeeCord Forward / Velocity. */
  public static final String FORWARD_ALL = "ALL";

  // Journal + plugin messaging event types.
  public static final String TYPE_UPSERT = "UPSERT";
  public static final String TYPE_DELETE = "DELETE";
  public static final String TYPE_HEARTBEAT = "HEARTBEAT";
  public static final String TYPE_NOTICE = "NOTICE";
  public static final String TYPE_ACK = "ACK";
  public static final String TYPE_PUNISH = "PUNISH";
  public static final String TYPE_TP_REQUEST = "TP_REQUEST";

  /** Plugin messaging only: asks peers to poll their journal immediately. Never journaled. */
  public static final String TYPE_SYNC_PING = "PING";

  // Payload keys.
  public static final String FIELD_REPORT = "report";
  public static final String FIELD_REPORT_ID = "reportId";
  public static final String FIELD_ID = "id";
  public static final String FIELD_REF_ID = "refId";
  public static final String FIELD_PROXY = "proxy";
  public static final String FIELD_DISPLAY = "display";
  public static final String FIELD_PLAYERS = "players";
  public static final String FIELD_PLAYER_NAME = "name";
  public static final String FIELD_PLAYER_UUID = "uuid";
  public static final String FIELD_TO_UUID = "toUuid";
  public static final String FIELD_KEY = "key";
  public static final String FIELD_PLACEHOLDERS = "placeholders";
  public static final String FIELD_VERDICT = "verdict";
  public static final String FIELD_STAFF = "staff";
  public static final String FIELD_TARGET_NODE = "targetNode";
  public static final String FIELD_STAFF_UUID = "staffUuid";
  public static final String FIELD_TARGET_UUID = "targetUuid";
  public static final String FIELD_TARGET_NAME = "targetName";
  public static final String FIELD_CLOSED_AT = "closedAt";

  public static final List<String> JOURNAL_TYPES =
      List.of(
          TYPE_UPSERT,
          TYPE_DELETE,
          TYPE_HEARTBEAT,
          TYPE_NOTICE,
          TYPE_ACK,
          TYPE_PUNISH,
          TYPE_TP_REQUEST);

  private NetworkProtocol() {}

  /** Strips ISO control characters (newlines, tabs, NUL, etc.) and caps length. */
  public static String clean(String value, int maxLength) {
    if (value == null) {
      return "";
    }
    StringBuilder out = new StringBuilder(Math.min(value.length(), Math.max(0, maxLength)));
    for (int i = 0; i < value.length() && out.length() < maxLength; i++) {
      char ch = value.charAt(i);
      if (!Character.isISOControl(ch)) {
        out.append(ch);
      }
    }
    return out.toString().trim();
  }

  /** Safe lowercase node id for log file names; never contains path separators. */
  public static String normalizeNodeId(String nodeId) {
    String cleaned =
        clean(nodeId, 32).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
    return cleaned.isEmpty() ? "node-1" : cleaned;
  }

  /** Parses a UUID string safely. */
  public static UUID parseUuid(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(value.trim());
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }
}
