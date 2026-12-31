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
import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for dual-dimension login rate limiting: per resolved client IP and per
 * normalized username.
 */
class WebAuthLoginLimitTest {

  private static WebApiConfig config(int ipLimit, int userLimit) {
    WebAccount account = new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin"));
    return new WebApiConfig(
        true,
        "127.0.0.1",
        8888,
        List.of(account),
        480,
        120,
        ipLimit,
        userLimit,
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
  void ipLimitBlocksCorrectPasswordFromSameSourceAfterTenFailures() {
    WebAuth auth = new WebAuth(config(10, 100));
    for (int attempt = 0; attempt < 10; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("admin", "wrong", "203.0.113.9").result());
    }
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED, auth.login("admin", "pw", "203.0.113.9").result());
    // A different source IP is still allowed when the username window is not exhausted.
    assertNotNull(auth.login("admin", "pw", "198.51.100.2").token());
  }

  @Test
  void distributedStuffingAgainstOneUsernameIsBlockedAcrossDistinctIps() {
    WebAuth auth = new WebAuth(config(100, 10));
    for (int attempt = 0; attempt < 10; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("ADMIN", "wrong-" + attempt, "203.0.113." + attempt).result());
    }
    // Case-insensitive username normalization must share the same failure window.
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED, auth.login("admin", "pw", "198.51.100.99").result());
    // Another username is unaffected.
    assertNotNull(auth.login("other", "pw", "198.51.100.99").token());
  }

  @Test
  void eitherDimensionAloneCanBlockLogin() {
    WebAuth auth = new WebAuth(config(2, 10));
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("admin", "wrong", "203.0.113.1").result());
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("admin", "wrong", "203.0.113.1").result());
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED, auth.login("admin", "pw", "203.0.113.1").result());
    assertNotNull(auth.login("admin", "pw", "198.51.100.1").token());
  }

  @Test
  void windowsExpireAfterOneMinute() {
    AtomicLong now = new AtomicLong(1_000_000L);
    WebAuth auth = new WebAuth(config(2, 2), now::get);
    for (int attempt = 0; attempt < 2; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("admin", "wrong", "203.0.113.1").result());
    }
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED, auth.login("admin", "pw", "203.0.113.1").result());
    now.addAndGet(60_001L);
    assertNotNull(auth.login("admin", "pw", "203.0.113.1").token());
  }

  @Test
  void successfulLoginClearsBothWindows() {
    WebAuth auth = new WebAuth(config(10, 10));
    for (int attempt = 0; attempt < 9; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("unknown-" + attempt, "wrong", "203.0.113.1").result());
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("admin", "wrong", "203.0.113." + (attempt + 10)).result());
    }
    // Success from the saturated IP resets its IP window.
    assertNotNull(auth.login("admin", "pw", "203.0.113.1").token());
    for (int attempt = 0; attempt < 9; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login("unknown-b-" + attempt, "wrong", "203.0.113.1").result());
    }
    assertEquals(WebAuth.LoginResult.OK, auth.login("admin", "pw", "203.0.113.1").result());

    // Success from a fresh IP resets the saturated username window.
    assertNotNull(auth.login("admin", "pw", "198.51.100.50").token());
    assertEquals(WebAuth.LoginResult.OK, auth.login("admin", "pw", "198.51.100.51").result());
  }

  @Test
  void syncConfigAppliesReloadedLimitsWithoutDroppingSessions() {
    WebAuth auth = new WebAuth(config(10, 10));
    String token = auth.login("admin", "pw", "203.0.113.1").token();
    assertNotNull(token);

    auth.syncConfig(config(1, 1));
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("admin", "wrong", "198.51.100.1").result());
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED, auth.login("admin", "pw", "198.51.100.2").result());
    assertNotNull(auth.authenticate(token));
  }

  @Test
  void newThresholdsHaveDefaultsAndSafeClamps() {
    WebApiConfig defaults = config(0, -5);
    assertEquals(10, defaults.loginLimitPerMinute());
    assertEquals(10, defaults.loginUserLimitPerMinute());
    assertEquals("", defaults.trustedProxyIps());
    assertEquals(10_000, config(20_000, 20_000).loginUserLimitPerMinute());
  }

  @Test
  void trustedProxyIpsAreCanonicalizedInConfig() {
    WebApiConfig config = config(10, 10);
    assertEquals("", config.trustedProxyIps());
    WebApiConfig withProxies =
        new WebApiConfig(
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
            " 127.0.0.1 , example.com, ::1 ");
    assertEquals("127.0.0.1, 0:0:0:0:0:0:0:1", withProxies.trustedProxyIps());
  }

  @SuppressWarnings("unchecked")
  private static ConcurrentHashMap<String, ?> accountLoginWindows(WebAuth auth) throws Exception {
    Field field = WebAuth.class.getDeclaredField("accountLoginWindows");
    field.setAccessible(true);
    return (ConcurrentHashMap<String, ?>) field.get(auth);
  }

  @Test
  void pruneEvictsExpiredPerUsernameLoginWindows() throws Exception {
    AtomicLong now = new AtomicLong(1_000_000L);
    WebAuth auth = new WebAuth(config(100, 2), now::get);
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("bot-a", "wrong", "203.0.113.1").result());
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("bot-b", "wrong", "203.0.113.2").result());
    assertEquals(2, accountLoginWindows(auth).size());

    now.addAndGet(60_001L);
    auth.prune();
    assertTrue(accountLoginWindows(auth).isEmpty());

    // Fresh failures after pruning start from an empty window again.
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("bot-a", "wrong", "203.0.113.3").result());
    assertEquals(
        WebAuth.LoginResult.INVALID_CREDENTIALS,
        auth.login("bot-a", "wrong", "203.0.113.4").result());
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED,
        auth.login("bot-a", "pw", "203.0.113.5").result());
  }

  @Test
  void overlongUsernamesAreRejectedWithoutGrowingAccountWindows() throws Exception {
    WebAuth auth = new WebAuth(config(10, 10));
    String longName = "x".repeat(5_000);
    for (int attempt = 0; attempt < 10; attempt++) {
      assertEquals(
          WebAuth.LoginResult.INVALID_CREDENTIALS,
          auth.login(longName, "wrong", "203.0.113.1").result());
    }
    assertEquals(
        WebAuth.LoginResult.RATE_LIMITED,
        auth.login(longName, "pw", "203.0.113.1").result());
    assertTrue(accountLoginWindows(auth).isEmpty());
  }

  @Test
  void syncAccountsNeverExposesAnEmptyAccountSetToConcurrentLogins() throws Exception {
    WebAuth auth = new WebAuth(config(10, 10));
    List<WebAccount> accounts = List.of(new WebAccount("admin", WebAuth.digest("pw"), Set.of("admin")));
    AtomicBoolean sawNoAccounts = new AtomicBoolean(false);
    ExecutorService pool = Executors.newFixedThreadPool(4);
    try {
      for (int round = 0; round < 200; round++) {
        pool.execute(
            () -> {
              if (auth.login("admin", "pw", "203.0.113.7").result()
                  == WebAuth.LoginResult.NO_ACCOUNTS) {
                sawNoAccounts.set(true);
              }
            });
        pool.execute(() -> auth.syncAccounts(accounts));
      }
    } finally {
      pool.shutdown();
      assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
    }
    assertFalse(sawNoAccounts.get());
    assertEquals(WebAuth.LoginResult.OK, auth.login("admin", "pw", "203.0.113.8").result());
  }
}
