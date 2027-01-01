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
package com.viaversion.viafabricplus.bedrock.features.global;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import io.netty.channel.Channel;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InteractPacketPayload_Action;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.PlayerAuthInputData;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import org.jspecify.annotations.Nullable;

public final class BedrockPlayerInput {

    private BedrockPlayerInput() {
    }

    public static void openInventory(final @Nullable UserConnection connection) {
        final ClientPlayerEntity player = clientPlayer(connection);
        if (player == null) {
            return;
        }

        final PacketWrapper interact = PacketWrapper.create(ServerboundBedrockPackets.INTERACT, connection);
        interact.write(Types.UNSIGNED_BYTE, (short) InteractPacketPayload_Action.OpenInventory.getValue()); // action
        interact.write(BedrockTypes.UNSIGNED_VAR_LONG, player.runtimeId()); // target entity runtime id
        interact.write(BedrockTypes.OPTIONAL_POSITION_3F, null); // position
        interact.sendToServer(BedrockProtocol.class);
    }

    public static void setSwimming(final @Nullable UserConnection connection, final boolean swimming) {
        final ClientPlayerEntity player = clientPlayer(connection);
        if (player != null) {
            player.addAuthInputData(swimming ? PlayerAuthInputData.StartSwimming : PlayerAuthInputData.StopSwimming);
        }
    }

    private static @Nullable ClientPlayerEntity clientPlayer(final @Nullable UserConnection connection) {
        // A reconnect can expose a connection before the new player has spawned.
        if (connection == null || connection.isPendingDisconnect()) {
            return null;
        }
        final Channel channel = connection.getChannel();
        if (channel == null || !channel.isActive()) {
            return null;
        }
        final EntityTracker tracker = connection.get(EntityTracker.class);
        return tracker == null ? null : tracker.getClientPlayer();
    }

}
