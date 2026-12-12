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

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Minimal server-sent events hub. Clients subscribe through {@code GET /api/events} and receive a
 * {@code refresh} event whenever a report or the config changes. Writes are synchronised per client
 * so two concurrent events never interleave on the same response stream.
 */
public final class WebSseHub {

  /** One open SSE connection. */
  private static final class Client {

    final HttpExchange exchange;

    final OutputStream out;

    final Set<String> permissions;

    final Object lock = new Object();

    Client(HttpExchange exchange, OutputStream out, Set<String> permissions) {
      this.exchange = exchange;
      this.out = out;
      this.permissions = permissions;
    }

    void write(String payload) throws IOException {
      synchronized (lock) {
        out.write(payload.getBytes(StandardCharsets.UTF_8));
        out.flush();
      }
    }

    void close() {
      synchronized (lock) {
        try {
          out.close();
        } catch (IOException ignored) {
          // The socket may already be gone.
        }
      }
      exchange.close();
    }
  }

  private final List<Client> clients = new CopyOnWriteArrayList<>();

  private final Consumer<String> warning;

  public WebSseHub(Consumer<String> warning) {
    this.warning = warning == null ? ignored -> {} : warning;
  }

  /** Registers a new connection and sends the initial handshake. */
  public Client add(HttpExchange exchange, Set<String> permissions) throws IOException {
    return add(exchange, permissions, Integer.MAX_VALUE);
  }

  /**
   * Registers a connection unless the configured cap is already reached. Returns {@code null} when
   * full; in that case no handshake is written and the caller must close the exchange itself.
   */
  public Client add(HttpExchange exchange, Set<String> permissions, int maxClients)
      throws IOException {
    synchronized (clients) {
      if (clients.size() >= maxClients) {
        return null;
      }
      Client client = new Client(exchange, exchange.getResponseBody(), permissions);
      clients.add(client);
      client.write("retry: 3000\n\n");
      client.write("event: hello\ndata: {\"ok\":true}\n\n");
      return client;
    }
  }

  public void remove(Object client) {
    if (client instanceof Client typed) {
      clients.remove(typed);
    }
  }

  /** True while the given connection is still registered. */
  public boolean contains(Object client) {
    return client != null && clients.contains(client);
  }

  /** Broadcasts a named event to all subscribers. Never throws. */
  public void broadcast(String event, String data) {
    String safeEvent = event == null ? "refresh" : event.toLowerCase(Locale.ROOT);
    String payload = "event: " + safeEvent + "\ndata: " + (data == null ? "{}" : data) + "\n\n";
    for (Client client : clients) {
      try {
        client.write(payload);
      } catch (IOException exception) {
        clients.remove(client);
        client.close();
      }
    }
  }

  /** Sends an SSE comment so proxies do not drop an idle connection. */
  public void heartbeat() {
    for (Client client : clients) {
      try {
        client.write(": ping\n\n");
      } catch (IOException exception) {
        clients.remove(client);
        client.close();
      }
    }
  }

  public int size() {
    return clients.size();
  }

  public void close() {
    for (Client client : clients) {
      client.close();
    }
    clients.clear();
  }
}
