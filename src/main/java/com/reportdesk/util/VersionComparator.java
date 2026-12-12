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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compares plugin version strings the way an update check needs to: tolerant of a leading
 * {@code v}, of different segment counts ({@code 1.3} equals {@code 1.3.0}) and of pre-release
 * suffixes ({@code 1.3.0} is newer than {@code 1.3.0-beta}).
 *
 * <p>This is a pure function set with no dependency on Bukkit, so the whole comparison is unit
 * tested without a server. It is intentionally not a full SemVer implementation: the only
 * questions it must answer are "is the remote build newer than mine" and "which of these two
 * strings is newer", and it must never throw on a malformed tag published by a third party.
 */
public final class VersionComparator {

  private VersionComparator() {}

  /**
   * Compares two version strings.
   *
   * @return a negative number when {@code left} is older, {@code 0} when equal, a positive number
   *     when {@code left} is newer
   */
  public static int compare(String left, String right) {

    Parsed a = parse(left);

    Parsed b = parse(right);

    int shared = Math.min(a.core().size(), b.core().size());

    for (int index = 0; index < shared; index++) {

      int comparison = Integer.compare(a.core().get(index), b.core().get(index));

      if (comparison != 0) {

        return comparison;
      }
    }

    // A missing numeric segment counts as zero: 1.3 == 1.3.0.
    for (int index = shared; index < a.core().size(); index++) {

      if (a.core().get(index) != 0) {

        return 1;
      }
    }

    for (int index = shared; index < b.core().size(); index++) {

      if (b.core().get(index) != 0) {

        return -1;
      }
    }

    return compareQualifiers(a.qualifier(), b.qualifier());
  }

  /** True when {@code candidate} is strictly newer than {@code current}. */
  public static boolean isNewer(String candidate, String current) {

    return compare(candidate, current) > 0;
  }

  /**
   * Pre-release ordering: a build without a qualifier is a release and therefore newer than any
   * qualifier of the same numeric core ({@code 1.3.0} > {@code 1.3.0-rc1}). Two qualifiers are
   * compared token by token, numerically when both sides are numeric.
   */
  private static int compareQualifiers(List<String> left, List<String> right) {

    if (left.isEmpty() && right.isEmpty()) {

      return 0;
    }

    if (left.isEmpty()) {

      return 1;
    }

    if (right.isEmpty()) {

      return -1;
    }

    int shared = Math.min(left.size(), right.size());

    for (int index = 0; index < shared; index++) {

      int comparison = compareQualifierToken(left.get(index), right.get(index));

      if (comparison != 0) {

        return comparison;
      }
    }

    return Integer.compare(left.size(), right.size());
  }

  private static int compareQualifierToken(String left, String right) {

    boolean leftNumeric = isNumeric(left);

    boolean rightNumeric = isNumeric(right);

    if (leftNumeric && rightNumeric) {

      return Long.compare(parseLong(left), parseLong(right));
    }

    // A numeric pre-release token sorts before an alphabetic one (semver: 1.0.0-1 < 1.0.0-alpha).
    if (leftNumeric) {

      return -1;
    }

    if (rightNumeric) {

      return 1;
    }

    return left.compareTo(right);
  }

  /**
   * Splits a tag into its numeric core and its optional pre-release qualifier. Every token after
   * the first non-numeric one belongs to the qualifier, so {@code 1.3.0-beta.2} yields the core
   * {@code [1, 3, 0]} and the qualifier {@code [beta, 2]}.
   */
  static Parsed parse(String version) {

    String cleaned = version == null ? "" : version.trim();

    while (!cleaned.isEmpty() && (cleaned.charAt(0) == 'v' || cleaned.charAt(0) == 'V')) {

      cleaned = cleaned.substring(1).trim();
    }

    if (cleaned.isEmpty()) {

      return new Parsed(List.of(), List.of());
    }

    String[] parts = cleaned.split("[.\\-_+\\s]+");

    List<Integer> core = new ArrayList<>();

    List<String> qualifier = new ArrayList<>();

    boolean inQualifier = false;

    for (String part : parts) {

      if (part.isEmpty()) {

        continue;
      }

      if (!inQualifier && isNumeric(part)) {

        core.add((int) Math.min(Integer.MAX_VALUE, parseLong(part)));

      } else {

        inQualifier = true;

        qualifier.add(part.toLowerCase(Locale.ROOT));
      }
    }

    return new Parsed(List.copyOf(core), List.copyOf(qualifier));
  }

  private static boolean isNumeric(String value) {

    if (value == null || value.isEmpty()) {

      return false;
    }

    for (int index = 0; index < value.length(); index++) {

      if (!Character.isDigit(value.charAt(index))) {

        return false;
      }
    }

    return true;
  }

  private static long parseLong(String value) {

    try {

      return Long.parseLong(value);

    } catch (NumberFormatException exception) {

      return Long.MAX_VALUE;
    }
  }

  /** Numeric core plus pre-release qualifier of one tag. */
  record Parsed(List<Integer> core, List<String> qualifier) {}
}
