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
package net.raphimc.viabedrock.protocol.types.item;

import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemDescriptorType;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.regex.Pattern;

public class NetworkItemDescriptorType extends Type<ItemDescriptor> {

    private static final Pattern AUX_SUFFIX = Pattern.compile(":[0-9]+$");
    private final ItemRewriter itemRewriter;

    public NetworkItemDescriptorType(final ItemRewriter itemRewriter) {
        super(ItemDescriptor.class);
        this.itemRewriter = itemRewriter;
    }

    @Override
    public ItemDescriptor read(final ByteBuf buffer) {
        final int typeValue = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
        ItemDescriptorType type = ItemDescriptorType.getByValue(typeValue);
        final ItemDescriptor descriptor;

        if (type != ItemDescriptorType.Empty) {
            final String desc = BedrockTypes.STRING.read(buffer);
            switch (desc) {
                case "empty" -> type = ItemDescriptorType.Empty;
                case "name" -> type = ItemDescriptorType.ItemName;
                case "item_tag" -> type = ItemDescriptorType.ItemTag;
                case "molang" -> type = ItemDescriptorType.Molang;
                default -> throw new IllegalStateException("Invalid item descriptor type: " + desc + " (" + typeValue + ")");
            }
        }

        switch (type) {
            case Empty -> {
                BedrockTypes.VAR_INT.read(buffer); // aux
                descriptor = new ItemDescriptor.InvalidDescriptor();
            }
            case ItemName -> {
                String id = BedrockTypes.STRING.read(buffer);
                id = AUX_SUFFIX.matcher(id).replaceFirst("");
                final int aux = BedrockTypes.VAR_INT.read(buffer);
                final int bedrockId = this.itemRewriter.getItems().get(id);
                descriptor = new ItemDescriptor.DefaultDescriptor(bedrockId, aux);
            }
            case Molang -> {
                final String molang = BedrockTypes.STRING.read(buffer);
                final int molangVersion = BedrockTypes.SHORT_LE.read(buffer);
                descriptor = new ItemDescriptor.MolangDescriptor(molang, molangVersion);
            }
            case ItemTag -> {
                final String tag = BedrockTypes.STRING.read(buffer);
                BedrockTypes.VAR_INT.read(buffer); // aux
                descriptor = new ItemDescriptor.ItemTagDescriptor(tag);
            }
            default -> throw new IllegalStateException("Invalid item descriptor type");
        }

        final int amount = BedrockTypes.VAR_INT.read(buffer);
        return descriptor.withAmount(amount);
    }

    @Override
    public void write(final ByteBuf buffer, final ItemDescriptor value) {

    }

}
