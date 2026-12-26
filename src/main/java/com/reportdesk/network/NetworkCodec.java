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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeSet;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Compact JSON serialization plus HMAC-SHA256 signing/verification (pure JDK crypto). */
public final class NetworkCodec {

  public static final Gson GSON = new GsonBuilder().create();

  private NetworkCodec() {}

  /** Compact single-line JSON; Gson escapes control characters so no raw newline is emitted. */
  public static String encode(NetworkEnvelope envelope) {
    return GSON.toJson(envelope);
  }

  /** Decodes a single journal line; returns null on malformed JSON instead of throwing. */
  public static NetworkEnvelope decode(String line) {
    if (line == null || line.isBlank()) {
      return null;
    }
    try {
      NetworkEnvelope decoded = GSON.fromJson(line, NetworkEnvelope.class);
      if (decoded == null || decoded.payload() == null) {
        return null;
      }
      return decoded;
    } catch (RuntimeException exception) {
      return null;
    }
  }

  /** Returns a signed copy of {@code unsigned}. */
  public static NetworkEnvelope sign(String secret, NetworkEnvelope unsigned) {
    String signature = hmacHex(secret, unsigned.canonicalData());
    return unsigned.withSig(signature);
  }

  /** Constant-time HMAC verification. */
  public static boolean verify(String secret, NetworkEnvelope envelope) {
    if (secret == null
        || secret.isEmpty()
        || envelope == null
        || envelope.sig() == null
        || envelope.sig().isEmpty()) {
      return false;
    }
    String expected = hmacHex(secret, envelope.canonicalData());
    return MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8),
        envelope.sig().getBytes(StandardCharsets.UTF_8));
  }

  private static String hmacHex(String secret, String data) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of()
          .formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("HmacSHA256 unavailable", exception);
    }
  }

  /** Deterministic JSON rendering with sorted object keys so signatures never depend on key order. */
  public static String canonicalJson(JsonElement element) {
    StringBuilder out = new StringBuilder();
    appendCanonical(out, element);
    return out.toString();
  }

  private static void appendCanonical(StringBuilder out, JsonElement element) {
    if (element == null || element instanceof JsonNull) {
      out.append("null");
      return;
    }
    if (element.isJsonObject()) {
      JsonObject obj = element.getAsJsonObject();
      out.append('{');
      boolean first = true;
      for (String key : new TreeSet<>(obj.keySet())) {
        if (!first) {
          out.append(',');
        }
        first = false;
        out.append(GSON.toJson(key)).append(':');
        appendCanonical(out, obj.get(key));
      }
      out.append('}');
      return;
    }
    if (element.isJsonArray()) {
      JsonArray array = element.getAsJsonArray();
      out.append('[');
      for (int i = 0; i < array.size(); i++) {
        if (i > 0) {
          out.append(',');
        }
        appendCanonical(out, array.get(i));
      }
      out.append(']');
      return;
    }
    out.append(GSON.toJson(element));
  }
}
