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
package net.raphimc.viabedrock.api.model.container;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.EnchantOption;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.api.util.PacketFactory;

public final class EnchantingContainer extends Container {

    private static final int INPUT = 0;
    private static final int LAPIS = 1;

    private EnchantOption[] options = new EnchantOption[0];

    public EnchantingContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.ENCHANTMENT, title, position, 2, "enchanting_table");
    }

    public void setOptions(final EnchantOption[] options) {
        this.options = options;
    }

    public boolean enchant(final int offer) {
        if (offer < 0 || offer >= 3 || offer >= this.options.length) {
            return false;
        }
        final EnchantOption option = this.options[offer];
        if (this.options[offer] == null || this.options[offer].cost() <= 0) {
            return false;
        }

        final BedrockItem input = this.getItem(INPUT);
        final BedrockItem lapis = this.getItem(LAPIS);
        if (input.isEmpty() || lapis.isEmpty() || lapis.amount() < offer + 1) {
            return false;
        }

        final ItemRewriter items = this.user.get(ItemRewriter.class);
        final boolean book = "minecraft:book".equals(items.getItems().inverse().get(input.identifier()));
        final String resultId = book ? "minecraft:enchanted_book" : items.getItems().inverse().get(input.identifier());
        final BedrockItem result = this.enchanted(input, resultId, option, offer);

        // Consume items
        this.setItem(INPUT, result);
        if (lapis.amount() > offer + 1) {
            final BedrockItem remaining = lapis.copy();
            remaining.setAmount(lapis.amount() - (offer + 1));
            this.setItem(LAPIS, remaining);
        } else {
            this.setItem(LAPIS, BedrockItem.empty());
        }

        // Send updated container content to Java
        PacketFactory.sendJavaContainerSetContent(this.user, this);
        return true;
    }

    private BedrockItem enchanted(final BedrockItem input, final String resultId, final EnchantOption option, final int offer) {
        final int resultIdentifier = this.user.get(ItemRewriter.class).getItems().get(resultId);
        final BedrockItem result = new BedrockItem(resultIdentifier);
        final CompoundTag tag = input.tag() != null ? input.tag().copy() : new CompoundTag();
        final ListTag<CompoundTag> enchantments = new ListTag<>(CompoundTag.class);
        for (EnchantOption.Enchant enchant : option.enchants()) {
            final CompoundTag entry = new CompoundTag();
            entry.putShort("id", (short) enchant.type());
            entry.putShort("lvl", (short) enchant.level());
            enchantments.add(entry);
        }
        tag.put("ench", enchantments);
        result.setTag(tag);
        result.setAmount(1);
        return result;
    }

}
