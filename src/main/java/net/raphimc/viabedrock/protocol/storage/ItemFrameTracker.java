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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.ChunkPosition;
import com.viaversion.viaversion.api.minecraft.Vector3d;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectOpenHashMap;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.chunk.BedrockChunk;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.Direction;
import net.raphimc.viabedrock.protocol.data.generated.java.EntityDataFields;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Bedrock frames are blocks. Java needs an entity at the same position, including for hit testing.
public final class ItemFrameTracker {

    private final EntityTracker entities;
    private final Long2ObjectMap<Map<BlockPosition, Frame>> chunks = new Long2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Frame> byId = new Int2ObjectOpenHashMap<>();

    ItemFrameTracker(final EntityTracker entities) {
        this.entities = entities;
    }

    public Frame get(final int javaId) {
        return this.byId.get(javaId);
    }

    void replaceChunk(final BedrockChunk chunk, final Map<BlockPosition, BlockState> states) {
        final var old = this.chunks.get(ChunkPosition.chunkKey(chunk.getX(), chunk.getZ()));
        if (old != null) {
            for (BlockPosition pos : List.copyOf(old.keySet())) {
                if (!states.containsKey(pos)) {
                    this.remove(pos);
                }
            }
        }
        states.forEach((pos, state) -> this.update(pos, state, chunk.getBlockEntityAt(pos)));
    }

    void unload(final ChunkPosition chunk) {
        final var frames = this.chunks.remove(ChunkPosition.chunkKey(chunk.chunkX(), chunk.chunkZ()));
        if (frames != null) {
            frames.values().forEach(this::despawn);
        }
    }

    void remove(final BlockPosition position) {
        final long key = ChunkPosition.chunkKey(position.x() >> 4, position.z() >> 4);
        final var frames = this.chunks.get(key);
        if (frames == null) {
            return;
        }
        final Frame frame = frames.remove(position);
        if (frame != null) {
            this.despawn(frame);
        }
        if (frames.isEmpty()) {
            this.chunks.remove(key);
        }
    }

    private void despawn(final Frame frame) {
        this.byId.remove(frame.javaId());
        final PacketWrapper remove = PacketWrapper.create(ClientboundPackets26_4.REMOVE_ENTITIES, this.entities.user());
        remove.write(Types.VAR_INT_ARRAY_PRIMITIVE, new int[]{frame.javaId()});
        remove.send(BedrockProtocol.class);
    }

    public void update(final BlockPosition position, final BlockState state, final BedrockBlockEntity data) {
        final EntityTypes26_4 type = state.identifier().equals("glow_frame") ? EntityTypes26_4.GLOW_ITEM_FRAME : EntityTypes26_4.ITEM_FRAME;
        final Direction direction = Direction.getFromVerticalId(Integer.parseInt(state.properties().get("facing_direction")));
        final long key = ChunkPosition.chunkKey(position.x() >> 4, position.z() >> 4);
        final var frames = this.chunks.computeIfAbsent(key, k -> new HashMap<>());
        Frame frame = frames.get(position);
        if (frame == null || frame.type() != type || frame.direction() != direction) {
            if (frame != null) {
                this.despawn(frame);
            }
            frame = new Frame(this.entities.getNextJavaEntityId(), position, direction, type);
            frames.put(position, frame);
            this.byId.put(frame.javaId(), frame);
            this.spawn(frame.javaId(), position, direction, type);
        }

        // An absent Item clears the previous stack when the player takes it.
        final var items = this.entities.user().get(ItemRewriter.class);
        final var item = items.javaItem(items.bedrockItemFromTag(data == null ? null : data.tag().getCompoundTag("Item")));
        final int rotation = data == null ? 0 : rotation(data.tag().getFloat("ItemRotation", 0F));
        final var fields = BedrockProtocol.MAPPINGS.getJavaEntityDataFields().get(type);
        final var types = VersionedTypes.V26_4.entityDataTypes;
        final PacketWrapper metadata = PacketWrapper.create(ClientboundPackets26_4.SET_ENTITY_DATA, this.entities.user());
        metadata.write(Types.VAR_INT, frame.javaId());
        metadata.write(VersionedTypes.V26_4.entityDataList, List.of(
            new EntityData(fields.indexOf(EntityDataFields.ITEM), types.itemType, item),
            new EntityData(fields.indexOf(EntityDataFields.ROTATION), types.varIntType, rotation)
        ));
        metadata.send(BedrockProtocol.class);
    }

    static int rotation(final float degrees) {
        return Math.floorMod(Math.round(degrees / 45F), 8);
    }

    private void spawn(final int javaId, final BlockPosition position, final Direction direction, final EntityTypes26_4 type) {
        final PacketWrapper spawnEntity = PacketWrapper.create(ClientboundPackets26_4.ADD_ENTITY, this.entities.user());
        spawnEntity.write(Types.VAR_INT, javaId); // entity id
        spawnEntity.write(Types.UUID, UUID.randomUUID()); // uuid
        spawnEntity.write(Types.VAR_INT, type.getId()); // type id
        spawnEntity.write(Types.DOUBLE, (double) position.x()); // x
        spawnEntity.write(Types.DOUBLE, (double) position.y()); // y
        spawnEntity.write(Types.DOUBLE, (double) position.z()); // z
        spawnEntity.write(Types.LOW_PRECISION_VECTOR, Vector3d.ZERO); // velocity
        spawnEntity.write(Types.BYTE, (byte) 0); // pitch
        spawnEntity.write(Types.BYTE, (byte) 0); // yaw
        spawnEntity.write(Types.BYTE, (byte) 0); // head yaw
        spawnEntity.write(Types.VAR_INT, direction.verticalId()); // data
        spawnEntity.send(BedrockProtocol.class);
    }

    public record Frame(int javaId, BlockPosition position, Direction direction, EntityTypes26_4 type) {
    }

}
