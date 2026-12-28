/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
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
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.api.resourcepack.content;

import net.pistonmaster.cubeconverter.io.PackArchive;

import java.io.IOException;

public class ZipContent extends InMemoryContent {

    private static final long MAX_EXPANDED_BYTES = 1L << 30;

    public ZipContent(final byte[] zipData) throws IOException {
        this(zipData, MAX_EXPANDED_BYTES);
    }

    ZipContent(final byte[] zipData, final long maxExpandedBytes) throws IOException {
        try (var archive = new PackArchive(zipData, maxExpandedBytes)) {
            final var files = archive.materialize();
            for (final String path : files.files()) {
                this.content.put(path, files.get(path));
            }
        }
    }

}
