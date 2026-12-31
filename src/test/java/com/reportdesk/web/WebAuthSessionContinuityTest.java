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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.web.WebApiConfig.WebAccount;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for reloading the browser console: saving config from the web panel rebuilds the
 * listener, but must not rotate the temporary password or log every browser out.
 */
class WebAuthSessionContinuityTest {

  private static WebApiConfig withoutAccounts() {
    return new WebApiConfig(
        true,
        "127.0.0.1",
        8888,
        List.of(),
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
  }

  @Test
  void reloadReusesTemporaryPassword() {
    WebAuth auth = new WebAuth(withoutAccounts());
    String password = auth.ensureBootstrapAccount();
    assertNotNull(password);
    assertTrue(auth.temporaryAccount());

    // Simulate a listener rebuild where config still has no permanent accounts.
    auth.syncAccounts(List.of());
    assertNull(auth.ensureBootstrapAccount(), "reload must not generate a second password");
    assertEquals(
        WebAuth.LoginResult.OK, auth.login("admin", password, "127.0.0.1").result());
  }

  @Test
  void reloadKeepsExistingBrowserSession() {
    WebAuth auth = new WebAuth(withoutAccounts());
    String password = auth.ensureBootstrapAccount();
    String token = auth.login("admin", password, "127.0.0.1").token();
    assertNotNull(token);
    assertNotNull(auth.issueStreamToken(token), "SSE stream token should also be live");

    auth.syncAccounts(List.of());
    auth.ensureBootstrapAccount();

    assertNotNull(auth.authenticate(token), "browser session must survive a listener rebuild");
  }

  @Test
  void permanentAccountsReplaceTemporaryPasswordAndRevokeItsSessions() {
    WebAuth auth = new WebAuth(withoutAccounts());
    String temporary = auth.ensureBootstrapAccount();
    String token = auth.login("admin", temporary, "127.0.0.1").token();

    WebAccount permanent = new WebAccount("admin", WebAuth.digest("secret"), Set.of("admin"));
    auth.syncAccounts(List.of(permanent));

    assertFalse(auth.temporaryAccount());
    assertNull(auth.authenticate(token), "full-permission bootstrap session must be revoked");
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("admin", temporary, "127.0.0.1").result());
    assertEquals(
        WebAuth.LoginResult.OK, auth.login("admin", "secret", "127.0.0.1").result());
  }

  @Test
  void reloadWithPermanentAccountsKeepsTheirSessions() {
    WebAccount account = new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin"));
    WebApiConfig config =
        new WebApiConfig(
            true,
            "127.0.0.1",
            8888,
            List.of(account),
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
    WebAuth auth = new WebAuth(config);
    String token = auth.login("admin", "pw", "127.0.0.1").token();
    assertNotNull(token);

    auth.syncAccounts(List.of(account));

    assertNotNull(auth.authenticate(token), "permanent-account sessions must survive a reload");
    assertFalse(auth.temporaryAccount());
  }
}
