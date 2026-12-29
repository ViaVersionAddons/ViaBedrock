/*
 * This file is part of ViaBedrock - https://github.com/ViaVersion/ViaBedrock
 * Copyright (C) 2023-2026 ViaVersion and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package net.raphimc.viabedrock.netty.nethernet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.MinecraftPacketIds;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.net.ConnectException;
import java.net.SocketAddress;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/**
 * An HTTP offer and a WebRTC OPEN callback can both succeed just before the peer
 * aborts SCTP. In automatic mode finish the transport handshake on the first real
 * Bedrock response. The translator still consumes that response in its normal
 * login state, and neither the request nor any credentials are sent twice.
 */
public final class NetworkSettingsHandshake extends ChannelDuplexHandler {

    private static final int SETTINGS_TIMEOUT_MS = 5000;
    private static final int ACTIVE_CHECK_MS = 50;
    private static final ByteBuf REQUEST = Unpooled.unreleasableBuffer(Unpooled.wrappedBuffer(request())).asReadOnly();
    private ChannelPromise connecting;
    private final ArrayDeque<ByteBuf> replies = new ArrayDeque<>();
    private boolean opened;

    public boolean closedEarly() {
        return this.connecting != null && this.connecting.cause() instanceof EarlyClose;
    }

    private static byte[] request() {
        final ByteBuf packet = Unpooled.buffer();
        final ByteBuf batch = Unpooled.buffer();
        try {
            BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(packet, MinecraftPacketIds.RequestNetworkSettings.getValue());
            packet.writeInt(ProtocolConstants.BEDROCK_PROTOCOL_VERSION);
            BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(batch, packet.readableBytes());
            batch.writeBytes(packet);
            return ByteBufUtil.getBytes(batch);
        } finally {
            packet.release();
            batch.release();
        }
    }

    @Override
    public void connect(final ChannelHandlerContext ctx, final SocketAddress remote, final SocketAddress local, final ChannelPromise promise) {
        this.connecting = promise;
        promise.addListener(f -> {
            if (f.isCancelled()) {
                ctx.close();
            }
        });
        ctx.connect(remote, local).addListener((ChannelFutureListener) transport -> {
            if (!transport.isSuccess()) {
                promise.tryFailure(transport.cause());
                return;
            }
            if (promise.isDone()) {
                return;
            }
            this.opened = true;
            // A channel which already lost its reliable stream may never fire channelInactive.
            ctx.channel().closeFuture().addListener(f -> promise.tryFailure(new EarlyClose()));
            if (!ctx.channel().isActive()) {
                this.earlyClose(ctx);
                return;
            }
            ctx.writeAndFlush(REQUEST.copy()).addListener(f -> {
                if (!f.isSuccess() && !ctx.channel().isActive()) {
                    this.earlyClose(ctx);
                } else if (!f.isSuccess()) {
                    promise.tryFailure(f.cause());
                    ctx.close();
                }
            });
            this.checkActive(ctx, SETTINGS_TIMEOUT_MS / ACTIVE_CHECK_MS);
        });
    }

    private void checkActive(final ChannelHandlerContext ctx, final int remaining) {
        if (this.connecting.isDone()) {
            return;
        }
        if (!ctx.channel().isActive()) {
            this.earlyClose(ctx);
        } else if (remaining == 0) {
            this.connecting.tryFailure(new ConnectException("Timed out waiting for Bedrock network settings"));
            ctx.close();
        } else {
            ctx.executor().schedule(() -> this.checkActive(ctx, remaining - 1), ACTIVE_CHECK_MS, TimeUnit.MILLISECONDS);
        }
    }

    private void earlyClose(final ChannelHandlerContext ctx) {
        this.connecting.tryFailure(new EarlyClose());
        ctx.close();
    }

    @Override
    public void channelInactive(final ChannelHandlerContext ctx) {
        if (this.opened) {
            this.connecting.tryFailure(new EarlyClose());
        }
        ctx.fireChannelInactive();
    }

    @Override
    public void exceptionCaught(final ChannelHandlerContext ctx, final Throwable cause) {
        if (this.connecting == null || !this.connecting.tryFailure(cause)) {
            ctx.fireExceptionCaught(cause);
        } else {
            ctx.close();
        }
    }

    @Override
    public void channelRead(final ChannelHandlerContext ctx, final Object msg) {
        // Preserve disconnects and malformed replies for the real decoder too.
        if (msg instanceof ByteBuf buffer && this.opened && (!this.connecting.isDone() || !this.replies.isEmpty())) {
            if (this.replies.size() >= 8 || buffer.readableBytes() > 65536) {
                buffer.release();
                this.exceptionCaught(ctx, new IllegalStateException("Too much data before Bedrock login"));
                ctx.close();
                return;
            }
            this.replies.add(buffer);
            this.connecting.trySuccess();
        } else {
            ctx.fireChannelRead(msg);
        }
    }

    @Override
    public void write(final ChannelHandlerContext ctx, final Object msg, final ChannelPromise promise) {
        if (this.replies.isEmpty()) {
            ctx.write(msg, promise);
            return;
        }
        if (!(msg instanceof ByteBuf buf) || !ByteBufUtil.equals(buf, REQUEST)) {
            ReferenceCountUtil.release(msg);
            promise.tryFailure(new IllegalStateException("Expected the negotiated Bedrock network settings request"));
            ctx.close();
            return;
        }
        buf.release();
        promise.trySuccess();
        // Dispatch after the outbound login transition has finished. Retain ordering
        // if a disconnect arrives behind the first reply in the same event-loop turn.
        ctx.executor().execute(() -> {
            if (ctx.isRemoved()) {
                return;
            }
            final var pending = new ArrayDeque<>(this.replies);
            this.replies.clear();
            ctx.pipeline().remove(this);
            pending.forEach(ctx::fireChannelRead);
            ctx.fireChannelReadComplete();
        });
    }

    @Override
    public void handlerRemoved(final ChannelHandlerContext ctx) {
        this.replies.forEach(ByteBuf::release);
        this.replies.clear();
    }

    public static final class EarlyClose extends ConnectException {
        private EarlyClose() {
            super("NetherNet closed before replying to RequestNetworkSettings");
        }
    }

}
