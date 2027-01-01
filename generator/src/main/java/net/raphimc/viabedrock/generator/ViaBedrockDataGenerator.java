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
package net.raphimc.viabedrock.generator;

import net.fabricmc.api.ModInitializer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class ViaBedrockDataGenerator implements ModInitializer {

    @Override
    public void onInitialize() {
        try {
            DumpOutput.prepare();
            dumpHeightmapBlockStates();
            EntityMetadataDumper.dump();
            EffectRegistry.dump();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to generate Java Edition data", exception);
        }
    }

    private static void dumpHeightmapBlockStates() throws IOException {
        final List<Integer> blockStates = new ArrayList<>();
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            if (Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state)) {
                blockStates.add(Block.BLOCK_STATE_REGISTRY.getId(state));
            }
        }

        final CompoundTag root = new CompoundTag();
        root.putIntArray("motion_blocking", blockStates.stream().mapToInt(Integer::intValue).toArray());
        DumpOutput.writeNbt("heightmap_blockstates.nbt", root);
    }
}
