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
package net.raphimc.viabedrock.protocol.types.chunk;

import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.api.minecraft.chunks.ChunkSection;
import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.libs.fastutil.ints.IntArrayList;
import com.viaversion.viaversion.libs.fastutil.ints.IntList;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.api.chunk.bitarray.BitArray;
import net.raphimc.viabedrock.api.chunk.bitarray.BitArrayVersion;
import net.raphimc.viabedrock.api.chunk.bitarray.SingletonBitArray;
import net.raphimc.viabedrock.api.chunk.datapalette.BedrockDataPalette;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;

public class DataPaletteType extends Type<BedrockDataPalette> {

    private final boolean allowPersistentIds;

    public DataPaletteType(final boolean allowPersistentIds) {
        super(BedrockDataPalette.class);

        // Bedrock client reads runtime ids regardless of the header flag if allowPersistentIds is false
        this.allowPersistentIds = allowPersistentIds;
    }

    @Override
    public BedrockDataPalette read(final ByteBuf buffer) {
        final short header = buffer.readUnsignedByte();
        final int bitArrayVersion = header >> 1;
        final boolean isRuntime = (header & 1) != 0 || !this.allowPersistentIds;

        if (bitArrayVersion == 127) { // 127 = Same values as previous palette
            return null;
        }

        final BitArray bitArray = BitArrayVersion.get(bitArrayVersion, true).createArray(ChunkSection.SIZE);

        if (!(bitArray instanceof SingletonBitArray)) {
            for (int i = 0; i < bitArray.getWords().length; i++) {
                bitArray.getWords()[i] = buffer.readIntLE();
            }
        }

        final int size = bitArray instanceof SingletonBitArray ? 1 : BedrockTypes.VAR_INT.readPrimitive(buffer);

        if (isRuntime) {
            final IntList palette = new IntArrayList(size);
            for (int i = 0; i < size; i++) {
                palette.add(BedrockTypes.VAR_INT.readPrimitive(buffer));
            }
            return new BedrockDataPalette(palette, bitArray);
        } else {
            final List<Tag> palette = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                palette.add(BedrockTypes.NETWORK_TAG.read(buffer));
            }
            return new BedrockDataPalette(palette, bitArray);
        }
    }

    @Override
    public void write(final ByteBuf buffer, final BedrockDataPalette value) {
        if (value == null) {
            buffer.writeByte(127 << 1);
            return;
        }

        final BitArray bitArray = value.getBitArray();
        final BitArrayVersion version = bitArray.getVersion();
        final boolean isRuntime = !value.usesPersistentIds() || !this.allowPersistentIds;
        buffer.writeByte((version.getBits() << 1) | (isRuntime ? 1 : 0));

        if (!(bitArray instanceof SingletonBitArray)) {
            for (int i = 0; i < bitArray.getWords().length; i++) {
                buffer.writeIntLE(bitArray.getWords()[i]);
            }
        }

        if (!(bitArray instanceof SingletonBitArray)) {
            BedrockTypes.VAR_INT.writePrimitive(buffer, value.size());
        } else if (value.size() != 1) {
            throw new IllegalStateException("Singleton bit array only supports one palette entry!");
        }

        if (isRuntime) {
            for (int i = 0; i < value.size(); i++) {
                BedrockTypes.VAR_INT.writePrimitive(buffer, value.idByIndex(i));
            }
        } else {
            for (int i = 0; i < value.size(); i++) {
                BedrockTypes.NETWORK_TAG.write(buffer, value.getPersistentPalette().get(i));
            }
        }
    }

}
