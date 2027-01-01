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

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager;
import net.raphimc.minecraftauth.bedrock.model.MinecraftMultiplayerToken;
import net.raphimc.netminecraft.util.EventLoops;
import net.raphimc.netminecraft.util.TransportType;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.viaproxy.address.NetherNetLanAddress;
import net.raphimc.viabedrock.viaproxy.address.NetherNetXboxAddress;
import net.raphimc.viabedrock.viaproxy.address.NetherNetXboxJsonRpcAddress;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.proxy.session.ProxyConnection;
import net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount;
import net.raphimc.viaproxy.util.logging.Logger;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.*;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;

import java.io.IOException;

public class BedrockProxyConnection extends ProxyConnection {

    public BedrockProxyConnection(final ChannelInitializer<Channel> channelInitializer, final Channel c2p) {
        super(channelInitializer, c2p);
    }

    @Override
    public void initialize(final TransportType transportType, final Bootstrap bootstrap) {
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(this.getServerVersion())) {
            super.initialize(transportType, bootstrap);
            return;
        }

        final BedrockAuthManager auth = this.getUserOptions().account() instanceof BedrockAccount account ? account.getAuthManager() : null;
        final NetherNetClientSignaling netherNetSignaling;
        final OperatorIdentity identity;
        try {
            if (this.getServerAddress() instanceof NetherNetLanAddress) {
                netherNetSignaling = new NetherNetDiscoverySignaling();
            } else if (this.getServerAddress() instanceof NetherNetXboxAddress || this.getServerAddress() instanceof NetherNetXboxJsonRpcAddress) {
                if (auth == null) {
                    this.kickClient("§cThe configured target server requires Xbox signaling, but no Minecraft: Bedrock Edition account is selected.");
                    return;
                }
                final String authorization = auth.getMinecraftSession().getUpToDate().getAuthorizationHeader();
                netherNetSignaling = this.getServerAddress() instanceof NetherNetXboxAddress ? new NetherNetXboxSignaling(authorization) : new NetherNetXboxRpcSignaling(authorization);
            } else {
                netherNetSignaling = new NetherNetHTTPClientSignaling();
            }

            if (auth != null) {
                final MinecraftMultiplayerToken multiplayerToken = auth.getMinecraftMultiplayerToken().getUpToDate();
                identity = OperatorIdentity.fromToken(auth.getSessionKeyPair(), multiplayerToken.getToken(), "https://authorization.franchise.minecraft-services.net/");
            } else {
                identity = null;
            }
        } catch (final IOException e) {
            Logger.LOGGER.error("Failed to refresh Bedrock authentication", e);
            this.kickClient("§cFailed to refresh Bedrock authentication. Try again or sign in again.");
            return;
        }

        bootstrap
                .group(EventLoops.getClientEventLoop(TransportType.NIO))
                .channelFactory(NetherNetChannelFactory.client(netherNetSignaling))
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, ViaProxy.getConfig().getBackend().getConnectTimeout())
                .option(NetherChannelOption.NETHER_CLIENT_HANDSHAKE_TIMEOUT_MS, ViaProxy.getConfig().getBackend().getConnectTimeout())
                .option(NetherChannelOption.NETHER_CLIENT_MAX_HANDSHAKE_ATTEMPTS, 1)
                .option(NetherChannelOption.NETHER_CLIENT_IDENTITY, identity)
                .attr(ProxyConnection.PROXY_CONNECTION_ATTRIBUTE_KEY, this)
                .handler(this.channelInitializer);
        this.channelFuture = bootstrap.register().syncUninterruptibly();
    }

}
