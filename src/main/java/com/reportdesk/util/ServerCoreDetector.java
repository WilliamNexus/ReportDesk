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

import org.bukkit.Bukkit;

/**
 * Detects which plugin server core is currently running, so the startup log can report it and
 * core-specific behavior can be gated without any compile-time dependency on a specific core.
 *
 * <p>ReportDesk is a Bukkit/Spigot plugin that ships one jar and runs on every core in the
 * Paper lineage: plain Spigot, Paper, Purpur, Folia and Leaves. The only core that changes the
 * <i>loading</i> behavior of a jar is the Paper fork family (all of them read
 * {@code paper-plugin.yml} / {@code plugin.yml}; the optional {@code leaves-plugin.json}
 * descriptor is out of scope here). What a server <i>core</i> matters most for at runtime is the
 * threading model, and only Folia differs (region-threaded). Folia is already handled by
 * {@link TaskScheduler} through the {@code getRegionScheduler} reflection surface, so this
 * detector simply classifies the core and is used for reporting; it is never a gating
 * requirement for any feature.
 *
 * <p>All probing is done purely reflectively ({@link Class#forName(String)} and a method
 * lookup on the live server) so the project keeps targeting the plain Spigot API. Every probe is
 * individually guarded with {@code try/catch(Throwable)}; a single failure only makes that probe
 * false and can never prevent the plugin from starting.
 */
public final class ServerCoreDetector {

  /** The recognized server cores. {@code PAPER} also stands in for any undetected Paper fork. */
  public enum Core {

    /** Plain Spigot / CraftBukkit (no Paper-family marker present). */
    SPIGOT,

    /** Plain Paper, or a Paper fork that could not be narrowed down further. */
    PAPER,

    /** Purpur (best-effort; falls back to {@link #PAPER} when its marker is absent). */
    PURPUR,

    /** Folia: region-threaded fork; drives the region-aware scheduler paths. */
    FOLIA,

    /** Leaves: Paper fork that restores vanilla mechanics (distinctive Feature API). */
    LEAVES,

    /** No known marker matched (e.g. running headless in a unit test). */
    UNKNOWN
  }

  // -------------------------------------------------------------------
  // Distinctive marker classes / methods (present only on that core).
  // Probing a class that is absent simply returns false; these are
  // chosen to be true only on the intended core and safe to forName().
  // -------------------------------------------------------------------

  /** Present only on Leaves: the Feature API singleton returned by {@code Server.getFeatureManager}. */
  private static final String LEAVES_MARKER = "org.leavesmc.leaves.plugin.ServerFeatureManager";

  /** Present only on Folia: the global region scheduler. */
  private static final String FOLIA_MARKER =
      "io.papermc.paper.threadedregions.scheduler.FoliaGlobalRegionScheduler";

  /** Best-effort Purpur marker; a miss is intentionally non-fatal (falls back to PAPER). */
  private static final String PURPUR_MARKER = "dev.jomur.purpur.PurpurServer";

  /** Present on every Paper-family core (Paper, Purpur, Folia, Leaves). */
  private static final String PAPER_MARKER = "io.papermc.paper.configuration.PaperConfig";

  /** Present on every Bukkit/Spigot implementation (plain Spigot floor marker). */
  private static final String SPIGOT_MARKER = "org.bukkit.craftbukkit.CraftServer";

  private ServerCoreDetector() {}

  /**
   * Pure classification from individual probe results. Fully unit-testable without a live
   * server: it just applies a fixed precedence over the boolean markers.
   *
   * <p>Precedence is most-specific-first so a fork is reported as itself, not as its parent:
   * {@code LEAVES > FOLIA > PURPUR > PAPER > SPIGOT > UNKNOWN}. Because Leaves and Folia are
   * Paper forks, their markers are checked before the generic Paper marker; Purpur and plain
   * Paper share the Paper marker, so Purpur is distinguished only when its own marker is
   * present, otherwise it is honestly reported as {@code PAPER} (their loading and threading
   * semantics are identical).
   */
  public static Core classify(
      boolean leaves, boolean folia, boolean purpur, boolean paper, boolean spigot) {

    if (leaves) {

      return Core.LEAVES;
    }

    if (folia) {

      return Core.FOLIA;
    }

    if (purpur) {

      return Core.PURPUR;
    }

    if (paper) {

      return Core.PAPER;
    }

    if (spigot) {

      return Core.SPIGOT;
    }

    return Core.UNKNOWN;
  }

  /**
   * Detects the running core. In a real server this inspects the live classpath and the live
   * server instance; when run headless (unit tests) every probe is absent and it returns
   * {@link Core#UNKNOWN}. Never throws.
   */
  public static Core detect() {

    boolean leaves = classExists(LEAVES_MARKER);

    boolean folia = hasRegionScheduler() || classExists(FOLIA_MARKER);

    boolean purpur = classExists(PURPUR_MARKER);

    boolean paper = classExists(PAPER_MARKER);

    boolean spigot = classExists(SPIGOT_MARKER);

    return classify(leaves, folia, purpur, paper, spigot);
  }

  /** Whether the given class is loadable on the running classpath. False on any failure. */
  public static boolean classExists(String fullyQualifiedName) {

    try {

      Class.forName(fullyQualifiedName);

      return true;
    } catch (Throwable ignored) {

      return false;
    }
  }

  /**
   * Folia exposes a region scheduler via {@code Server#getRegionScheduler()} (mirrors
   * {@link TaskScheduler}). The method is probed reflectively; its absence means the server is
   * not Folia.
   */
  public static boolean hasRegionScheduler() {

    try {

      Object server = Bukkit.getServer();

      if (server == null) {

        return false;
      }

      server.getClass().getMethod("getRegionScheduler");

      return true;
    } catch (Throwable ignored) {

      return false;
    }
  }

  /**
   * A human-friendly label for logging. Returns the core name in a stable, lowercase-friendly
   * form; {@code UNKNOWN} is rendered explicitly so a missing marker is never silent.
   */
  public static String label(Core core) {

    if (core == null) {

      return "unknown";
    }

    return switch (core) {
      case SPIGOT -> "Spigot";
      case PAPER -> "Paper (or Paper-family fork)";
      case PURPUR -> "Purpur";
      case FOLIA -> "Folia";
      case LEAVES -> "Leaves";
      case UNKNOWN -> "unknown";
    };
  }
}
