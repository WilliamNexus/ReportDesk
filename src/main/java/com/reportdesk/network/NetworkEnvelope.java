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

import com.google.gson.JsonObject;

/** Immutable signed journal / messaging envelope. */
public record NetworkEnvelope(
    int version,
    String origin,
    long seq,
    String id,
    String type,
    long at,
    JsonObject payload,
    String sig) {

  public NetworkEnvelope {
    origin = origin == null ? "" : origin;
    id = id == null ? "" : id;
    type = type == null ? "" : type;
    payload = payload == null ? new JsonObject() : payload.deepCopy();
    sig = sig == null ? "" : sig;
  }

  public NetworkEnvelope withSig(String newSig) {
    return new NetworkEnvelope(version, origin, seq, id, type, at, payload, newSig);
  }

  /** Canonical unsigned byte payload string covered by HMAC-SHA256. */
  public String canonicalData() {
    return version
        + "|"
        + origin
        + "|"
        + seq
        + "|"
        + id
        + "|"
        + type
        + "|"
        + at
        + "|"
        + NetworkCodec.canonicalJson(payload);
  }
}
