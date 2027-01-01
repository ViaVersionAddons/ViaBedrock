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

public enum SerializedAbilitiesData_SerializedAbilitiesLayer {

    CustomCache(0),
    Base(1),
    Spectator(2),
    Commands(3),
    Editor(4),
    LoadingScreen(5);

    private static final Int2ObjectMap<SerializedAbilitiesData_SerializedAbilitiesLayer> BY_VALUE = new Int2ObjectOpenHashMap<>();

    private final int value;

    static {
        for (SerializedAbilitiesData_SerializedAbilitiesLayer value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static SerializedAbilitiesData_SerializedAbilitiesLayer getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static SerializedAbilitiesData_SerializedAbilitiesLayer getByValue(final int value, final SerializedAbilitiesData_SerializedAbilitiesLayer fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static SerializedAbilitiesData_SerializedAbilitiesLayer getByName(final String name) {
        for (SerializedAbilitiesData_SerializedAbilitiesLayer value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static SerializedAbilitiesData_SerializedAbilitiesLayer getByName(final String name, final SerializedAbilitiesData_SerializedAbilitiesLayer fallback) {
        for (SerializedAbilitiesData_SerializedAbilitiesLayer value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    SerializedAbilitiesData_SerializedAbilitiesLayer(final SerializedAbilitiesData_SerializedAbilitiesLayer value) {
        this(value.value);
    }

    SerializedAbilitiesData_SerializedAbilitiesLayer(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
