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
package net.raphimc.viabedrock.protocol.provider.impl;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.protocol.provider.ResourcePackProvider;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class DiskResourcePackProvider extends ResourcePackProvider {

    @Override
    public boolean has(final ResourcePack.Key key) {
        return Files.isRegularFile(this.getPath(key));
    }

    @Override
    public ResourcePack load(final ResourcePack.Key key) throws IOException {
        if (!this.has(key)) {
            throw new IOException("Resource pack not found");
        }
        return new ResourcePack(new ZipContent(Files.readAllBytes(this.getPath(key))));
    }

    @Override
    public void save(final ResourcePack resourcePack) throws IOException {
        Files.write(this.getPath(resourcePack.key()), resourcePack.content().toZip());
    }

    private Path getPath(final ResourcePack.Key key) {
        final Path basePath = ViaBedrock.getPlatform().getServerPacksFolder().toPath();
        final Path resolvedPath = basePath.resolve(key.toString() + ".mcpack").normalize();
        if (!resolvedPath.startsWith(basePath)) {
            throw new IllegalArgumentException("Path traversal attempt: " + key);
        }
        return resolvedPath;
    }

}
