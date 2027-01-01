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

package com.reportdesk.core;

/**
 * Optional extra movement fields captured alongside {@link MoveSample} only when
 * {@code evidence.movement.extra-fields.enabled} is on (roadmap R4).
 *
 * <p>Stored in a parallel bounded deque keyed by {@code createdAt}, so the default six-field
 * {@code MoveSample} and its memory footprint stay completely unchanged when the switch is off.
 * Contains no addresses or other player-identifying sensitive data beyond movement geometry.
 */
public record MoveSampleExtra(
    long createdAt, float yaw, float pitch, double velocityX, double velocityY, double velocityZ) {}
