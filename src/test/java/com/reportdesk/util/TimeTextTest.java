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

package com.reportdesk.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.i18n.Messages;
import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TimeTextTest {

  private final Messages messages =
      Messages.fromMap(
          Map.of(
              "time",
                  Map.of(
                      "now", "<green>now</green>",
                      "seconds-ago", "<gray>%value%s ago</gray>",
                      "minutes-ago", "<gray>%value%m ago</gray>",
                      "hours-ago", "<gray>%value%h ago</gray>",
                      "days-ago", "<gray>%value%d ago</gray>"),
              "general", Map.of("none", "<gray>-</gray>"),
              "time-format", Map.of("date", "yyyy-MM-dd")),
          "en_US");

  @Test
  void absoluteTimestampUsesConfiguredFormatter() {

    long timestamp = Instant.parse("2026-01-02T03:04:05Z").toEpochMilli();

    assertEquals("2026-01-02", TimeText.absolute(timestamp, messages));

    assertEquals("-", TimeText.absolute(0L, messages));
  }

  @Test
  void relativeDescribesSecondsMinutesHoursAndDays() {

    long now = 10L * 86_400_000L;

    assertEquals("now", Messages.stripColors(TimeText.relative(now - 1_000L, now, messages)));

    assertEquals("10s ago", Messages.stripColors(TimeText.relative(now - 10_000L, now, messages)));

    assertEquals("5m ago", Messages.stripColors(TimeText.relative(now - 5L * 60_000L, now, messages)));

    assertEquals("3h ago", Messages.stripColors(TimeText.relative(now - 3L * 3_600_000L, now, messages)));

    assertEquals(
        "2d ago", Messages.stripColors(TimeText.relative(now - 2L * 86_400_000L, now, messages)));
  }

  @Test
  void negativeOrMissingTimestampsAreSafe() {

    assertEquals("-", Messages.stripColors(TimeText.relative(0L, 1_000L, messages)));

    assertEquals("now", Messages.stripColors(TimeText.relative(2_000L, 1_000L, messages)));
  }

  @Test
  void durationFormatsLargestUnits() {

    assertEquals("-", TimeText.duration(0L, messages));

    assertEquals("5s", TimeText.duration(5_000L, messages));

    assertEquals("2m 3s", TimeText.duration(123_000L, messages));

    assertEquals("1h 1m", TimeText.duration(3_660_000L, messages));

    assertEquals("2d 1h", TimeText.duration(2L * 86_400_000L + 3_600_000L, messages));
  }

  @Test
  void realLanguageFileCanBeLoaded() {

    try (InputStream input = TimeTextTest.class.getResourceAsStream("/lang/en_US.yml")) {

      assertNotNull(input);

      Messages real = Messages.fromStream(input, "en_US");

      assertTrue(real.has("time.now"), "time.now missing");

      String raw = real.raw("time.now");

      String rendered = real.render(raw, Map.of());

      assertEquals(
          "just now",
          Messages.stripColors(rendered),
          "raw=" + raw + " rendered=" + Messages.stripColors(rendered));

    } catch (java.io.IOException exception) {

      throw new AssertionError(exception);
    }
  }
}
