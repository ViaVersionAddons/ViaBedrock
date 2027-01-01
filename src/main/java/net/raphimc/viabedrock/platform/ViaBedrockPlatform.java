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
package net.raphimc.viabedrock.platform;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.protocol.ProtocolManager;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.ViaBedrockConfig;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;

import java.io.File;
import java.util.logging.Logger;

public interface ViaBedrockPlatform {

    default void init(final File configFile) {
        this.init(new ViaBedrockConfig(configFile, this.getLogger()));
    }

    default void init(final net.raphimc.viabedrock.platform.ViaBedrockConfig config) {
        config.reload();
        Via.getManager().getConfigurationProvider().register(config);
        ViaBedrock.init(this, config);
        Via.getManager().getSubPlatforms().add(ViaBedrock.IMPL_VERSION);

        final ProtocolManager protocolManager = Via.getManager().getProtocolManager();
        protocolManager.registerProtocol(new BedrockProtocol(), ProtocolConstants.JAVA_VERSION, BedrockProtocolVersion.BEDROCK_LATEST);

        this.getServerPacksFolder().mkdirs();
        this.getBlobCacheFolder().mkdirs();
    }

    Logger getLogger();

    File getDataFolder();

    default File getDataCacheFolder() {
        return new File(this.getDataFolder(), "viabedrock");
    }

    default File getServerPacksFolder() {
        return new File(this.getDataCacheFolder(), "server_packs");
    }

    default File getBlobCacheFolder() {
        return new File(this.getDataCacheFolder(), "blob_cache");
    }

}
