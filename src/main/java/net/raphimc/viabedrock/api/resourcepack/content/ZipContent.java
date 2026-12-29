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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

public class ZipContent extends InMemoryContent {

    public ZipContent(final byte[] zipData) throws IOException {
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zipData))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    this.content.put(entry.getName(), input.readAllBytes());
                }
            }
        } catch (final ZipException e) {
            // A streaming ZIP writer can put the size of a STORED entry after its
            // payload. ZipInputStream cannot find that boundary without the directory.
            if (!"only DEFLATED entries can have EXT descriptor".equals(e.getMessage())) {
                throw e;
            }
            this.content.clear();
            this.readFromDirectory(zipData);
        }
    }

    private void readFromDirectory(final byte[] zipData) throws IOException {
        final Path archive = Files.createTempFile("viabedrock-pack-", ".zip");
        try {
            Files.write(archive, zipData);
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                final var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    final ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    try (InputStream input = zip.getInputStream(entry)) {
                        final byte[] bytes = input.readAllBytes();
                        // ZipFile does not check the CRC when reading an entry.
                        final CRC32 crc = new CRC32();
                        crc.update(bytes);
                        if (bytes.length != entry.getSize() || crc.getValue() != entry.getCrc()) {
                            throw new ZipException("Invalid resource pack entry size or CRC");
                        }
                        this.content.put(entry.getName(), bytes);
                    }
                }
            }
        } finally {
            Files.deleteIfExists(archive);
        }
    }

}
