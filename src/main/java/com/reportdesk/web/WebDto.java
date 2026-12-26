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

import com.reportdesk.core.ChatSample;
import com.reportdesk.core.Evidence;
import com.reportdesk.core.Report;
import com.reportdesk.core.ReportNote;
import com.reportdesk.core.ReportPriority;
import com.reportdesk.core.ReportReply;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure mappers from plugin records to the JSON shape used by the browser console. */
public final class WebDto {

  private WebDto() {}

  /**
   * Full report view. Uses the evidence metadata embedded in {@link Report} so no disk IO is
   * required; the full evidence snapshot is served by a separate endpoint.
   */
  public static Map<String, Object> report(Report report) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", report.id());
    map.put("target", report.targetName());
    map.put("reporter", report.reporterName());
    map.put("category", report.category());
    map.put("detail", report.detail());
    map.put("status", status(report));
    map.put("priority", priority(report.priority()));
    map.put("createdAt", report.createdAt());
    map.put("updatedAt", report.updatedAt());
    map.put("claimedBy", report.claimedByName());
    map.put("claimedAt", report.claimedAt());
    map.put("closedBy", report.closedByName());
    map.put("closedAt", report.closedAt());
    map.put("verdict", verdict(report));
    map.put("closeNote", report.closeNote());
    map.put("notes", notes(report.notes()));
    map.put("replies", replies(report.replies()));
    map.put("evidence", evidenceMeta(report));
    map.put("systemGenerated", report.systemGenerated());
    map.put("server", report.server());
    map.put("targetServer", report.targetServer());
    map.put("smartScore", report.smartScore());
    map.put("slaDueAt", report.slaDueAt());
    map.put(
        "location",
        Map.of(
            "world", report.evidence().world(),
            "x", report.evidence().x(),
            "y", report.evidence().y(),
            "z", report.evidence().z()));
    return map;
  }

  public static Map<String, Object> evidenceMeta(Report report) {
    var meta = report.evidence();
    if (!meta.present()) {
      return null;
    }
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("capturedAt", meta.capturedAt());
    map.put("world", meta.world());
    map.put("x", meta.x());
    map.put("y", meta.y());
    map.put("z", meta.z());
    map.put("inventoryCount", meta.inventoryItems());
    map.put("chatCount", meta.chatLines());
    map.put("blockBreaks", meta.blockBreakSamples());
    map.put("movement", meta.movementSamples());
    map.put("full", false);
    return map;
  }

  /** Complete evidence snapshot, read from the async storage layer. */
  public static Map<String, Object> evidence(Evidence evidence) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("capturedAt", evidence.capturedAt());
    map.put("world", evidence.world());
    map.put("x", evidence.x());
    map.put("y", evidence.y());
    map.put("z", evidence.z());
    map.put("gameMode", evidence.gameMode());
    map.put("health", evidence.health());
    map.put("food", evidence.foodLevel());
    map.put("ping", evidence.ping());
    map.put("inventory", List.copyOf(evidence.inventory()));
    map.put("armor", List.copyOf(evidence.armor()));
    map.put("chat", chat(evidence.chat()));
    map.put("blockBreaks", evidence.blockBreaks().size());
    map.put("movement", evidence.movement().size());
    map.put("full", true);
    return map;
  }

  public static String status(Report report) {
    return report.status().name().toLowerCase(Locale.ROOT);
  }

  public static String verdict(Report report) {
    String value = report.verdict();
    if (value == null || value.isBlank()) {
      return switch (report.status()) {
        case RESOLVED -> "resolved";
        case REJECTED -> "rejected";
        case DUPLICATE -> "duplicate";
        case AUTO_CLOSED -> "auto_closed";
        default -> "";
      };
    }
    return value.toLowerCase(Locale.ROOT);
  }

  public static String priority(ReportPriority priority) {
    return priority == null ? "normal" : priority.name().toLowerCase(Locale.ROOT);
  }

  private static List<Map<String, Object>> notes(List<ReportNote> notes) {
    List<Map<String, Object>> result = new ArrayList<>();
    for (ReportNote note : notes) {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("by", note.authorName());
      map.put("at", note.createdAt());
      map.put("text", note.text());
      result.add(map);
    }
    return result;
  }

  private static List<Map<String, Object>> replies(List<ReportReply> replies) {
    List<Map<String, Object>> result = new ArrayList<>();
    for (ReportReply reply : replies) {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("by", reply.authorName());
      map.put("staff", reply.staff());
      map.put("at", reply.createdAt());
      map.put("text", reply.text());
      result.add(map);
    }
    return result;
  }

  private static List<String> chat(List<ChatSample> samples) {
    List<String> lines = new ArrayList<>();
    for (ChatSample sample : samples) {
      lines.add(sample.playerName() + ": " + sample.message());
    }
    return lines;
  }
}
