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

public enum ComplexInventoryTransaction_Type {

    /**
     * Sent for container UI operations depending on if ItemStackNetManager is enabled
     */
    NormalTransaction(0),
    /**
     * Sent from server to client to reject a transaction
     */
    InventoryMismatch(1),
    /**
     * Sent for a player performing right click style item use. See the contained ItemUseInventoryTransaction::ActionType for the expected use case.
     */
    ItemUseTransaction(2),
    /**
     * Sent for a player right clicking on an entity or attacking them. See ItemUseInventoryTransaction::ActionType for which it is.
     */
    ItemUseOnEntityTransaction(3),
    /**
     * Sent when releasing right click on a chargeable item like a bow or finishing charging like a crossbow. This is different than canceling item use early which would be in Player Auth Input.<br>
     * See ItemReleaseInventoryTransaction::ActionType for which it is.
     */
    ItemReleaseTransaction(4);

    private static final Int2ObjectMap<ComplexInventoryTransaction_Type> BY_VALUE = new Int2ObjectOpenHashMap<>();

    private final int value;

    static {
        for (ComplexInventoryTransaction_Type value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static ComplexInventoryTransaction_Type getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static ComplexInventoryTransaction_Type getByValue(final int value, final ComplexInventoryTransaction_Type fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static ComplexInventoryTransaction_Type getByName(final String name) {
        for (ComplexInventoryTransaction_Type value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static ComplexInventoryTransaction_Type getByName(final String name, final ComplexInventoryTransaction_Type fallback) {
        for (ComplexInventoryTransaction_Type value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    ComplexInventoryTransaction_Type(final ComplexInventoryTransaction_Type value) {
        this(value.value);
    }

    ComplexInventoryTransaction_Type(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
