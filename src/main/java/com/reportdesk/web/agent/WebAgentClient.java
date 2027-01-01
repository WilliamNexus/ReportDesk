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

package com.reportdesk.web.agent;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reportdesk.web.WebAgentConfig;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * OpenAI-compatible chat-completions transport for the web admin agent.
 *
 * <p>Supports standard {@code choices[0].message.tool_calls} function calling as well as a lenient
 * JSON fallback when a model emits tool invocations inside {@code content}. Runs strictly off the
 * server main thread on daemon HTTP threads, with a per-call timeout and a bounded response body.
 */
public final class WebAgentClient implements WebAgentRuntime.LlmClient, AutoCloseable {

  private static final int BUFFER_SIZE = 8_192;
  private static final int ERROR_EXCERPT_CHARS = 240;

  private final Gson gson = new Gson();
  private final ExecutorService executor;
  private final HttpClient http;

  public WebAgentClient() {
    this.executor =
        Executors.newCachedThreadPool(
            runnable -> {
              Thread thread = new Thread(runnable, "ReportDesk-Web-LLM");
              thread.setDaemon(true);
              return thread;
            });
    this.http =
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .executor(executor)
            .build();
  }

  @Override
  public WebAgentRuntime.LlmReply complete(
      WebAgentConfig config, List<Map<String, Object>> messages, List<JsonObject> tools)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("model", config.model());
    payload.put("messages", messages);
    payload.put("temperature", config.temperature());
    if (!tools.isEmpty()) {
      payload.put("tools", tools);
    }

    HttpRequest.Builder builder =
        HttpRequest.newBuilder()
            .uri(URI.create(config.endpoint()))
            .timeout(Duration.ofSeconds(config.timeoutSeconds()))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(payload), StandardCharsets.UTF_8));
    if (!config.apiKey().isEmpty()) {
      builder.header("Authorization", "Bearer " + config.apiKey());
    }

    HttpResponse<byte[]> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    byte[] bodyBytes = readLimited(response.body(), config.maxResponseBytes());
    String body = new String(bodyBytes, StandardCharsets.UTF_8);
    if (response.statusCode() < 200 || response.statusCode() >= 300) {
      throw new IllegalStateException(
          "LLM HTTP " + response.statusCode() + ": " + excerpt(body));
    }
    return parseReply(body);
  }

  /** Parses an OpenAI-compatible chat-completions response. */
  public static WebAgentRuntime.LlmReply parseReply(String body) {
    JsonObject root = JsonParser.parseString(body).getAsJsonObject();
    JsonElement choices = root.get("choices");
    if (choices == null || !choices.isJsonArray() || choices.getAsJsonArray().isEmpty()) {
      throw new IllegalStateException("LLM response has no choices");
    }
    JsonObject choice = choices.getAsJsonArray().get(0).getAsJsonObject();
    JsonObject message = choice.getAsJsonObject("message");
    if (message == null) {
      message = choice.getAsJsonObject("delta");
    }
    if (message == null) {
      throw new IllegalStateException("LLM response has no message");
    }
    String content = textOf(message.get("content"));
    List<WebAgentRuntime.ToolCall> calls = new ArrayList<>();
    JsonElement toolCalls = message.get("tool_calls");
    if (toolCalls != null && toolCalls.isJsonArray()) {
      int index = 0;
      for (JsonElement element : toolCalls.getAsJsonArray()) {
        if (!element.isJsonObject()) {
          continue;
        }
        JsonObject call = element.getAsJsonObject();
        JsonObject function = call.getAsJsonObject("function");
        if (function == null) {
          continue;
        }
        String name = textOf(function.get("name"));
        if (name == null || name.isBlank()) {
          continue;
        }
        String id = textOf(call.get("id"));
        if (id == null || id.isBlank()) {
          id = "call-" + index;
        }
        JsonElement args = function.get("arguments");
        JsonObject arguments = argsToObject(args);
        calls.add(new WebAgentRuntime.ToolCall(id, name, arguments));
        index++;
      }
    }
    if (calls.isEmpty() && content != null && !content.isBlank()) {
      calls.addAll(parseEmbeddedCalls(content));
    }
    return new WebAgentRuntime.LlmReply(content, calls);
  }

  /** Lenient fallback for models that return tool calls as JSON inside the content text. */
  private static List<WebAgentRuntime.ToolCall> parseEmbeddedCalls(String content) {
    List<WebAgentRuntime.ToolCall> result = new ArrayList<>();
    String trimmed = content.trim();
    int start = trimmed.indexOf('{');
    int end = trimmed.lastIndexOf('}');
    if (start < 0 || end <= start) {
      return result;
    }
    try {
      JsonObject root = JsonParser.parseString(trimmed.substring(start, end + 1)).getAsJsonObject();
      JsonArray array;
      if (root.has("tools") && root.get("tools").isJsonArray()) {
        array = root.getAsJsonArray("tools");
      } else if (root.has("tool") || root.has("name")) {
        array = new JsonArray();
        array.add(root);
      } else {
        return result;
      }
      int index = 0;
      for (JsonElement element : array) {
        if (!element.isJsonObject()) {
          continue;
        }
        JsonObject call = element.getAsJsonObject();
        String name = textOf(call.has("tool") ? call.get("tool") : call.get("name"));
        if (name == null || name.isBlank()) {
          continue;
        }
        JsonElement arguments = call.has("arguments") ? call.get("arguments") : call.get("params");
        result.add(new WebAgentRuntime.ToolCall("call-" + index, name, argsToObject(arguments)));
        index++;
      }
    } catch (RuntimeException ignored) {
      // Plain conversational reply; no embedded tool call.
    }
    return result;
  }

  private static JsonObject argsToObject(JsonElement element) {
    if (element == null || element.isJsonNull()) {
      return new JsonObject();
    }
    if (element.isJsonObject()) {
      return element.getAsJsonObject();
    }
    if (element.isJsonPrimitive()) {
      try {
        JsonElement parsed = JsonParser.parseString(element.getAsString());
        if (parsed.isJsonObject()) {
          return parsed.getAsJsonObject();
        }
      } catch (RuntimeException ignored) {
        // Non-JSON argument string; ignore.
      }
    }
    return new JsonObject();
  }

  private static String textOf(JsonElement element) {
    if (element == null || element.isJsonNull()) {
      return null;
    }
    return element.isJsonPrimitive() ? element.getAsString() : element.toString();
  }

  private static String excerpt(String body) {
    return body.length() <= ERROR_EXCERPT_CHARS
        ? body
        : body.substring(0, ERROR_EXCERPT_CHARS) + "...";
  }

  private static byte[] readLimited(byte[] bytes, int limit) throws IOException {
    if (bytes.length <= limit) {
      return bytes;
    }
    throw new IOException("LLM response exceeded " + limit + " bytes");
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }

  /** Waits briefly for in-flight calls to finish when the console listener stops. */
  public void shutdown() {
    executor.shutdown();
    try {
      executor.awaitTermination(2, TimeUnit.SECONDS);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
    }
  }
}
