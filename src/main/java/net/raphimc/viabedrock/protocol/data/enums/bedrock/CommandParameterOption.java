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
package net.raphimc.viabedrock.protocol.data.enums.bedrock;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum CommandParameterOption {

    None(0),
    EnumAutocompleteExpansion(0x01),
    HasSemanticConstraint(0x02),
    EnumAsChainedCommand(0x04);

    private static final Int2ObjectMap<CommandParameterOption> BY_VALUE = new Int2ObjectOpenHashMap<>();

    private final int value;

    static {
        for (CommandParameterOption value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static CommandParameterOption getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static CommandParameterOption getByValue(final int value, final CommandParameterOption fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static CommandParameterOption getByName(final String name) {
        for (CommandParameterOption value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static CommandParameterOption getByName(final String name, final CommandParameterOption fallback) {
        for (CommandParameterOption value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    CommandParameterOption(final CommandParameterOption value) {
        this(value.value);
    }

    CommandParameterOption(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
