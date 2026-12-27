/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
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
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.protocol.model.inventory;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InventorySourceFlags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InventorySourceType;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.types.item.NetworkItemStackDescriptorType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class InventoryActionDataTest {

    private static final InventorySource INVENTORY = new InventorySource(InventorySourceType.Container_Inventory, 0, InventorySourceFlags.No_Flag);

    @Test
    void queuedStacksKeepTheValuesThePlayerMoved() {
        final CompoundTag tag = new CompoundTag();
        tag.putString("label", "original");
        final BedrockItem item = new BedrockItem(7, (short) 2, (byte) 4, tag, new String[]{"dirt"}, new String[]{"stone"}, 0, 0, 15);
        final BedrockItem after = item.copy();
        after.setAmount(3);
        final InventoryActionData action = new InventoryActionData(INVENTORY, 12, item, after);

        item.setAmount(64);
        item.tag().putString("label", "replacement");
        item.canPlace()[0] = "clay";
        after.setAmount(0);
        after.canBreak()[0] = "clay";
        after.setNetId(19);

        final NetworkItemStackDescriptorType codec = new NetworkItemStackDescriptorType(9, new Int2ObjectOpenHashMap<>(), true);
        final ByteBuf packet = Unpooled.buffer();
        try {
            codec.write(packet, action.fromItem());
            codec.write(packet, action.toItem());
            final BedrockItem from = codec.read(packet);
            final BedrockItem to = codec.read(packet);
            assertEquals(4, from.amount());
            assertEquals("original", from.tag().getString("label"));
            assertEquals("dirt", from.canPlace()[0]);
            assertEquals(3, to.amount());
            assertEquals("stone", to.canBreak()[0]);
            assertEquals(15, to.netId());
            assertFalse(packet.isReadable());
        } finally {
            packet.release();
        }
    }

    @Test
    void snapshotsRemainIndependentWhenBothSlotsShareOneStack() {
        final BedrockItem item = new BedrockItem(7);
        final InventoryActionData action = new InventoryActionData(INVENTORY, 0, item, item);
        action.fromItem().setAmount(0);
        assertEquals(1, action.toItem().amount());
        assertEquals(1, item.amount());
    }

}
