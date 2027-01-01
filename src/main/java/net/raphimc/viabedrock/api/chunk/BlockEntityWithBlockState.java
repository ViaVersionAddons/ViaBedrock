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
package net.raphimc.viabedrock.api.chunk;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntityImpl;

public class BlockEntityWithBlockState implements BlockEntity {

    private BlockEntity blockEntity;
    private final int blockState;

    public BlockEntityWithBlockState(final byte packedXz, final short y, final int blockState) {
        this(new BlockEntityImpl(packedXz, y, -1, null), blockState);
    }

    public BlockEntityWithBlockState(final BlockEntity blockEntity, final int blockState) {
        this.blockEntity = blockEntity;
        this.blockState = blockState;
    }

    @Override
    public byte packedXZ() {
        return this.blockEntity.packedXZ();
    }

    @Override
    public short y() {
        return this.blockEntity.y();
    }

    @Override
    public int typeId() {
        return this.blockEntity.typeId();
    }

    @Override
    public CompoundTag tag() {
        return this.blockEntity.tag();
    }

    @Override
    public BlockEntity withTypeId(final int typeId) {
        this.blockEntity = this.blockEntity.withTypeId(typeId);
        return this;
    }

    public int blockState() {
        return this.blockState;
    }

}
