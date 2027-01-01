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
package net.raphimc.viabedrock.protocol.rewriter;

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.type.Type;
import net.raphimc.viabedrock.protocol.model.inventory.BedrockInventoryTransaction;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.types.array.ArrayType;
import net.raphimc.viabedrock.protocol.types.inventory.InventoryActionDataType;
import net.raphimc.viabedrock.protocol.types.inventory.InventoryTransactionPacketType;

public class InventoryTransactionRewriter extends StoredObject {

    private final Type<BedrockInventoryTransaction> inventoryTransactionType;
    private final Type<InventoryActionData[]> inventoryActionDataType;

    public InventoryTransactionRewriter(final UserConnection user) {
        super(user);

        this.inventoryActionDataType = new ArrayType<>(new InventoryActionDataType(user), BedrockTypes.UNSIGNED_VAR_INT);
        this.inventoryTransactionType = new InventoryTransactionPacketType(user, this.inventoryActionDataType);
    }

    public Type<BedrockInventoryTransaction> getInventoryTransactionType() {
        return this.inventoryTransactionType;
    }

    public Type<InventoryActionData[]> getInventoryActionDataType() {
        return this.inventoryActionDataType;
    }

}
