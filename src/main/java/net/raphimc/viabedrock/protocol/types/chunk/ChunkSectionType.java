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

import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSection;

public class ChunkSectionType extends Type<BedrockChunkSection> {

    private final Type<BedrockChunkSection> v0 = new ChunkSectionV0Type();
    private final Type<BedrockChunkSection> v1 = new ChunkSectionV1Type();
    private final Type<BedrockChunkSection> v8 = new ChunkSectionV8Type();
    private final Type<BedrockChunkSection> v9 = new ChunkSectionV9Type();

    public ChunkSectionType() {
        super(BedrockChunkSection.class);
    }

    @Override
    public BedrockChunkSection read(final ByteBuf buffer) {
        final byte version = buffer.readByte(); // version

        return switch (version) {
            case 0, 2, 3, 4, 5, 6, 7 -> this.v0.read(buffer);
            case 1 -> this.v1.read(buffer);
            case 8 -> this.v8.read(buffer);
            case 9 -> this.v9.read(buffer);
            default -> throw new UnsupportedOperationException("Unknown chunk section version: " + version);
        };
    }

    @Override
    public void write(final ByteBuf buffer, final BedrockChunkSection value) {
        throw new UnsupportedOperationException("Cannot serialize ChunkSectionType");
    }

}
