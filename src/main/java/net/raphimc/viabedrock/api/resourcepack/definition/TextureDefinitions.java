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
package net.raphimc.viabedrock.api.resourcepack.definition;

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.*;
import java.util.logging.Level;

public class TextureDefinitions {

    private final Map<String, List<ItemTextureDefinition>> itemTextures = new HashMap<>();

    public TextureDefinitions(final ResourcePackStorage resourcePackStorage) {
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            if (pack.content().contains("textures/item_texture.json")) {
                try {
                    final JsonObject itemTexture = pack.content().getJson("textures/item_texture.json");
                    final String textureName = itemTexture.has("texture_name") ? itemTexture.get("texture_name").getAsString() : "atlas.items";
                    if (textureName.equals("atlas.items")) {
                        final JsonObject textureData = itemTexture.getAsJsonObject("texture_data");
                        for (Map.Entry<String, JsonElement> entry : textureData.entrySet()) {
                            final String name = entry.getKey();
                            final JsonElement textures = entry.getValue().getAsJsonObject().get("textures");
                            final List<ItemTextureDefinition> itemTextureDefinitions = new ArrayList<>();
                            if (textures.isJsonPrimitive() && textures.getAsJsonPrimitive().isString()) {
                                itemTextureDefinitions.add(new ItemTextureDefinition(name, textures.getAsString()));
                            } else if (textures.isJsonArray()) {
                                for (JsonElement texture : textures.getAsJsonArray()) {
                                    itemTextureDefinitions.add(new ItemTextureDefinition(name, texture.getAsString()));
                                }
                            }
                            this.itemTextures.put(name, itemTextureDefinitions);
                        }
                    }
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse item_texture.json in pack " + pack.key(), e);
                }
            }
        }
    }

    public Map<String, List<ItemTextureDefinition>> itemTextures() {
        return Collections.unmodifiableMap(this.itemTextures);
    }

    public record ItemTextureDefinition(String name, String texturePath) {
    }

}
