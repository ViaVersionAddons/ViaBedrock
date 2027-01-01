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

import com.viaversion.viaversion.api.Via;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.util.AttributeKey;
import net.lenni0451.lambdaevents.EventHandler;
import net.lenni0451.reflect.stream.RStream;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;
import net.raphimc.netminecraft.constants.ConnectionState;
import net.raphimc.netminecraft.constants.MCPipeline;
import net.raphimc.viabedrock.ViaBedrockPlatformImpl;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.netty.BatchLengthCodec;
import net.raphimc.viabedrock.netty.DisconnectHandler;
import net.raphimc.viabedrock.netty.PacketCodec;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.provider.NettyPipelineProvider;
import net.raphimc.viabedrock.protocol.storage.AuthData;
import net.raphimc.viabedrock.viaproxy.address.BedrockAddressHandler;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.plugins.ViaProxyPlugin;
import net.raphimc.viaproxy.plugins.events.*;
import net.raphimc.viaproxy.plugins.events.types.ITyped;
import net.raphimc.viaproxy.protocoltranslator.impl.ViaProxyViaCodec;
import net.raphimc.viaproxy.proxy.session.ProxyConnection;
import net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount;
import net.raphimc.viaproxy.util.AddressUtil;
import net.raphimc.viaproxy.util.logging.Logger;

import javax.swing.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

public class ViaBedrockPlugin extends ViaProxyPlugin {

    private static final AttributeKey<PreConnectEvent> STATUS_TARGET = AttributeKey.valueOf(ViaBedrockPlugin.class, "status-target");

    private Thread consoleLogin;

    @Override
    public void onEnable() {
        ViaProxy.EVENT_MANAGER.register(this);
        AddressUtil.registerAddressHandler(new BedrockAddressHandler());
    }

    @EventHandler
    public void onProtocolInit(final ProtocolTranslatorInitEvent event) {
        event.registerPlatform(() -> {
            final File folder = this.getDataFolder();
            final Path legacy = Via.getPlatform().getDataFolder().toPath();
            migrateData(legacy.resolve("viabedrock.yml"), folder);
            migrateData(legacy.resolve("viabedrock/server_packs"), folder);
            migrateData(legacy.resolve("viabedrock/blob_cache"), folder);

            return new ViaBedrockPlatformImpl() {
                @Override
                public File getDataFolder() {
                    return folder;
                }

                @Override
                public File getDataCacheFolder() {
                    return folder;
                }
            };
        });
    }

    private static void migrateData(final Path source, final File folder) {
        final Path target = folder.toPath().resolve(source.getFileName());
        if (Files.exists(source) && !Files.exists(target)) {
            try {
                Files.move(source, target);
            } catch (final IOException e) {
                Logger.LOGGER.warn("Failed to move {} to {}", source, target, e);
            }
        }
    }

    @EventHandler
    public void onViaLoading(final ViaLoadingEvent event) {
        Via.getManager().getProviders().use(NettyPipelineProvider.class, new ViaProxyNettyPipelineProvider());
    }

    @EventHandler
    public void onPreConnect(final PreConnectEvent event) {
        if (event.getIntendedState().getConnectionState() == ConnectionState.STATUS) {
            // ConnectEvent runs before the session has its target. Keep the event so later redirects are respected.
            event.getClientChannel().attr(STATUS_TARGET).set(event);
        }
    }

