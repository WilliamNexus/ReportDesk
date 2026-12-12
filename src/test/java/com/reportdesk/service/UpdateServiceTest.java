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

package com.reportdesk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Pins the response parsing of the update check. The endpoint is operator-configurable, so the
 * parser must understand the GitHub release document it defaults to and degrade gracefully on
 * anything else instead of throwing.
 */
class UpdateServiceTest {

  @Test
  void readsGitHubReleaseDocument() {

    String body =
        """
        {
          "tag_name": "v1.4.0",
          "name": "ReportDesk v1.4.0",
          "html_url": "https://github.com/WilliamNexus/ReportDesk/releases/tag/v1.4.0",
          "assets": [
            {
              "name": "ReportDesk-1.4.0.jar",
              "browser_download_url": "https://example.invalid/ReportDesk-1.4.0.jar"
            }
          ]
        }
        """;

    UpdateService.RemoteRelease release = UpdateService.parse(body);

    assertEquals("v1.4.0", release.version());

    // The downloadable asset wins over the human-readable release page.
    assertEquals("https://example.invalid/ReportDesk-1.4.0.jar", release.url());
  }

  @Test
  void fallsBackToTheReleasePageWhenThereIsNoAsset() {

    String body =
        """
        {
          "tag_name": "1.4.0",
          "html_url": "https://example.invalid/releases/1.4.0",
          "assets": []
        }
        """;

    UpdateService.RemoteRelease release = UpdateService.parse(body);

    assertEquals("1.4.0", release.version());

    assertEquals("https://example.invalid/releases/1.4.0", release.url());
  }

  @Test
  void readsGenericVersionDocument() {

    UpdateService.RemoteRelease release =
        UpdateService.parse("{\"version\":\"1.5.0\",\"download\":\"https://example.invalid/dl\"}");

    assertEquals("1.5.0", release.version());

    assertEquals("https://example.invalid/dl", release.url());
  }

  @Test
  void readsPlainTextVersion() {

    assertEquals("1.6.1", UpdateService.parse("1.6.1").version());

    assertEquals("1.6.1", UpdateService.parse("  1.6.1  \n").version());

    assertEquals("1.6.1", UpdateService.parse("\n\n1.6.1\nsecond line\n").version());

    assertNull(UpdateService.parse("1.6.1").url());
  }

  @Test
  void unusableBodiesYieldNoVersionInsteadOfThrowing() {

    assertNull(UpdateService.parse(null).version());

    assertNull(UpdateService.parse("").version());

    assertNull(UpdateService.parse("   ").version());

    assertNull(UpdateService.parse("{").version());

    assertNull(UpdateService.parse("{}").version());

    assertNull(UpdateService.parse("{\"version\":\"\"}").version());

    assertNull(UpdateService.parse("[1, 2, 3]").version());
  }

  @Test
  void failedResultsAlwaysExposeADisplayableUrl() {

    UpdateService.CheckResult failed =
        new UpdateService.CheckResult(
            UpdateService.Status.FAILED, "1.3.0", null, null, "connection timed out");

    assertEquals("-", failed.url());

    assertEquals(false, failed.updateAvailable());

    UpdateService.CheckResult outdated =
        new UpdateService.CheckResult(
            UpdateService.Status.OUTDATED, "1.3.0", "1.4.0", null, "");

    assertEquals(true, outdated.updateAvailable());
  }

  @Test
  void completedCheckNotifiesOnlineAdminsAndJoinPathSharesTheSameMethod() throws Exception {

    // The startup check usually finishes before anybody joins, so notifying only on join would
    // never fire. Guard that complete() broadcasts to online admins and that both entry points
    // funnel through the same de-duplicating notifyAdmin method.
    java.nio.file.Path source =
        java.nio.file.Path.of(
            "src", "main", "java", "com", "reportdesk", "service", "UpdateService.java");
    String text = java.nio.file.Files.readString(source, java.nio.charset.StandardCharsets.UTF_8);

    String complete = body(text, "void complete(");
    org.junit.jupiter.api.Assertions.assertTrue(
        complete.contains("notifyOnlineAdmins(outcome)"),
        "complete() must notify admins who are already online when a check finishes");

    String online = body(text, "void notifyOnlineAdmins(");
    org.junit.jupiter.api.Assertions.assertTrue(
        online.contains("Bukkit.getOnlinePlayers()"),
        "the post-check notification must iterate online players");
    org.junit.jupiter.api.Assertions.assertTrue(
        online.contains("mainTask("),
        "the post-check notification must hop onto the main thread for Bukkit calls");
    org.junit.jupiter.api.Assertions.assertTrue(
        online.contains("notifyAdmin("), "the broadcast must use the shared notify method");

    String join = body(text, "void notifyOnJoin(");
    org.junit.jupiter.api.Assertions.assertTrue(
        join.contains("notifyAdmin("), "the join path must use the same de-duplicating method");
  }

  /** Returns the source of a method body located by its full signature prefix. */
  private static String body(String source, String signature) {
    int nameAt = source.indexOf(signature);
    org.junit.jupiter.api.Assertions.assertTrue(nameAt >= 0, "method not found: " + signature);

    int open = source.indexOf('{', nameAt);
    org.junit.jupiter.api.Assertions.assertTrue(open >= 0, "no body for " + signature);

    int depth = 0;
    boolean inString = false;
    boolean escaped = false;
    for (int i = open; i < source.length(); i++) {
      char c = source.charAt(i);
      if (escaped) {
        escaped = false;
      } else if (inString) {
        if (c == '\\') escaped = true;
        else if (c == '"') inString = false;
      } else if (c == '"') {
        inString = true;
      } else if (c == '{') {
        depth++;
      } else if (c == '}') {
        depth--;
        if (depth == 0) return source.substring(open, i + 1);
      }
    }
    return source.substring(open);
  }
}
