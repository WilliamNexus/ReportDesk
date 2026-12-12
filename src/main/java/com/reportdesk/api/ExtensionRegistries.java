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

import com.reportdesk.service.ExtensionRegistry;

/**
 * Explicit, Vault-style registries for third-party extensions. Register in your plugin's
 * {@code onEnable} and unregister in {@code onDisable}. Registration is keyed by the provider's
 * {@code id()}; duplicate ids are ignored. A throwing provider is logged and skipped by the
 * registry, so it cannot break ReportDesk or other providers.
 */
public interface ExtensionRegistries {

  ExtensionRegistry<NotificationChannel> notificationChannels();

  ExtensionRegistry<PunishmentChannel> punishmentChannels();

  ExtensionRegistry<SubmitInterceptor> submitInterceptors();

  ExtensionRegistry<CategoryProvider> categoryProviders();

  ExtensionRegistry<EvidenceProvider> evidenceProviders();

  ExtensionRegistry<VerdictAdvisor> verdictAdvisors();
}
