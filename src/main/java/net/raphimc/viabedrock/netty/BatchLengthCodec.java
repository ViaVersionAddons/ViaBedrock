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
package net.raphimc.viabedrock.netty;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageCodec;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.List;
import java.util.logging.Level;

public class BatchLengthCodec extends ByteToMessageCodec<ByteBuf> {

    @Override
    protected void encode(final ChannelHandlerContext ctx, final ByteBuf in, final ByteBuf out) {
        BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(out, in.readableBytes());
        out.writeBytes(in);
    }

    @Override
    protected void decode(final ChannelHandlerContext ctx, final ByteBuf in, final List<Object> out) {
        while (in.isReadable()) {
            final int length = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(in);
            if (in.isReadable(length)) {
                out.add(in.readRetainedSlice(length));
            } else { // Bedrock client drops the packet if the length is invalid
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Dropping packet with invalid length: " + length + " (readable bytes: " + in.readableBytes() + ")");
                in.skipBytes(in.readableBytes());
            }
        }
    }

}
