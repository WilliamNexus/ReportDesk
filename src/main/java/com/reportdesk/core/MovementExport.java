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

package com.reportdesk.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.List;

/**
 * JSON document for exporting trajectory samples to external visualisation tools (roadmap R4).
 *
 * <p>The document deliberately carries only the target name, export timestamp, a schema tag and
 * geometry samples — no IP addresses, reporter identities, chat logs or other sensitive fields.
 * Parsing is strictly total: missing, truncated or malformed input yields an empty document rather
 * than throwing.
 */
public final class MovementExport {

  public static final String SCHEMA = "movement-export-v1";

  private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

  private static final Document EMPTY =
      new Document(SCHEMA, 0L, "", false, List.of());

  private MovementExport() {}

  /** One exported sample. Extra orientation/velocity fields are {@code null} when disabled. */
  public record Sample(
      long t,
      String world,
      double x,
      double y,
      double z,
      boolean onGround,
      Float yaw,
      Float pitch,
      Double vx,
      Double vy,
      Double vz) {}

  /** The exported document root. */
  public record Document(
      String schema, long exportedAt, String target, boolean extraFields, List<Sample> samples) {

    public Document {
      schema = schema == null ? "" : schema;
      target = target == null ? "" : target;
      samples = samples == null ? List.of() : List.copyOf(samples);
    }
  }

  public static String toJson(Document document) {

    return GSON.toJson(document == null ? EMPTY : document);
  }

  /**
   * Parses an export document; returns {@link #empty()} when the input is missing, blank,
   * malformed or carries an unsupported schema. Never throws.
   */
  public static Document parse(String text) {

    if (text == null || text.isBlank()) {

      return EMPTY;
    }

    try {

      Document parsed = GSON.fromJson(text, Document.class);

      if (parsed == null || !SCHEMA.equals(parsed.schema())) {

        return EMPTY;
      }

      return parsed;

    } catch (RuntimeException exception) {

      return EMPTY;
    }
  }

  /** Empty, well-formed document used for missing or corrupt files. */
  public static Document empty() {

    return EMPTY;
  }
}
