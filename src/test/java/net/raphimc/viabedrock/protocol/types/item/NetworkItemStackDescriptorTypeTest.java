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
package net.raphimc.viabedrock.protocol.types.item;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class NetworkItemStackDescriptorTypeTest {

    @Test
    void markerOnlyDataDoesNotConsumeTheNextItem() {
        final NetworkItemStackDescriptorType codec = new NetworkItemStackDescriptorType(9, new Int2ObjectOpenHashMap<>(), false);
        final ByteBuf packet = Unpooled.buffer();
        try {
            packet.writeShortLE(9).writeShortLE(1).writeByte(0).writeBoolean(false).writeByte(0);
            packet.writeByte(2).writeShortLE(0);
            codec.write(packet, new BedrockItem(5));
            assertEquals(new BedrockItem(9), codec.read(packet));
            assertEquals(5, codec.read(packet).identifier());
            assertFalse(packet.isReadable());
        } finally {
            packet.release();
        }
    }

    @Test
    void untaggedShieldKeepsRestrictionsAndBlockingTicks() {
        final NetworkItemStackDescriptorType codec = new NetworkItemStackDescriptorType(9, new Int2ObjectOpenHashMap<>(), false);
        final BedrockItem shield = new BedrockItem(9, (short) 0, (byte) 1, null, new String[]{"oak_log"}, new String[]{"stone"}, 37, 0, null);
        final ByteBuf packet = Unpooled.buffer();
        try {
            codec.write(packet, shield);
            codec.write(packet, new BedrockItem(5));
            final BedrockItem read = codec.read(packet);
            assertArrayEquals(shield.canPlace(), read.canPlace());
            assertArrayEquals(shield.canBreak(), read.canBreak());
            assertEquals(37L, read.blockingTicks());
            assertEquals(5, codec.read(packet).identifier());
            assertFalse(packet.isReadable());
        } finally {
            packet.release();
        }
    }

}
