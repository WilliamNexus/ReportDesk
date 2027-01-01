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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.web.WebApiConfig.WebAccount;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Guards the non-secret session view and revocation path behind R6's session panel. */
class WebAuthSessionManagementTest {

  private static WebAuth auth(AtomicLong clock) {
    WebApiConfig config =
        new WebApiConfig(
            true,
            "127.0.0.1",
            8888,
            List.of(new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin"))),
            480,
            120,
            10,
            10,
            65_536,
            20,
            1_000,
            false,
            25,
            25,
            false,
            "",
            "",
            "");
    return new WebAuth(config, clock::get);
  }

  @Test
  void sessionViewsExposeMetadataButNeverTokens() {
    AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    WebAuth auth = auth(clock);
    String token = auth.login("admin", "pw", "127.0.0.1").token();
    assertFalse(token.isBlank());

    List<WebAuth.SessionView> views = auth.sessionViews(token);
    assertEquals(1, views.size());
    WebAuth.SessionView view = views.get(0);
    assertEquals("admin", view.username());
    assertEquals(Set.of("admin"), view.permissions());
    assertTrue(view.current());
    assertEquals(12, view.id().length());
    assertFalse(view.toString().contains(token), "session view must never include the bearer token");
    assertNotEquals(token, view.id());
  }

  @Test
  void revokeBlocksSelfAndInvalidatesOtherSessionPlusStreams() {
    AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    WebAuth auth = auth(clock);
    String adminToken = auth.login("admin", "pw", "127.0.0.1").token();
    String secondToken = auth.login("admin", "pw", "127.0.0.2").token();
    String stream = auth.issueStreamToken(adminToken);

    var views = auth.sessionViews(secondToken);
    String selfId =
        views.stream().filter(WebAuth.SessionView::current).findFirst().orElseThrow().id();
    String otherId =
        views.stream().filter(view -> !view.current()).findFirst().orElseThrow().id();

    assertEquals(
        WebAuth.RevokeResult.SELF_DENIED, auth.revokeSession(selfId, secondToken),
        "current session cannot be revoked through the admin panel");
    assertEquals(WebAuth.RevokeResult.NOT_FOUND, auth.revokeSession("nonexistent", secondToken));

    assertEquals(WebAuth.RevokeResult.REVOKED, auth.revokeSession(otherId, secondToken));
    assertNull(auth.authenticate(adminToken));
    assertNull(auth.authenticateStream(stream), "stream tokens of revoked user are dropped");
    assertTrue(auth.sessionViews(secondToken).get(0).current());
    assertTrue(auth.authenticate(secondToken) != null, "caller's own session stays alive");
  }
}
