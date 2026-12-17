/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.viaversion.api.type.Types;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.api.model.PrimitiveShape;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.storage.PrimitiveShapeTracker;

public final class PrimitiveShapePackets {

    private PrimitiveShapePackets() {
    }

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientbound(ClientboundBedrockPackets.PRIMITIVE_SHAPES, null, wrapper -> {
            wrapper.cancel();
            final var input = Unpooled.wrappedBuffer(wrapper.read(Types.REMAINING_BYTES));
            try {
                wrapper.user().get(PrimitiveShapeTracker.class).apply(PrimitiveShape.readList(input));
            } finally {
                input.release();
            }
        });
    }

}
