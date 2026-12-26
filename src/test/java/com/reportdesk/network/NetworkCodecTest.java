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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class NetworkCodecTest {

  private static final String SECRET = "0123456789abcdef0123456789abcdef";

  private static NetworkEnvelope sample() {
    JsonObject payload = new JsonObject();
    payload.addProperty("b", 2);
    payload.addProperty("a", "hello\nworld");
    return new NetworkEnvelope(
        NetworkProtocol.VERSION, "node-a", 7L, "evt-1", NetworkProtocol.TYPE_UPSERT, 12345L, payload, "");
  }

  @Test
  void signedEnvelopeVerifiesAndSurvivesRoundTrip() {
    NetworkEnvelope signed = NetworkCodec.sign(SECRET, sample());
    assertFalse(signed.sig().isEmpty());
    assertTrue(NetworkCodec.verify(SECRET, signed));

    String line = NetworkCodec.encode(signed);
    assertFalse(line.contains("\n"), "journal lines must never contain raw newlines");
    NetworkEnvelope decoded = NetworkCodec.decode(line);
    assertNotNull(decoded);
    assertTrue(NetworkCodec.verify(SECRET, decoded));
    assertEquals(7L, decoded.seq());
    assertEquals("hello\nworld", decoded.payload().get("a").getAsString());
  }

  @Test
  void tamperingOrWrongSecretFailsVerification() {
    NetworkEnvelope signed = NetworkCodec.sign(SECRET, sample());

    JsonObject changedPayload = signed.payload().deepCopy();
    changedPayload.addProperty("b", 999);
    assertFalse(
        NetworkCodec.verify(SECRET, new NetworkEnvelope(
            signed.version(), signed.origin(), signed.seq(), signed.id(), signed.type(),
            signed.at(), changedPayload, signed.sig())));

    assertFalse(NetworkCodec.verify(SECRET, new NetworkEnvelope(
        signed.version(), "node-evil", signed.seq(), signed.id(), signed.type(),
        signed.at(), signed.payload(), signed.sig())));

    assertFalse(NetworkCodec.verify("wrong-secret-1234567890", signed));
    assertFalse(NetworkCodec.verify("", signed));
    assertFalse(NetworkCodec.verify(SECRET, sample()));
    assertFalse(NetworkCodec.verify(SECRET, null));
  }

  @Test
  void canonicalJsonIgnoresObjectKeyOrderButPreservesArrayOrder() {
    JsonObject first = new JsonObject();
    first.addProperty("x", 1);
    first.addProperty("y", 2);
    JsonObject second = new JsonObject();
    second.addProperty("y", 2);
    second.addProperty("x", 1);
    assertEquals(NetworkCodec.canonicalJson(first), NetworkCodec.canonicalJson(second));

    NetworkEnvelope a = NetworkCodec.sign(SECRET, new NetworkEnvelope(
        1, "node-a", 1L, "id", "UPSERT", 10L, first, ""));
    NetworkEnvelope b = NetworkCodec.sign(SECRET, new NetworkEnvelope(
        1, "node-a", 1L, "id", "UPSERT", 10L, second, ""));
    assertEquals(a.sig(), b.sig());
    assertNotEquals(a.sig(), NetworkCodec.sign(SECRET, new NetworkEnvelope(
        1, "node-a", 2L, "id", "UPSERT", 10L, first, "")).sig());
  }

  @Test
  void malformedLinesDecodeToNull() {
    assertNull(NetworkCodec.decode(null));
    assertNull(NetworkCodec.decode("   "));
    assertNull(NetworkCodec.decode("{not-json"));
    assertNull(NetworkCodec.decode("null"));
    assertNotNull(NetworkCodec.decode("{}")); // compact constructor normalizes missing payload
    assertNull(NetworkCodec.decode("[1,2,3]"));
  }

  @Test
  void protocolSanitizersStripControlCharsAndUnsafeIds() {
    assertEquals("abc", NetworkProtocol.clean("  a\nb\tc  ", 32));
    assertEquals("abcd", NetworkProtocol.clean("abcdef", 4));
    assertEquals("", NetworkProtocol.clean(null, 10));
    assertEquals("surv1", NetworkProtocol.normalizeNodeId("Surv/1"));
    assertEquals("surv_1", NetworkProtocol.normalizeNodeId("Surv_1"));
    assertEquals("node-1", NetworkProtocol.normalizeNodeId("!!!"));
    assertNotNull(NetworkProtocol.parseUuid("11111111-1111-1111-1111-111111111111"));
    assertNull(NetworkProtocol.parseUuid("not-a-uuid"));
  }
}
