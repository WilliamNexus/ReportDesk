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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WebAgentClientTest {

  @Test
  void parsesStandardOpenAiToolCalls() {
    String body = """
        {"choices":[{"index":0,"message":{"role":"assistant","content":null,
          "tool_calls":[{"id":"call_abc","type":"function",
            "function":{"name":"claim_report","arguments":"{\\"id\\":12}"}}]}}]}
        """;
    WebAgentRuntime.LlmReply reply = WebAgentClient.parseReply(body);
    assertEquals(1, reply.toolCalls().size());
    assertEquals("call_abc", reply.toolCalls().get(0).id());
    assertEquals("claim_report", reply.toolCalls().get(0).name());
    assertEquals(12, reply.toolCalls().get(0).arguments().get("id").getAsInt());
  }

  @Test
  void parsesObjectArgumentsAndLenientEmbeddedJson() {
    String standard = """
        {"choices":[{"message":{"tool_calls":[
          {"function":{"name":"get_report","arguments":{"id":7}}}]}}]}
        """;
    WebAgentRuntime.LlmReply first = WebAgentClient.parseReply(standard);
    assertEquals("get_report", first.toolCalls().get(0).name());
    assertEquals(7, first.toolCalls().get(0).arguments().get("id").getAsInt());
    assertTrue(first.toolCalls().get(0).id().startsWith("call-"));

    String embedded =
        "{\"choices\":[{\"message\":{\"content\":\"{\\\"tool\\\":\\\"search_reports\\\","
            + "\\\"arguments\\\":{\\\"status\\\":\\\"overdue\\\"}}\"}}]}";
    WebAgentRuntime.LlmReply second = WebAgentClient.parseReply(embedded);
    assertEquals(1, second.toolCalls().size());
    assertEquals("search_reports", second.toolCalls().get(0).name());
    assertEquals("overdue", second.toolCalls().get(0).arguments().get("status").getAsString());
  }

  @Test
  void parsesPlainConversationalReplyAndRejectsMalformedResponses() {
    WebAgentRuntime.LlmReply reply =
        WebAgentClient.parseReply("{\"choices\":[{\"message\":{\"content\":\"你好\"}}]}");
    assertEquals("你好", reply.content());
    assertTrue(reply.toolCalls().isEmpty());

    assertThrows(IllegalStateException.class, () -> WebAgentClient.parseReply("{}"));
    assertThrows(IllegalStateException.class, () -> WebAgentClient.parseReply("{\"choices\":[]}"));
  }
}
