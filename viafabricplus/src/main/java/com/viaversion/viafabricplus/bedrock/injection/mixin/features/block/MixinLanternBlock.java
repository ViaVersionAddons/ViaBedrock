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
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.block;

import com.viaversion.viafabricplus.ViaFabricPlus;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LanternBlock.class)
public abstract class MixinLanternBlock extends Block {

    @Unique
    private static final VoxelShape viaFabricPlusBedrock$shape = Shapes.box(0.3125, 0, 0.3125, 0.6875, 0.5, 0.6875);

    @Unique
    private static final VoxelShape viaFabricPlusBedrock$shape_hanging = Shapes.box(0.3125, 0.125, 0.3125, 0.6875, 0.625, 0.6875);

    @Shadow
    @Final
    public static BooleanProperty HANGING;

    @Shadow
    @Final
    private static VoxelShape SHAPE_STANDING;

    @Shadow
    @Final
    private static VoxelShape SHAPE_HANGING;

    public MixinLanternBlock(final Properties settings) {
        super(settings);
    }

    @Inject(method = "getShape", at = @At("RETURN"), cancellable = true)
    private void changeOutlineShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context, final CallbackInfoReturnable<VoxelShape> cir) {
        if (ViaFabricPlus.api().targetVersion().equals(BedrockProtocolVersion.BEDROCK_LATEST)) {
            cir.setReturnValue(state.getValue(HANGING) ? viaFabricPlusBedrock$shape_hanging : viaFabricPlusBedrock$shape);
        }
    }

    @Override
    public @NonNull VoxelShape getOcclusionShape(final @NonNull BlockState state) {
        if (ViaFabricPlus.api().targetVersion().equals(BedrockProtocolVersion.BEDROCK_LATEST)) {
            return state.getValue(HANGING) ? SHAPE_HANGING : SHAPE_STANDING;
        } else {
            return super.getOcclusionShape(state);
        }
    }

}
