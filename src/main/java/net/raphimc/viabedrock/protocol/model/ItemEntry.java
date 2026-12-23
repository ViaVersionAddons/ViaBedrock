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
package net.raphimc.viabedrock.protocol.model;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.StringTag;
import net.pistonmaster.cubeconverter.resource.ClientItem;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemVersion;

import java.util.HashMap;
import java.util.Map;

public record ItemEntry(String identifier, int id, boolean componentBased, ItemVersion version, CompoundTag componentData) {

    public ClientItem clientItem() {
        if (this.componentData == null || !(this.componentData.get("components") instanceof CompoundTag components)) {
            return new ClientItem(this.identifier, Map.of(), null, false, null, null);
        }
        final CompoundTag properties = components.get("item_properties") instanceof CompoundTag tag ? tag : components;
        Map<String, String> icons = icons(properties);
        if (icons.isEmpty() && properties != components) {
            icons = icons(components);
        }
        final String displayName = components.get("minecraft:display_name") instanceof CompoundTag name
                && name.get("value") instanceof StringTag value ? value.getValue() : null;
        return new ClientItem(this.identifier, icons, displayName, properties.getBoolean("hand_equipped"), null, null);
    }

    private static Map<String, String> icons(final CompoundTag components) {
        final var value = components.get("minecraft:icon");
        if (value instanceof StringTag name) {
            return Map.of("default", name.getValue());
        }
        if (value instanceof CompoundTag icon) {
            if (icon.get("textures") instanceof CompoundTag textures) {
                final Map<String, String> variants = new HashMap<>();
                for (String key : textures.keySet()) {
                    if (textures.get(key) instanceof StringTag name) {
                        variants.put(key, name.getValue());
                    }
                }
                if (!variants.isEmpty()) {
                    return variants;
                }
            }
            if (icon.get("texture") instanceof StringTag name) {
                return Map.of("default", name.getValue());
            }
        }
        return Map.of();
    }

}
