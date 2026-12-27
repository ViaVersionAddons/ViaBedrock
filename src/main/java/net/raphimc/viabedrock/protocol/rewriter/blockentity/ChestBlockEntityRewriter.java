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
package net.raphimc.viabedrock.protocol.rewriter.blockentity;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.chunks.PaletteType;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.chunk.BlockEntityWithBlockState;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSection;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;

public final class ChestBlockEntityRewriter extends LootableContainerBlockEntityRewriter {

    @Override
    public BlockEntity toJava(final UserConnection user, final BedrockBlockEntity bedrockBlockEntity) {
        final BlockEntity javaBlockEntity = super.toJava(user, bedrockBlockEntity);
        final BlockState paired = pairedState(user.get(ChunkTracker.class), bedrockBlockEntity);
        if (paired == null) {
            return javaBlockEntity;
        }
        final Integer javaId = BedrockProtocol.MAPPINGS.getJavaBlockStates().get(paired);
        return javaId == null ? javaBlockEntity : new BlockEntityWithBlockState(javaBlockEntity, javaId);
    }

    public static boolean isPaired(final ChunkTracker chunkTracker, final BedrockBlockEntity blockEntity) {
        return pairedState(chunkTracker, blockEntity) != null;
    }

    private static BlockState pairedState(final ChunkTracker chunkTracker, final BedrockBlockEntity blockEntity) {
        final BlockState original = BedrockProtocol.MAPPINGS.getJavaBlockStates().inverse().get(chunkTracker.getJavaBlockState(blockEntity.position()));
        final BlockState paired = withPair(original, blockEntity);
        if (paired == original) {
            return null;
        }

        final BlockPosition partner = new BlockPosition(blockEntity.tag().getInt("pairx"), blockEntity.position().y(), blockEntity.tag().getInt("pairz"));
        final BedrockBlockEntity neighborEntity = chunkTracker.getBlockEntity(partner);
        if (neighborEntity != null && !pointsTo(neighborEntity.tag(), blockEntity.position())) {
            // A surviving chest can still point at a neighbor that now belongs to another pair.
            return null;
        }
        final BedrockChunkSection section = chunkTracker.getChunkSection(partner);
        if (section == null || section.hasPendingBlockUpdates()) {
            return paired; // The other half can be across an unloaded chunk boundary.
        }
        if (section.palettesCount(PaletteType.BLOCKS) == 0) {
            return null;
        }
        final BlockState neighbor = BedrockProtocol.MAPPINGS.getJavaBlockStates().inverse().get(chunkTracker.getJavaBlockState(partner));
        return neighbor != null && original.namespacedIdentifier().equals(neighbor.namespacedIdentifier())
                && original.properties().get("facing").equals(neighbor.properties().get("facing")) ? paired : null;
    }

    private static boolean pointsTo(final CompoundTag tag, final BlockPosition position) {
        return tag.get("pairx") instanceof IntTag x && x.asInt() == position.x()
                && tag.get("pairz") instanceof IntTag z && z.asInt() == position.z();
    }

    static BlockState withPair(final BlockState state, final BedrockBlockEntity blockEntity) {
        if (state == null || !state.properties().containsKey("type") || !state.properties().containsKey("facing")) {
            return state;
        }
        final CompoundTag tag = blockEntity.tag();
        if (!(tag.get("pairx") instanceof IntTag pairX) || !(tag.get("pairz") instanceof IntTag pairZ)) {
            return state;
        }

        final long dx = (long) pairX.asInt() - blockEntity.position().x();
        final long dz = (long) pairZ.asInt() - blockEntity.position().z();
        if (Math.abs(dx) + Math.abs(dz) != 1) {
            return state;
        }

        final boolean left = switch (state.properties().get("facing")) {
            case "north" -> dx == 1;
            case "east" -> dz == 1;
            case "south" -> dx == -1;
            case "west" -> dz == -1;
            default -> false;
        };
        final boolean right = switch (state.properties().get("facing")) {
            case "north" -> dx == -1;
            case "east" -> dz == -1;
            case "south" -> dx == 1;
            case "west" -> dz == 1;
            default -> false;
        };
        return left ? state.withProperty("type", "left") : right ? state.withProperty("type", "right") : state;
    }

}
