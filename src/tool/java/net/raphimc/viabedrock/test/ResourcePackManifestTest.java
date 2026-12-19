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
package net.raphimc.viabedrock.test;

import com.viaversion.viaversion.libs.gson.JsonSyntaxException;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;

import java.util.List;

public final class ResourcePackManifestTest {

    private static final String MANIFEST = """
            {
                "format_version": 2,
                "header": {
                    "uuid": "e962aad6-901f-4a97-bfa7-95d9ffeed1bd",
                    "version": [1, 2, 3],
                    "name": "https://example.org/*literal*/"
                }
            }
            """;

    public static void main(final String[] args) {
        for (final String path : List.of("manifest.json", "pack_manifest.json")) {
            for (final String suffix : List.of("", "// comment", "/* } */", "// first\r\n/* second */")) {
                final InMemoryContent content = new InMemoryContent();
                final String source = MANIFEST + suffix;
                content.putString(path, source);
                final ResourcePack pack = new ResourcePack(content);
                if (!"1.2.3".equals(pack.version()) || !"https://example.org/*literal*/".equals(pack.name())) {
                    throw new AssertionError("Unexpected manifest data for " + path);
                }
                if (!source.equals(pack.content().getString(path))) {
                    throw new AssertionError("Modified the source manifest: " + path);
                }
            }

            for (final String invalid : List.of(MANIFEST + "{}", MANIFEST + "/* unfinished", MANIFEST + "// comment\n{}", MANIFEST + "/junk", "{\"header\":")) {
                final InMemoryContent content = new InMemoryContent();
                content.putString(path, invalid);
                try {
                    new ResourcePack(content);
                    throw new AssertionError("Accepted invalid manifest: " + invalid);
                } catch (final RuntimeException e) {
                    if (!(e.getCause() instanceof JsonSyntaxException)) {
                        throw e;
                    }
                }
            }
        }
    }

    private ResourcePackManifestTest() {
    }

}
