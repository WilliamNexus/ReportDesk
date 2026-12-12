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

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Text of the one-time notice shown when no {@code web-api.accounts} are configured and a random
 * admin password is generated instead.
 *
 * <p>Kept free of Bukkit and IO so the exact wording can be unit-tested; the plugin is responsible
 * for printing the console banner, sending the in-game lines and writing the credentials file off
 * the main thread.
 */
public final class WebBootstrapNotice {

  /** Credentials file written next to config.yml so the password can be recovered after scrollback. */
  public static final String CREDENTIALS_FILE = "web-console-credentials.txt";

  private static final String BANNER =
      "##############################################################################";

  private final String password;

  private WebBootstrapNotice(String password) {
    this.password = password;
  }

  /** Creates a notice only when a generated password exists; {@code null} otherwise. */
  public static WebBootstrapNotice of(String generatedPassword) {
    return generatedPassword == null || generatedPassword.isBlank()
        ? null
        : new WebBootstrapNotice(generatedPassword);
  }

  public String password() {
    return password;
  }

  /** Loud multi-line console banner. Every line is logged at WARNING level. */
  public List<String> consoleLines(String url) {
    return List.of(
        "",
        BANNER,
        "#                    REPORTDESK - ACTION REQUIRED                            #",
        "#                                                                            #",
        "#   No web-api.accounts configured. A TEMPORARY admin account was created.   #",
        "#   Save these credentials NOW - they are regenerated on every restart.      #",
        "#                                                                            #",
        "#     username : admin                                                       #",
        "#     password : " + password,
        "#     console  : " + url,
        "#     file     : plugins/ReportDesk/" + CREDENTIALS_FILE,
        "#                                                                            #",
        "#   Set a SHA-256 hash under web-api.accounts to make the account permanent.  #",
        BANNER,
        "");
  }

  /** In-game reminder delivered to administrators on join, using legacy colour codes. */
  public List<String> playerLines(String url) {
    return List.of(
        "§c§l[ReportDesk] §4§lACTION REQUIRED: web console has no configured account",
        "§eA temporary admin was generated: §fusername §6admin§f, password §6" + password,
        "§eOpen §6" + url + " §eto log in, then set web-api.accounts in config.yml",
        "§7Saved to plugins/ReportDesk/" + CREDENTIALS_FILE + " (regenerated on restart)");
  }

  /** Contents of the credentials file. ASCII-only so it stays readable everywhere. */
  public byte[] credentialsFile(String url) {
    String text =
        "ReportDesk web console - TEMPORARY credentials\r\n"
            + "==============================================\r\n"
            + "No web-api.accounts are configured, so a random admin password was generated.\r\n"
            + "It is regenerated on every restart. Record it now, then add a SHA-256 hash under\r\n"
            + "web-api.accounts in config.yml to make the account permanent.\r\n"
            + "\r\n"
            + "username: admin\r\n"
            + "password: " + password + "\r\n"
            + "console:  " + url + "\r\n"
            + "\r\n";
    return text.getBytes(StandardCharsets.UTF_8);
  }
}
