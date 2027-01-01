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
package net.raphimc.viabedrock.util;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonParser;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.DirectoryContent;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Util {

    public static ResourcePackStorage getClientResourcePacks(final Path clientDataDir) throws IOException {
        final File resourcePacksDir = clientDataDir.resolve("resource_packs_unpacked").toFile();
        final long start = System.currentTimeMillis();

        final byte[] data = Util.class.getResourceAsStream("/assets/viabedrock/data/custom/vanilla_resource_packs.json").readAllBytes();
        final JsonArray obj = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonArray();
        final List<String> orderedKeys = obj.asList().stream().map(JsonElement::getAsString).toList();

        final List<ResourcePack> resourcePacks = new ArrayList<>();
        for (File packDir : resourcePacksDir.listFiles()) {
            if (!new File(packDir, "manifest.json").exists()) {
                continue;
            }
            resourcePacks.add(new ResourcePack(new DirectoryContent(packDir.toPath())));
        }

        resourcePacks.sort((a, b) -> {
            final int indexA = orderedKeys.indexOf(a.key().toString());
            final int indexB = orderedKeys.indexOf(b.key().toString());
            return Integer.compare(indexA, indexB);
        });
        Collections.reverse(resourcePacks);

        final ResourcePackStorage resourcePackStorage = new ResourcePackStorage(resourcePacks);
        System.out.println("Preparation took " + (System.currentTimeMillis() - start) + "ms");
        return resourcePackStorage;
    }

    private Util() {
    }

}
