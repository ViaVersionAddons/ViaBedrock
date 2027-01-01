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
package net.raphimc.viabedrock.protocol.rewriter.blockentity;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.ShortTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntityImpl;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.rewriter.BlockEntityRewriter;

import java.util.logging.Level;

public class MobSpawnerBlockEntityRewriter implements BlockEntityRewriter.Rewriter {

    @Override
    public BlockEntity toJava(final UserConnection user, final BedrockBlockEntity bedrockBlockEntity) {
        final CompoundTag bedrockTag = bedrockBlockEntity.tag();
        final CompoundTag javaTag = new CompoundTag();

        this.copy(bedrockTag, javaTag, "Delay", ShortTag.class);
        this.copy(bedrockTag, javaTag, "MinSpawnDelay", ShortTag.class);
        this.copy(bedrockTag, javaTag, "MaxSpawnDelay", ShortTag.class);
        this.copy(bedrockTag, javaTag, "SpawnCount", ShortTag.class);
        this.copy(bedrockTag, javaTag, "MaxNearbyEntities", ShortTag.class);
        this.copy(bedrockTag, javaTag, "RequiredPlayerRange", ShortTag.class);
        this.copy(bedrockTag, javaTag, "SpawnRange", ShortTag.class);

        final String bedrockEntityIdentifier;
        if (bedrockTag.contains("EntityId")) {
            // Legacy actor types carry category flags above the low byte.
            final int type = bedrockTag.get("EntityId") instanceof IntTag id ? id.asInt() & 0xFF : 0;
            bedrockEntityIdentifier = type == 1 ? "minecraft:unknown"
                    : BedrockProtocol.MAPPINGS.getBedrockEntities().inverse().getOrDefault(type, "minecraft:unknown");
        } else {
            bedrockEntityIdentifier = bedrockTag.getString("EntityIdentifier", "");
        }
        if (!bedrockEntityIdentifier.isEmpty()) {
            final EntityTypes26_4 javaEntityType = BedrockProtocol.MAPPINGS.getBedrockToJavaEntities().get(Key.namespaced(bedrockEntityIdentifier));
            if (javaEntityType != null) {
                final CompoundTag spawnData = new CompoundTag();
                final CompoundTag entityTag = new CompoundTag();
                entityTag.putString("id", javaEntityType.identifier());
                spawnData.put("entity", entityTag);
                javaTag.put("SpawnData", spawnData);
            } else if (!Key.stripNamespace(bedrockEntityIdentifier).isEmpty()) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown bedrock entity identifier: " + bedrockEntityIdentifier);
                final CompoundTag spawnData = new CompoundTag();
                spawnData.put("entity", new CompoundTag());
                javaTag.put("SpawnData", spawnData);
            }
        }

        return new BlockEntityImpl(bedrockBlockEntity.packedXZ(), bedrockBlockEntity.y(), -1, javaTag);
    }

}
