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

import com.viaversion.viaversion.api.type.Types;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageCodec;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.List;
import java.util.logging.Level;

public class PacketCodec extends ByteToMessageCodec<ByteBuf> {

    public static final String NAME = "viabedrock-packet-codec";

    @Override
    protected void encode(final ChannelHandlerContext ctx, final ByteBuf in, final ByteBuf out) {
        final int packetId = Types.VAR_INT.readPrimitive(in);
        final int header = packetId & 1023;
        BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(out, header);
        out.writeBytes(in);
    }

    @Override
    protected void decode(final ChannelHandlerContext ctx, final ByteBuf in, final List<Object> out) {
        final int header = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(in);
        final int packetId = header & 1023;
        final int senderSubClientId = (header >> 10) & 3;
        if (senderSubClientId != 0) { // Bedrock client drops the packet if sender sub client id is not 0
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Dropping packet with invalid sender sub client id: " + senderSubClientId);
            in.skipBytes(in.readableBytes());
            return;
        }

        final ByteBuf packetBuffer = ctx.alloc().buffer();
        Types.VAR_INT.writePrimitive(packetBuffer, packetId);
        packetBuffer.writeBytes(in);
        out.add(packetBuffer);
    }

}
