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
package net.raphimc.viabedrock.protocol.rewriter;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.data.FullMappings;
import com.viaversion.viaversion.api.data.MappingData;
import com.viaversion.viaversion.api.minecraft.codec.CodecContext;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.codec.CodecRegistryContext;
import com.viaversion.viaversion.codec.nbt.NbtOps;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;

// ViaBedrock sends its own registries and does not install the Java protocol's entity tracker.
record JavaItemRegistry(UserConnection connection, MappingData mappings, boolean mapped) implements CodecContext.RegistryAccess {

    static CompoundTag serialize(final UserConnection user, final Item item) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        final var protocol = Via.getManager().getProtocolManager().getProtocol(ProtocolConstants.JAVA_PROTOCOL_CLASS);
        final var context = new CodecRegistryContext(protocol, new JavaItemRegistry(user, protocol.getMappingData(), true), true);
        return (CompoundTag) NbtOps.serialize(context, VersionedTypes.V26_4.item, item);
    }

    @Override
    public Key item(final int id) {
        return this.key(MappingData.MappingType.ITEM, id);
    }

    @Override
    public Key attributeModifier(final int id) {
        return this.key(this.mappings.getAttributeMappings(), id);
    }

    @Override
    public Key dataComponentType(final int id) {
        return this.key(this.mappings.getDataComponentSerializerMappings(), id);
    }

    @Override
    public Key entity(final int id) {
        return this.key(MappingData.MappingType.ENTITY_TYPE, id);
    }

    @Override
    public Key blockEntity(final int id) {
        return this.key(this.mappings.getBlockEntityMappings(), id);
    }

    @Override
    public Key sound(final int id) {
        return this.key(MappingData.MappingType.SOUND, id);
    }

    @Override
    public Key key(final MappingData.MappingType type, final int id) {
        return this.key(this.mappings.getFullMappings(type), id);
    }

    private Key key(final FullMappings mappings, final int id) {
        return this.mapped ? mappings.mappedKeyFromMappedId(id) : mappings.keyFromId(id);
    }

    @Override
    public int id(final MappingData.MappingType type, final String identifier) {
        final FullMappings mappings = this.mappings.getFullMappings(type);
        return this.mapped ? mappings.mappedId(identifier) : mappings.id(identifier);
    }

    @Override
    public Key registryKey(final String registry, final int id) {
        final CompoundTag entries = this.connection.get(GameSessionStorage.class).getJavaRegistries().getCompoundTag(Key.namespaced(registry));
        int index = 0;
        for (String key : entries.keySet()) {
            if (index++ == id) {
                return Key.of(key);
            }
        }
        throw new IllegalArgumentException("Unknown " + registry + " entry " + id);
    }

    @Override
    public JavaItemRegistry withMapped(final boolean mapped) {
        return this.mapped == mapped ? this : new JavaItemRegistry(this.connection, this.mappings, mapped);
    }

}
