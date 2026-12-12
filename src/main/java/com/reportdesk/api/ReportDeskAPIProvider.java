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

/**
 * Static lookup for the ReportDesk API, mirroring the pattern used by Vault, Geyser and others.
 *
 * <p>Resolution order: Bukkit {@code ServicesManager} registration first (preferred; avoids any
 * direct dependency on the plugin implementation class), then a reflective fallback to the
 * enabled {@code ReportDeskPlugin} instance. When ReportDesk is not installed, not enabled, or the
 * Bukkit server is unavailable (unit tests), {@link #get()} simply returns {@link java.util.Optional#empty()}.
 */
public final class ReportDeskAPIProvider {

  private ReportDeskAPIProvider() {}

  /** Returns the live API, or an empty optional when ReportDesk is unavailable. */
  public static java.util.Optional<ReportDeskAPI> get() {
    try {
      org.bukkit.plugin.RegisteredServiceProvider<ReportDeskAPI> registration =
          org.bukkit.Bukkit.getServicesManager().getRegistration(ReportDeskAPI.class);
      if (registration != null && registration.getProvider() != null) {
        return java.util.Optional.of(registration.getProvider());
      }
    } catch (Throwable ignored) {
      // No server (unit tests) or a non-Bukkit environment: try the fallback below.
    }

    try {
      Class<?> pluginClass = Class.forName("com.reportdesk.ReportDeskPlugin");
      Object candidate =
          org.bukkit.plugin.java.JavaPlugin.getPlugin(
              pluginClass.asSubclass(org.bukkit.plugin.java.JavaPlugin.class));
      if (candidate instanceof ReportDeskAPI api) {
        return java.util.Optional.of(api);
      }
      if (candidate != null) {
        java.lang.reflect.Method method = candidate.getClass().getMethod("api");
        Object api = method.invoke(candidate);
        if (api instanceof ReportDeskAPI typed) {
          return java.util.Optional.of(typed);
        }
      }
    } catch (Throwable ignored) {
      // ReportDesk is absent or disabled.
    }

    return java.util.Optional.empty();
  }

  /** Returns the live API, throwing {@link IllegalStateException} when ReportDesk is unavailable. */
  public static ReportDeskAPI getOrThrow() {
    return get()
        .orElseThrow(
            () -> new IllegalStateException("ReportDesk is not installed or not enabled"));
  }
}
