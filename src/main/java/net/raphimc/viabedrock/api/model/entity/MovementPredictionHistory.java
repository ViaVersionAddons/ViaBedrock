/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2027 RK_01/RaphiMC and contributors
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.api.model.entity;

import net.raphimc.viabedrock.protocol.model.Position3f;

import java.util.NavigableMap;
import java.util.TreeMap;

final class MovementPredictionHistory {

    private static final int MAX_REWIND_TICKS = 256;
    private static final float POSITION_EPSILON = 0.001F;

    private final NavigableMap<Long, Position3f> wallPositions = new TreeMap<>();
    private long minimumCorrectionTick;

    void record(final long tick, final Position3f position, final int rewindTicks) {
        this.wallPositions.headMap(tick - Math.min(rewindTicks, MAX_REWIND_TICKS), false).clear();
        this.wallPositions.put(tick, position);
    }

    void reset(final long tick) {
        this.wallPositions.clear();
        this.minimumCorrectionTick = tick + 1;
    }

    boolean acceptCorrection(final long tick) {
        if (tick < this.minimumCorrectionTick) {
            return false;
        }

        this.minimumCorrectionTick = tick;
        return true;
    }

    BlockedAxis blockedAxis(final long tick, final long currentTick, final Position3f current, final Position3f corrected, final Position3f velocity) {
        final Position3f predicted = this.wallPositions.get(tick);
        if (predicted == null || currentTick - tick > MAX_REWIND_TICKS || Math.abs(corrected.y() - predicted.y()) > POSITION_EPSILON
                || Math.abs(corrected.y() - current.y()) > POSITION_EPSILON) {
            return BlockedAxis.NONE;
        }

        // The collision flag does not name an axis. Bedrock's velocity tells us which axis it stopped.
        final boolean correctedX = Math.abs(corrected.x() - predicted.x()) > POSITION_EPSILON;
        final boolean correctedZ = Math.abs(corrected.z() - predicted.z()) > POSITION_EPSILON;
        if (correctedX && !correctedZ && Math.abs(velocity.x()) <= POSITION_EPSILON && Math.abs(velocity.z()) > POSITION_EPSILON) {
            return BlockedAxis.X;
        }
        if (correctedZ && !correctedX && Math.abs(velocity.z()) <= POSITION_EPSILON && Math.abs(velocity.x()) > POSITION_EPSILON) {
            return BlockedAxis.Z;
        }
        return BlockedAxis.NONE;
    }

    enum BlockedAxis {
        NONE, X, Z
    }

}