    @EventHandler
    public void onConnect(final ConnectEvent event) {
        final ProxyConnection connection = event.getProxyConnection();
        if (event.isCancelled() || connection.getC2pConnectionState() != ConnectionState.STATUS) {
            return;
        }
        final PreConnectEvent target = connection.getC2P().attr(STATUS_TARGET).getAndSet(null);
        if (target != null && BedrockProtocolVersion.BEDROCK_LATEST.equals(target.getServerVersion())) {
            connection.getPacketHandlers().add(0, new BedrockStatusPacketHandler(connection, target.getServerAddress()));
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSessionCreation(final ProxySessionCreationEvent<ProxyConnection> event) {
        if (event.isLegacyPassthrough()) {
            return;
        }
        final ProxyConnection session = event.getProxySession();
        if (session.getClass() != ProxyConnection.class) {
            return;
        }

        final ChannelInitializer<Channel> initializer = RStream.of(session).withSuper().fields().by("channelInitializer").get();
        event.setProxySession(new BedrockProxyConnection(initializer, session.getC2P()));
    }

    @EventHandler
    public void onChannelInitialize(final Proxy2ServerChannelInitializeEvent event) {
        if (event.isLegacyPassthrough() || event.getType() != ITyped.Type.POST) {
            return;
        }
        final Channel channel = event.getChannel();
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(ProxyConnection.fromChannel(channel).getServerVersion())) {
            return;
        }

        channel.pipeline().remove(MCPipeline.COMPRESSION_HANDLER_NAME);
        channel.pipeline().remove(MCPipeline.ENCRYPTION_HANDLER_NAME);
        channel.pipeline().addBefore(MCPipeline.SIZER_HANDLER_NAME, DisconnectHandler.NAME, new DisconnectHandler());
        channel.pipeline().replace(MCPipeline.SIZER_HANDLER_NAME, MCPipeline.SIZER_HANDLER_NAME, new BatchLengthCodec());
        channel.pipeline().addBefore(ViaProxyViaCodec.NAME, PacketCodec.NAME, new PacketCodec());
    }

    @EventHandler
    public void onFillPlayerData(final FillPlayerDataEvent event) {
        final ProxyConnection connection = event.getProxyConnection();
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(connection.getServerVersion())) {
            return;
        }
        if (connection.getUserOptions().account() instanceof BedrockAccount account) {
            final BedrockAuthManager auth = account.getAuthManager();
            // Use the same token that was refreshed for the NetherNet operator identity.
            connection.getUserConnection().put(new AuthData(auth.getMinecraftMultiplayerToken().getCached().getToken(), auth.getSessionKeyPair(), auth.getDeviceId()));
        }
    }

    @EventHandler
    public void onLoaded(final ViaProxyLoadedEvent event) {
        if (ViaProxy.getViaProxyWindow() != null) {
            SwingUtilities.invokeLater(() -> BedrockUi.install(ViaProxy.getViaProxyWindow()));
        }
    }

    @EventHandler
    public synchronized void onCommand(final ConsoleCommandEvent event) {
        if (!event.getCommand().equalsIgnoreCase("bedrocklogin")) {
            return;
        }
        event.setCancelled(true);
        if (event.getArgs().length == 1 && event.getArgs()[0].equalsIgnoreCase("cancel")) {
            this.cancelLogin();
        } else if (this.consoleLogin != null) {
            Logger.LOGGER.info("Login already in progress. Use bedrocklogin cancel to stop it.");
        } else {
            this.consoleLogin = new Thread(this::loginFromConsole, "Bedrock Login");
            this.consoleLogin.setDaemon(true);
            this.consoleLogin.start();
        }
    }

    @Override
    public void onDisable() {
        this.cancelLogin();
    }

    private synchronized void cancelLogin() {
        if (this.consoleLogin != null) {
            this.consoleLogin.interrupt();
            this.consoleLogin = null;
            Logger.LOGGER.info("Bedrock login cancelled.");
        }
    }

    private void loginFromConsole() {
        try {
            final BedrockAccount account = login(code -> Logger.LOGGER.info("Visit {} and enter code {} if prompted.", code.getDirectVerificationUri(), code.getUserCode()));
            synchronized (this) {
                if (this.consoleLogin != Thread.currentThread()) {
                    return;
                }
                ViaProxy.getSaveManager().accountsSave.addAccount(account);
                ViaProxy.getSaveManager().save();
                Logger.LOGGER.info("Added account {}", account.getDisplayString());
            }
        } catch (final TimeoutException e) {
            Logger.LOGGER.error("Bedrock login timed out.");
        } catch (final Exception e) {
            if (!(e instanceof InterruptedException || e.getCause() instanceof InterruptedException)) {
                Logger.LOGGER.error("Failed to authenticate Bedrock account", e);
            }
        } finally {
            synchronized (this) {
                if (this.consoleLogin == Thread.currentThread()) {
                    this.consoleLogin = null;
                }
            }
        }
    }

    static BedrockAccount login(final Consumer<MsaDeviceCode> consumer) throws Exception {
        return new BedrockAccount(BedrockAuthManager.create(MinecraftAuth.createHttpClient(), ProtocolConstants.BEDROCK_VERSION_NAME).login(DeviceCodeMsaAuthService::new, consumer));
    }

}
