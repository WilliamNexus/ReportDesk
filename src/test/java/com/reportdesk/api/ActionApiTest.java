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

package com.reportdesk.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.core.ReportSubmissionService.SubmitReason;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ActionApiTest {

  @Test
  void submitReasonMapsToStableStatus() {
    assertEquals(ActionStatus.SUCCESS, ActionStatus.from(SubmitReason.SUCCESS));
    assertEquals(ActionStatus.NOT_READY, ActionStatus.from(SubmitReason.NOT_READY));
    assertEquals(ActionStatus.INVALID_TARGET, ActionStatus.from(SubmitReason.INVALID_TARGET));
    assertEquals(ActionStatus.INVALID_CATEGORY, ActionStatus.from(SubmitReason.CATEGORY_UNKNOWN));
    assertEquals(ActionStatus.CATEGORY_DISABLED, ActionStatus.from(SubmitReason.CATEGORY_DISABLED));
    assertEquals(ActionStatus.SELF_REPORT, ActionStatus.from(SubmitReason.SELF_REPORT));
    assertEquals(ActionStatus.TARGET_OFFLINE, ActionStatus.from(SubmitReason.REQUIRES_ONLINE));
    assertEquals(ActionStatus.TARGET_OFFLINE, ActionStatus.from(SubmitReason.OFFLINE_DISABLED));
    assertEquals(ActionStatus.DETAIL_PROBLEM, ActionStatus.from(SubmitReason.DETAIL_EMPTY));
    assertEquals(ActionStatus.RATE_LIMITED, ActionStatus.from(SubmitReason.COOLDOWN));
    assertEquals(ActionStatus.RATE_LIMITED, ActionStatus.from(SubmitReason.DAILY_LIMIT));
    assertEquals(ActionStatus.DUPLICATE, ActionStatus.from(SubmitReason.DUPLICATE));
    assertEquals(ActionStatus.CANCELLED, ActionStatus.from(SubmitReason.CANCELLED));
    assertEquals(ActionStatus.ERROR, ActionStatus.from(null));
  }

  @Test
  void successResultIsSuccessfulAndCarriesId() {
    ActionResult result = ActionResult.ok(null, "done", "report.success");
    assertTrue(result.success());
    assertEquals(ActionStatus.SUCCESS, result.status());
    assertEquals(0L, result.reportId());
    assertTrue(result.report().isEmpty());
  }

  @Test
  void failureResultIsNotSuccessfulAndKeepsPlaceholders() {
    ActionResult result =
        ActionResult.failure(
            ActionStatus.RATE_LIMITED, "slow down", "report.cooldown", Map.of("seconds", "5"));
    assertFalse(result.success());
    assertEquals(ActionStatus.RATE_LIMITED, result.status());
    assertEquals("5", result.placeholders().get("seconds"));
    assertEquals("slow down", result.message());
  }

  @Test
  void decisionFactoriesProduceExpectedFlags() {
    SubmitInterceptor.Decision allow = SubmitInterceptor.Decision.allow("annotated");
    assertTrue(allow.allow());
    assertEquals("annotated", allow.note());

    SubmitInterceptor.Decision deny = SubmitInterceptor.Decision.deny("");
    assertFalse(deny.allow());
    assertEquals("Submission blocked", deny.denyMessage());
  }
}
