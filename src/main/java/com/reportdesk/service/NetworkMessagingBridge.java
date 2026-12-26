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

package com.reportdesk.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.reportdesk.ReportDeskPlugin;
import com.reportdesk.network.NetworkCodec;
import com.reportdesk.network.NetworkEnvelope;
import com.reportdesk.network.NetworkMerger;
import com.reportdesk.network.NetworkProtocol;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * BungeeCord / Velocity plugin messaging accelerator for cross-server mode.
 *
 * <p>Outgoing: standard {@code BungeeCord} channel using the {@code Forward} subchannel to carry
 * signed inner {@value NetworkProtocol#INNER_CHANNEL} payloads, and {@code Connect} to move a staff
 * member to another proxy server. No proxy-side plugin is required.
 *
 * <p>Incoming: only messages on the custom inner channel are accepted, every envelope must pass
 * HMAC-SHA256 verification with {@code network.secret}, timestamp skew and per-envelope replay
 * deduplication are checked, and self-originated broadcasts are ignored. A vanilla client cannot
 * forge envelopes without the shared secret.
 */
public final class NetworkMessagingBridge implements PluginMessageListener {

  private static final int MAX_INCOMING_BYTES = Short.MAX_VALUE;

  private final ReportDeskPlugin plugin;
  private final NetworkService service;
  private boolean outgoingRegistered;
  private boolean incomingRegistered;

  NetworkMessagingBridge(ReportDeskPlugin plugin, NetworkService service) {
    this.plugin = plugin;
    this.service = service;
  }

  /** Registers channels. Only called when network mode (or cross-server teleport) is enabled. */
  void register(boolean innerMessagesEnabled) {
    try {
      plugin.getServer().getMessenger().registerOutgoingPluginChannel(
          plugin, NetworkProtocol.BUNGEE_CHANNEL);
      outgoingRegistered = true;
    } catch (RuntimeException exception) {
      plugin.warning("[network] could not register outgoing BungeeCord channel: "
          + exception.getMessage());
    }
    if (innerMessagesEnabled) {
      try {
        plugin.getServer().getMessenger().registerIncomingPluginChannel(
            plugin, NetworkProtocol.INNER_CHANNEL, this);
        incomingRegistered = true;
      } catch (RuntimeException exception) {
        plugin.warning("[network] could not register incoming plugin channel: "
            + exception.getMessage());
      }
    }
  }

  void unregister() {
    try {
      if (incomingRegistered) {
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(
            plugin, NetworkProtocol.INNER_CHANNEL, this);
      }
    } catch (RuntimeException ignored) {
      // Server may already be shutting down its messenger.
    }
    try {
      if (outgoingRegistered) {
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(
            plugin, NetworkProtocol.BUNGEE_CHANNEL);
      }
    } catch (RuntimeException ignored) {
      // Ignore teardown races.
    }
    incomingRegistered = false;
    outgoingRegistered = false;
  }

  boolean canSend() {
    return outgoingRegistered;
  }

  @Override
  public void onPluginMessageReceived(String channel, Player player, byte[] message) {
    // AGENTS rule 5: disabled path performs exactly one boolean check and returns immediately.
    if (!service.activeForLiveMessages()) {
      return;
    }
    if (!NetworkProtocol.INNER_CHANNEL.equals(channel)
        || message == null
        || message.length == 0
        || message.length > MAX_INCOMING_BYTES) {
      return;
    }
    NetworkEnvelope envelope =
        NetworkCodec.decode(new String(message, StandardCharsets.UTF_8));
    if (envelope == null
        || !NetworkCodec.verify(service.settings().secret(), envelope)
        || envelope.origin().equalsIgnoreCase(service.localNodeId())) {
      return;
    }
    long now = System.currentTimeMillis();
    long skewMs = service.settings().clockSkewSeconds() * 1_000L;
    if (envelope.at() < now - skewMs || envelope.at() > now + skewMs) {
      return;
    }
    NetworkMerger merger = service.mergerInstance();
    if (merger == null) {
      return;
    }
    switch (envelope.type()) {
      case NetworkProtocol.TYPE_SYNC_PING -> {
        if (service.acceptLiveMessageId(envelope.id())) {
          service.requestPoll();
        }
      }
      case NetworkProtocol.TYPE_HEARTBEAT -> {
        if (service.acceptLiveMessageId(envelope.id())) {
          JsonObject payload = envelope.payload();
          JsonArray players =
              payload.has(NetworkProtocol.FIELD_PLAYERS)
                      && payload.get(NetworkProtocol.FIELD_PLAYERS).isJsonArray()
                  ? payload.getAsJsonArray(NetworkProtocol.FIELD_PLAYERS)
                  : new JsonArray();
          merger.mergeHeartbeat(
              envelope.origin(),
              payload.has(NetworkProtocol.FIELD_PROXY)
                  ? payload.get(NetworkProtocol.FIELD_PROXY).getAsString()
                  : "",
              payload.has(NetworkProtocol.FIELD_DISPLAY)
                  ? payload.get(NetworkProtocol.FIELD_DISPLAY).getAsString()
                  : "",
              players,
              now);
        }
      }
      default -> {
        // Only small presence/wake-up frames travel over live messaging; bulk sync uses journal.
      }
    }
  }

  /** Signs and broadcasts a small inner envelope via {@code Forward} to a target or all servers. */
  void broadcastInner(String type, JsonObject payload, String targetProxyServer) {
    if (!outgoingRegistered || !service.activeForLiveMessages()) {
      return;
    }
    NetworkEnvelope signed =
        NetworkCodec.sign(
            service.settings().secret(),
            new NetworkEnvelope(
                NetworkProtocol.VERSION,
                service.localNodeId(),
                0L,
                UUID.randomUUID().toString(),
                type,
                System.currentTimeMillis(),
                payload,
                ""));
    byte[] inner = NetworkCodec.encode(signed).getBytes(StandardCharsets.UTF_8);
    if (inner.length > Short.MAX_VALUE) {
      return;
    }
    byte[] outer = buildForwardPacket(targetProxyServer, inner);
    if (outer == null) {
      return;
    }
    plugin.taskScheduler().mainTask(() -> {
      if (!outgoingRegistered || !service.activeForLiveMessages()) {
        return;
      }
      Player relay = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
      if (relay != null) {
        relay.sendPluginMessage(plugin, NetworkProtocol.BUNGEE_CHANNEL, outer);
      }
    });
  }

  /** Sends a player to another proxy server using the built-in {@code Connect} subchannel. */
  public void connectPlayer(UUID playerUuid, String proxyServerName) {
    if (!outgoingRegistered || playerUuid == null || proxyServerName == null || proxyServerName.isBlank()) {
      return;
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeUTF("Connect");
      out.writeUTF(proxyServerName);
    } catch (IOException exception) {
      return;
    }
    byte[] packet = bytes.toByteArray();
    plugin.taskScheduler().forPlayer(
        playerUuid,
        () -> {
          Player online = Bukkit.getPlayer(playerUuid);
          if (online != null && online.isOnline() && outgoingRegistered) {
            online.sendPluginMessage(plugin, NetworkProtocol.BUNGEE_CHANNEL, packet);
          }
        });
  }

  private static byte[] buildForwardPacket(String targetProxyServer, byte[] inner) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeUTF("Forward");
      out.writeUTF(
          targetProxyServer == null || targetProxyServer.isBlank()
              ? NetworkProtocol.FORWARD_ALL
              : targetProxyServer);
      out.writeUTF(NetworkProtocol.INNER_CHANNEL);
      out.writeShort(inner.length);
      out.write(inner);
      return bytes.toByteArray();
    } catch (IOException exception) {
      return null;
    }
  }
}
