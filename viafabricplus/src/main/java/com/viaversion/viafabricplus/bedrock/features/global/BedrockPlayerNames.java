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

import com.mojang.authlib.GameProfile;
import com.viaversion.viafabricplus.ViaFabricPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.PlayerTeam;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;

/**
 * ViaBedrock names each Bedrock player's Java profile with an invisible encoded UUID and puts the
 * visible name in the prefix of that player's vb_ team. Java screens that print the profile name
 * directly would otherwise show a blank name.
 */
public final class BedrockPlayerNames {

    private static final String TEAM_PREFIX = "vb_";

    private BedrockPlayerNames() {
    }

    public static String visibleName(final GameProfile profile) {
        final ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || !ViaFabricPlus.api().targetVersion().equals(BedrockProtocolVersion.BEDROCK_LATEST)) {
            return profile.name();
        }
        return visibleName(connection.getPlayerInfo(profile.id()), profile.name());
    }

    static String visibleName(final PlayerInfo info, final String profileName) {
        final PlayerTeam team = info == null ? null : info.getTeam();
        if (team == null || !team.getName().startsWith(TEAM_PREFIX)) {
            return profileName;
        }
        final String name = team.getPlayerPrefix().getString();
        return name.isEmpty() ? profileName : name;
    }

}
