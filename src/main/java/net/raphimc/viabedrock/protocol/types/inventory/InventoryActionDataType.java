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
package net.raphimc.viabedrock.protocol.types.inventory;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.model.inventory.InventorySource;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.types.InventoryTypes;

public class InventoryActionDataType extends Type<InventoryActionData> {

    private final UserConnection user;

    public InventoryActionDataType(final UserConnection user) {
        super(InventoryActionData.class);

        this.user = user;
    }

    @Override
    public InventoryActionData read(final ByteBuf buffer) {
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);
        if (itemRewriter == null) {
            throw new IllegalStateException("ItemRewriter not found for user " + this.user);
        }
        final InventorySource source = InventoryTypes.INVENTORY_SOURCE.read(buffer);
        final int slot = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
        final BedrockItem fromItem = itemRewriter.newItemType().read(buffer);
        final BedrockItem toItem = itemRewriter.newItemType().read(buffer);

        return new InventoryActionData(source, slot, fromItem, toItem);
    }

    @Override
    public void write(final ByteBuf buffer, final InventoryActionData value) {
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);
        if (itemRewriter == null) {
            throw new IllegalStateException("ItemRewriter not found for user " + this.user);
        }
        InventoryTypes.INVENTORY_SOURCE.write(buffer, value.source());
        BedrockTypes.UNSIGNED_VAR_INT.write(buffer, value.slot());
        itemRewriter.newItemType().write(buffer, value.fromItem());
        itemRewriter.newItemType().write(buffer, value.toItem());
    }

}
