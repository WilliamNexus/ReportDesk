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

import java.net.URI;
import java.util.Locale;

/**
 * Validated settings for the optional LLM-backed web admin agent.
 *
 * <p>This is an enhancement layer of the browser console: {@link #enabled()} is {@code false} by
 * default and a disabled agent performs a single boolean check before returning. All operational
 * thresholds are supplied by {@code config.yml}; the compact constructor only clamps out-of-range
 * values into safe bounds so a broken file cannot open an unbounded loop or accept unlimited input.
 *
 * <p>The endpoint must be an OpenAI-compatible chat completions API. Plain HTTP is only permitted
 * for loopback addresses (local Ollama / vLLM / llama.cpp deployments); remote endpoints require
 * HTTPS. This prevents a misconfigured agent from being used to probe internal plain-HTTP services.
 */
public record WebAgentConfig(
    boolean enabled,
    String baseUrl,
    String apiKey,
    String model,
    String systemPrompt,
    int timeoutSeconds,
    int maxToolRounds,
    int maxContextMessages,
    int historyLimit,
    int rateLimitPerMinute,
    int maxPromptChars,
    int maxResponseBytes,
    int confirmationTtlSeconds,
    int undoTtlSeconds,
    boolean requireConfirmDestructive,
    double temperature) {

  /** Bounds and fallbacks; config.yml / ConfigLoader are the authoritative source of values. */
  public static final int DEFAULT_TIMEOUT_SECONDS = 30;
  public static final int DEFAULT_MAX_TOOL_ROUNDS = 4;
  public static final int DEFAULT_MAX_CONTEXT_MESSAGES = 20;
  public static final int DEFAULT_HISTORY_LIMIT = 40;
  public static final int DEFAULT_RATE_LIMIT_PER_MINUTE = 10;
  public static final int DEFAULT_MAX_PROMPT_CHARS = 2_000;
  public static final int DEFAULT_MAX_RESPONSE_BYTES = 262_144;
  public static final int DEFAULT_CONFIRMATION_TTL_SECONDS = 120;
  public static final int DEFAULT_UNDO_TTL_SECONDS = 300;
  public static final double DEFAULT_TEMPERATURE = 0.2;

  private static final int MAX_URL_LENGTH = 512;
  private static final String COMPLETIONS_PATH = "/chat/completions";

  /** Safe inert configuration used when the agent is disabled or absent. */
  public static final WebAgentConfig DISABLED =
      new WebAgentConfig(
          false,
          "",
          "",
          "",
          "",
          DEFAULT_TIMEOUT_SECONDS,
          DEFAULT_MAX_TOOL_ROUNDS,
          DEFAULT_MAX_CONTEXT_MESSAGES,
          DEFAULT_HISTORY_LIMIT,
          DEFAULT_RATE_LIMIT_PER_MINUTE,
          DEFAULT_MAX_PROMPT_CHARS,
          DEFAULT_MAX_RESPONSE_BYTES,
          DEFAULT_CONFIRMATION_TTL_SECONDS,
          DEFAULT_UNDO_TTL_SECONDS,
          true,
          DEFAULT_TEMPERATURE);

  public WebAgentConfig {
    baseUrl = baseUrl == null ? "" : baseUrl.trim();
    apiKey = apiKey == null ? "" : apiKey.trim();
    model = model == null ? "" : model.trim();
    systemPrompt = systemPrompt == null ? "" : systemPrompt.trim();
    timeoutSeconds = clamp(timeoutSeconds, 1, 120, DEFAULT_TIMEOUT_SECONDS);
    maxToolRounds = clamp(maxToolRounds, 1, 8, DEFAULT_MAX_TOOL_ROUNDS);
    maxContextMessages = clamp(maxContextMessages, 2, 60, DEFAULT_MAX_CONTEXT_MESSAGES);
    historyLimit = clamp(historyLimit, 2, 200, DEFAULT_HISTORY_LIMIT);
    rateLimitPerMinute = clamp(rateLimitPerMinute, 1, 120, DEFAULT_RATE_LIMIT_PER_MINUTE);
    maxPromptChars = clamp(maxPromptChars, 20, 10_000, DEFAULT_MAX_PROMPT_CHARS);
    maxResponseBytes = clamp(maxResponseBytes, 4_096, 2_097_152, DEFAULT_MAX_RESPONSE_BYTES);
    confirmationTtlSeconds = clamp(confirmationTtlSeconds, 10, 1_800, DEFAULT_CONFIRMATION_TTL_SECONDS);
    undoTtlSeconds = clamp(undoTtlSeconds, 10, 1_800, DEFAULT_UNDO_TTL_SECONDS);
    if (!Double.isFinite(temperature) || temperature < 0.0 || temperature > 2.0) {
      temperature = DEFAULT_TEMPERATURE;
    }
  }

  /** True only when the agent is enabled and both endpoint and model are configured. */
  public boolean configured() {
    return enabled && endpointAllowed() && !model.isEmpty();
  }

  /** Full chat-completions URL, normalised from a base URL or a full completions URL. */
  public String endpoint() {
    if (baseUrl.isEmpty()) {
      return "";
    }
    String trimmed = baseUrl.replaceAll("/+$", "");
    if (trimmed.toLowerCase(Locale.ROOT).endsWith(COMPLETIONS_PATH)) {
      return trimmed;
    }
    return trimmed + COMPLETIONS_PATH;
  }

  /**
   * Validates the endpoint scheme and host. HTTPS is allowed for any public host; HTTP is limited
   * to loopback so local model servers work while remote clear-text calls and cloud metadata
   * endpoints are blocked.
   */
  public boolean endpointAllowed() {
    if (baseUrl.isEmpty() || baseUrl.length() > MAX_URL_LENGTH) {
      return false;
    }
    for (int i = 0; i < baseUrl.length(); i++) {
      char c = baseUrl.charAt(i);
      if (c < 0x20 || c == 0x7f) {
        return false;
      }
    }
    URI uri;
    try {
      uri = URI.create(endpoint());
    } catch (IllegalArgumentException invalid) {
      return false;
    }
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
    if (uri.getRawUserInfo() != null || host.isEmpty() || uri.getPort() < -1) {
      return false;
    }
    if ("https".equals(scheme)) {
      return !"169.254.169.254".equals(host) && !host.startsWith("169.254.");
    }
    if ("http".equals(scheme)) {
      return "localhost".equals(host)
          || "127.0.0.1".equals(host)
          || host.startsWith("127.")
          || "::1".equals(host)
          || "[::1]".equals(host);
    }
    return false;
  }

  private static int clamp(int value, int min, int max, int fallback) {
    if (value <= 0) {
      return fallback;
    }
    return Math.max(min, Math.min(max, value));
  }
}
