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
import net.raphimc.viabedrock.api.io.BlobDb;
import net.raphimc.viabedrock.protocol.provider.BlobCacheProvider;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.stream.Stream;

public class DiskBlobCacheProvider extends BlobCacheProvider {

    private static BlobDb BLOB_DB;

    public DiskBlobCacheProvider() {
        if (BLOB_DB != null) {
            return;
        }

        try {
            try {
                BLOB_DB = new BlobDb(ViaBedrock.getPlatform().getBlobCacheFolder());
            } catch (final Throwable e) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to open BlobDB, deleting it...", e);
                try (Stream<Path> paths = Files.walk(ViaBedrock.getPlatform().getBlobCacheFolder().toPath())) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(path);
                    }
                }
                BLOB_DB = new BlobDb(ViaBedrock.getPlatform().getBlobCacheFolder());
            }

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    BLOB_DB.save();
                    BLOB_DB.close();
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to close blob cache", e);
                }
            }));
        } catch (final Throwable e) {
            throw new IllegalStateException("Failed to open or create blob cache", e);
        }
    }

    @Override
    public void addBlob(final long hash, final byte[] blob) {
        BLOB_DB.queuePut(hash, blob);
    }

    @Override
    public boolean hasBlob(final long hash) {
        return BLOB_DB.contains(hash);
    }

    @Override
    public byte[] getBlob(final long hash) {
        try {
            return BLOB_DB.get(hash);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

}
