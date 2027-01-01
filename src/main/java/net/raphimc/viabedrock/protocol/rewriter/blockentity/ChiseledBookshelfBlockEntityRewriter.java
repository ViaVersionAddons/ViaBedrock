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

import com.viaversion.nbt.tag.ByteTag;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntityImpl;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.protocol.rewriter.BlockEntityRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

import java.util.function.UnaryOperator;

public class ChiseledBookshelfBlockEntityRewriter implements BlockEntityRewriter.Rewriter {

    @Override
    public BlockEntity toJava(final UserConnection user, final BedrockBlockEntity bedrockBlockEntity) {
        final CompoundTag bedrockTag = bedrockBlockEntity.tag();
        final CompoundTag javaTag = new CompoundTag();

        if (bedrockTag.get("Items") instanceof ListTag<?> items && CompoundTag.class.equals(items.getElementType())) {
            final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
            javaTag.put("Items", rewriteBooks((ListTag<CompoundTag>) items, itemRewriter::javaItem));
        }
        this.copy(bedrockTag, javaTag, "LastInteractedSlot", "last_interacted_slot", IntTag.class);

        return new BlockEntityImpl(bedrockBlockEntity.packedXZ(), bedrockBlockEntity.y(), -1, javaTag);
    }

    /**
     * Bedrock saves all six shelf slots in order and writes Slot 0 into each entry, with "minecraft:air" for an empty
     * slot. The list position is the slot, so Java receives each book with its position and no empty entries.
     */
    static ListTag<CompoundTag> rewriteBooks(final ListTag<CompoundTag> bedrockItems, final UnaryOperator<CompoundTag> javaItem) {
        final ListTag<CompoundTag> javaItems = new ListTag<>(CompoundTag.class);
        for (int slot = 0; slot < bedrockItems.size(); slot++) {
            final CompoundTag item = javaItem.apply(bedrockItems.get(slot));
            if (item != null) {
                item.put("Slot", new ByteTag((byte) slot));
                javaItems.add(item);
            }
        }
        return javaItems;
    }

}
