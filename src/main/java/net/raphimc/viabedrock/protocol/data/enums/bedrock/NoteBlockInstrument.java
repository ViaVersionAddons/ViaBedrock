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

// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum NoteBlockInstrument {

    Harp(0),
    BassDrum(1),
    Snare(2),
    Hat(3),
    Bass(4),
    Flute(5),
    Bell(6),
    Guitar(7),
    Chime(8),
    Xylophone(9),
    IronXylophone(10),
    CowBell(11),
    Didgeridoo(12),
    Bit(13),
    Banjo(14),
    Pling(15),
    Trumpet(16),
    TrumpetExposed(17),
    TrumpetWeathered(18),
    TrumpetOxidized(19),
    Zombie(20),
    Skeleton(21),
    Creeper(22),
    Dragon(23),
    WitherSkeleton(24),
    Piglin(25);

    private static final Int2ObjectMap<NoteBlockInstrument> BY_VALUE = new Int2ObjectOpenHashMap<>();

    private final int value;

    static {
        for (NoteBlockInstrument value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static NoteBlockInstrument getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static NoteBlockInstrument getByValue(final int value, final NoteBlockInstrument fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static NoteBlockInstrument getByName(final String name) {
        for (NoteBlockInstrument value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static NoteBlockInstrument getByName(final String name, final NoteBlockInstrument fallback) {
        for (NoteBlockInstrument value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    NoteBlockInstrument(final NoteBlockInstrument value) {
        this(value.value);
    }

    NoteBlockInstrument(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
