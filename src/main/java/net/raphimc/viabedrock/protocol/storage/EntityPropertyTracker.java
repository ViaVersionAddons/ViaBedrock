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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.libs.fastutil.objects.Object2ObjectOpenHashMap;
import net.raphimc.viabedrock.api.model.entity.properties.EntityProperty;
import net.raphimc.viabedrock.api.model.entity.properties.EntityPropertyList;

import java.util.ArrayList;
import java.util.List;

public class EntityPropertyTracker extends StoredObject {

    Object2ObjectOpenHashMap<String, EntityPropertyList> entities = new Object2ObjectOpenHashMap<>();

    private final Object2ObjectOpenHashMap<String, List<EntityProperty>> definitions = new Object2ObjectOpenHashMap<>();

    public EntityPropertyTracker(final UserConnection user) {
        super(user);
    }

    public void addEntity(final String entityId, final EntityPropertyList properties) {
        this.definitions.remove(entityId);
        this.entities.put(entityId, properties);
    }

    public void setDefinitions(final String entityId, final List<EntityProperty> definitions) {
        // Keep the existing typed lists for API callers. Packet indices refer to the full list.
        final List<EntityProperty> integers = new ArrayList<>();
        final List<EntityProperty.FloatProperty> floats = new ArrayList<>();
        for (EntityProperty property : definitions) {
            if (property instanceof EntityProperty.FloatProperty floatProperty) {
                floats.add(floatProperty);
            } else if (property != null) {
                integers.add(property);
            }
        }
        this.entities.put(entityId, new EntityPropertyList(integers, floats));
        this.definitions.put(entityId, definitions);
    }

    public List<EntityProperty> getDefinitions(final String entityId) {
        return this.definitions.get(entityId);
    }

    public EntityPropertyList getEntityProperties(final String entityId) {
        return this.entities.get(entityId);
    }

}
