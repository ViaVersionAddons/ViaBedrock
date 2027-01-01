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
package net.raphimc.viabedrock.viaproxy.address;

import com.google.common.net.HostAndPort;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.lenni0451.mcping.ServerAddress;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viaproxy.util.AddressHandler;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

public class BedrockAddressHandler implements AddressHandler {

    private static final String LAN = "nethernet-lan://";
    private static final String XBOX = "nethernet-xbox://";
    private static final String JSON_RPC = "nethernet-xbox-json-rpc://";

    @Override
    public SocketAddress parse(final String address, final ProtocolVersion version) {
        if (address.startsWith(XBOX)) {
            return new NetherNetXboxAddress(address.substring(XBOX.length()));
        }
        if (address.startsWith(JSON_RPC) || address.startsWith("nethernet-xbox-rpc://")) {
            return new NetherNetXboxJsonRpcAddress(address.substring(address.indexOf("://") + 3));
        }

        final boolean lan = address.startsWith(LAN);
        if (!lan && (address.contains("://") || !BedrockProtocolVersion.BEDROCK_LATEST.equals(version))) {
            return null;
        }

        final HostAndPort target = HostAndPort.fromString(lan ? address.substring(LAN.length()) : address);
        if (target.getHost().isBlank()) {
            throw new IllegalArgumentException("Server address cannot be blank");
        }
        if (lan) {
            return new NetherNetLanAddress(target.getHost(), target.getPortOrDefault(ServerAddress.DEFAULT_BEDROCK_NETHERNET_LAN_PORT));
        }
        return new InetSocketAddress(target.getHost(), target.getPortOrDefault(ServerAddress.DEFAULT_BEDROCK_PORT));
    }

    @Override
    public String format(final SocketAddress address) {
        if (address instanceof NetherNetLanAddress lan) {
            return LAN + HostAndPort.fromParts(lan.getHostString(), lan.getPort());
        }
        if (address instanceof NetherNetXboxAddress) {
            return XBOX + address;
        }
        if (address instanceof NetherNetXboxJsonRpcAddress) {
            return JSON_RPC + address;
        }
        return null;
    }

}
