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
package net.raphimc.viabedrock.protocol.types.position;

import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

public class BlockPositionType extends Type<BlockPosition> {

    public BlockPositionType() {
        super("BlockPosition", BlockPosition.class);
    }

    @Override
    public BlockPosition read(final ByteBuf buffer) {
        final int x = BedrockTypes.VAR_INT.readPrimitive(buffer);
        final int y = BedrockTypes.VAR_INT.readPrimitive(buffer);
        final int z = BedrockTypes.VAR_INT.readPrimitive(buffer);

        return new BlockPosition(x, y, z);
    }

    @Override
    public void write(final ByteBuf buffer, final BlockPosition value) {
        BedrockTypes.VAR_INT.writePrimitive(buffer, value.x());
        BedrockTypes.VAR_INT.writePrimitive(buffer, value.y());
        BedrockTypes.VAR_INT.writePrimitive(buffer, value.z());
    }

}
