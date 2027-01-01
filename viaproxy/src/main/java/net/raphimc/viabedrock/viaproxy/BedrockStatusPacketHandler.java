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
package net.raphimc.viabedrock.viaproxy;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import net.lenni0451.mcping.MCPing;
import net.lenni0451.mcping.responses.BedrockNethernetPingResponse;
import net.raphimc.netminecraft.packet.Packet;
import net.raphimc.netminecraft.packet.impl.status.C2SStatusPingRequestPacket;
import net.raphimc.netminecraft.packet.impl.status.C2SStatusRequestPacket;
import net.raphimc.netminecraft.packet.impl.status.S2CStatusPongResponsePacket;
import net.raphimc.netminecraft.packet.impl.status.S2CStatusResponsePacket;
import net.raphimc.viabedrock.viaproxy.address.NetherNetAddress;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.proxy.packethandler.StatusPacketHandler;
import net.raphimc.viaproxy.proxy.session.ProxyConnection;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class BedrockStatusPacketHandler extends StatusPacketHandler {

    private final SocketAddress address;
    private boolean requested;
    private boolean responded;
    private Long pingTime;

    BedrockStatusPacketHandler(final ProxyConnection connection, final SocketAddress address) {
        super(connection);
        this.address = address;
    }

    @Override
    public boolean handleC2P(final Packet packet, final List<ChannelFutureListener> listeners) {
        if (packet instanceof C2SStatusRequestPacket && !this.requested) {
            this.requested = true;
            this.requestStatus();
        } else if (packet instanceof C2SStatusPingRequestPacket ping && this.requested && this.pingTime == null) {
            // Some clients send the ping before receiving the status response.
            this.pingTime = ping.startTime;
            if (this.responded) {
                this.send(new S2CStatusPongResponsePacket(this.pingTime));
            }
        } else {
            this.proxyConnection.getC2P().close();
        }
        return false;
    }

    private void requestStatus() {
        if (!(this.address instanceof InetSocketAddress) || this.address instanceof NetherNetAddress) {
            this.respond(null, "§7ViaProxy is running!\n§7Connect to join the configured server");
            return;
        }

        final Channel client = this.proxyConnection.getC2P();
        final int timeout = ViaProxy.getConfig().getBackend().getConnectTimeout();
        final int socketTimeout = Math.max(1, timeout / 2);
        final var ping = MCPing.pingBedrockNethernet()
                .address(this.address)
                .noResolve()
                .timeout(socketTimeout, socketTimeout)
                .getAsync();
        client.closeFuture().addListener(future -> {
            if (!ping.isDone()) {
                ping.cancel(true);
            }
        });
        ping.orTimeout(timeout, TimeUnit.MILLISECONDS).whenCompleteAsync((response, error) -> {
            if (client.isActive()) {
                this.respond(response, error == null ? response.getMotd() : "§cBedrock server ping failed");
            }
        }, client.eventLoop());
    }

    private void respond(final BedrockNethernetPingResponse response, final String description) {
        final JsonObject status = new JsonObject();
        status.addProperty("description", description);
        final JsonObject version = new JsonObject();
        version.addProperty("name", response != null ? response.getVersionName() : "ViaProxy");
        version.addProperty("protocol", this.proxyConnection.getClientVersion().getOriginalVersion());
        status.add("version", version);

        final JsonObject players = new JsonObject();
        players.addProperty("online", response != null ? response.getOnlinePlayers() : 0);
        players.addProperty("max", response != null ? response.getMaxPlayers() : 0);
        if (response != null) {
            final JsonArray sample = new JsonArray();
            final List<String> lines = new ArrayList<>(response.getSample());
            lines.add("Ping: " + response.getPing() + "ms");
            for (final String line : lines) {
                final JsonObject entry = new JsonObject();
                entry.addProperty("id", "00000000-0000-0000-0000-000000000000");
                entry.addProperty("name", line);
                sample.add(entry);
            }
            players.add("sample", sample);
        }
        status.add("players", players);
        this.send(new S2CStatusResponsePacket(status.toString()));
        this.responded = true;
        if (this.pingTime != null) {
            this.send(new S2CStatusPongResponsePacket(this.pingTime));
        }
    }

    private void send(final Packet packet) {
        // Apply ViaProxy's MOTD and favicon overrides and close after flushing the pong.
        final List<ChannelFutureListener> listeners = new ArrayList<>();
        listeners.add(ChannelFutureListener.FIRE_EXCEPTION_ON_FAILURE);
        if (super.handleP2S(packet, listeners)) {
            this.proxyConnection.getC2P().writeAndFlush(packet).addListeners(listeners.toArray(ChannelFutureListener[]::new));
        }
    }

}
