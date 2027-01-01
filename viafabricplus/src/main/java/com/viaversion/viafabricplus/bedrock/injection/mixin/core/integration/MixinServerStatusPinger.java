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
package com.viaversion.viafabricplus.bedrock.injection.mixin.core.integration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.viaversion.viafabricplus.ViaFabricPlus;
import com.viaversion.viafabricplus.bedrock.ViaFabricPlusBedrock;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.NetherNetAddressParser;
import com.viaversion.viafabricplus.injection.access.core.IServerData;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

@Mixin(ServerStatusPinger.class)
public abstract class MixinServerStatusPinger {

    @Unique
    private static final HttpClient NETHERNET_HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Inject(method = "pingServer", at = @At("HEAD"), cancellable = true)
    private void pingNetherNet(final ServerData data, final Runnable onPersistentDataChange, final Runnable onPongResponse,
                               final EventLoopGroupHolder eventLoopGroupHolder, final CallbackInfo ci) {
        final IServerData mixinServerData = (IServerData) data;
        // Mirrors how ViaFabricPlus picks the version of the ping connection
        final ProtocolVersion version = mixinServerData.viaFabricPlus$forcedVersion() != null && !mixinServerData.viaFabricPlus$passedDirectConnectScreen()
            ? mixinServerData.viaFabricPlus$forcedVersion()
            : ViaFabricPlus.api().targetVersion();
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(version)) {
            return;
        }
        ci.cancel();
        data.playerList = List.of();
        if (NetherNetAddressParser.parse(data.ip) != null) {
            data.motd = Component.translatable("bedrock_nethernet.viafabricplus.status_unavailable");
            data.status = Component.empty();
            data.setState(ServerData.State.SUCCESSFUL);
            onPongResponse.run();
            return;
        }

        final ServerAddress address = ServerAddress.parseString(ViaFabricPlusBedrock.impl().settings().replaceDefaultPort(data.ip, version));
        data.motd = Component.translatable("multiplayer.status.pinging");
        data.setState(ServerData.State.PINGING);
        final long start = System.nanoTime();
        final URI uri;
        try {
            uri = new URI("http", null, address.getHost(), address.getPort(), "/v1/join", null, null);
        } catch (final Exception _) {
            data.setState(ServerData.State.UNREACHABLE);
            return;
        }
        final HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build();
        NETHERNET_HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
            .whenCompleteAsync((response, error) -> {
                if (error != null || response.statusCode() / 100 != 2) {
                    data.motd = Component.translatable("multiplayer.status.cannot_connect");
                    data.status = Component.empty();
                    data.setState(ServerData.State.UNREACHABLE);
                    onPongResponse.run();
                    return;
                }
                try {
                    final JsonObject info = JsonParser.parseString(response.body()).getAsJsonObject();
                    final int protocol = info.get("protocol").getAsInt();
                    final int players = info.get("players").getAsInt();
                    final int maxPlayers = info.get("maxPlayers").getAsInt();
                    data.motd = Component.literal(info.get("name").getAsString());
                    data.version = Component.literal(info.get("version").getAsString());
                    data.protocol = BedrockProtocolVersion.BEDROCK_LATEST.getVersion();
                    data.players = new ServerStatus.Players(maxPlayers, players, List.of());
                    data.status = ServerStatusPinger.formatPlayerCount(players, maxPlayers);
                    data.ping = (System.nanoTime() - start) / 1_000_000L;
                    data.setState(protocol == ProtocolConstants.BEDROCK_PROTOCOL_VERSION
                        ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE);
                } catch (final Exception _) {
                    data.motd = Component.translatable("multiplayer.status.cannot_connect");
                    data.status = Component.empty();
                    data.setState(ServerData.State.UNREACHABLE);
                }
                onPongResponse.run();
            }, Minecraft.getInstance());
    }

}
