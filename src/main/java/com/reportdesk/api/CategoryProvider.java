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

import com.reportdesk.core.ReportCategory;
import java.util.Collection;
import java.util.List;

/**
 * SPI for adding report categories from code instead of editing config.yml.
 *
 * <p>Registered categories are merged with the configured ones; a code-provided category with an
 * id already present in config.yml is ignored. Re-registering after a config reload is not needed:
 * the plugin rebuilds its merged registry on every reload.
 *
 * <p>Implementations must be side-effect free and return quickly; the list is read on config load
 * and on reload only, not on every report submission.
 */
public interface CategoryProvider {

  String id();

  default Collection<ReportCategory> categories() {
    return List.of();
  }
}
