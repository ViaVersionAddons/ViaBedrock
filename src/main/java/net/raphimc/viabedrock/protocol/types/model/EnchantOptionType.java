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
package net.raphimc.viabedrock.protocol.types.model;

import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.model.EnchantOption;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;

public class EnchantOptionType extends Type<EnchantOption> {

    // Bedrock groups the enchantments by when they are active: while equipped, while held and on the item itself
    private static final int ENCHANT_LISTS = 3;
    private static final int MAX_ENCHANTS = 128;

    public EnchantOptionType() {
        super(EnchantOption.class);
    }

    @Override
    public EnchantOption read(final ByteBuf buffer) {
        final int cost = buffer.readUnsignedByte();
        final int slotFlags = buffer.readIntLE();
        final List<EnchantOption.Enchant> enchants = new ArrayList<>();
        for (int list = 0; list < ENCHANT_LISTS; list++) {
            final int count = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
            if (count < 0 || count > MAX_ENCHANTS) {
                throw new IllegalArgumentException("Invalid enchantment count: " + count);
            }
            for (int i = 0; i < count; i++) {
                enchants.add(new EnchantOption.Enchant(BedrockTypes.UNSIGNED_VAR_INT.read(buffer), buffer.readUnsignedByte()));
            }
        }
        final String name = BedrockTypes.STRING.read(buffer);
        return new EnchantOption(cost, slotFlags, enchants, name, BedrockTypes.UNSIGNED_VAR_INT.read(buffer));
    }

    @Override
    public void write(final ByteBuf buffer, final EnchantOption value) {
        buffer.writeByte(value.cost());
        buffer.writeIntLE(value.slotFlags());
        // The list an enchantment came from isn't kept, as nothing depends on it
        BedrockTypes.UNSIGNED_VAR_INT.write(buffer, value.enchants().size());
        for (EnchantOption.Enchant enchant : value.enchants()) {
            BedrockTypes.UNSIGNED_VAR_INT.write(buffer, enchant.type());
            buffer.writeByte(enchant.level());
        }
        for (int list = 1; list < ENCHANT_LISTS; list++) {
            BedrockTypes.UNSIGNED_VAR_INT.write(buffer, 0);
        }
        BedrockTypes.STRING.write(buffer, value.name());
        BedrockTypes.UNSIGNED_VAR_INT.write(buffer, value.networkId());
    }

}
