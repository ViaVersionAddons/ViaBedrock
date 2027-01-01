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
package com.viaversion.viafabricplus.bedrock.protocoltranslator.network;

import org.cloudburstmc.netty.channel.nethernet.config.NetherNetAddress;
import org.jetbrains.annotations.Nullable;

import java.net.SocketAddress;
import java.net.URI;
import java.util.Locale;

public final class NetherNetAddressParser {

    private NetherNetAddressParser() {
    }

    public static @Nullable SocketAddress parse(final String input) {
        final URI uri;
        try {
            uri = URI.create(input);
        } catch (final IllegalArgumentException _) {
            return null;
        }
        final String scheme = uri.getScheme();
        if (scheme == null || uri.getRawUserInfo() != null || uri.getRawPath() != null && !uri.getRawPath().isEmpty()
            || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return null;
        }
        final String authority = uri.getRawAuthority();
        if (authority == null || authority.isBlank()) {
            return null;
        }

        return switch (scheme.toLowerCase(Locale.ROOT)) {
            case "nethernet-lan" -> uri.getHost() == null || !validPort(uri) ? null : new NetherNetLanAddress(uri.getHost(), port(uri, 7551));
            case "nethernet-xbox" -> authority.equals(uri.getHost()) ? new NetherNetAddress(authority) : null;
            case "nethernet-xbox-json-rpc" -> authority.equals(uri.getHost()) ? new NetherNetJsonRpcAddress(authority) : null;
            default -> null;
        };
    }

    private static int port(final URI uri, final int defaultPort) {
        return uri.getPort() == -1 ? defaultPort : uri.getPort();
    }

    private static boolean validPort(final URI uri) {
        return uri.getPort() == -1 && uri.getRawAuthority().equals(uri.getHost())
            || uri.getPort() > 0 && uri.getPort() <= 65535;
    }

}
