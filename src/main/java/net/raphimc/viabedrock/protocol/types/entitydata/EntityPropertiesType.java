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
package net.raphimc.viabedrock.protocol.types.entitydata;

import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.libs.fastutil.ints.Int2IntMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2IntOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.model.EntityProperties;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

public class EntityPropertiesType extends Type<EntityProperties> {

    public EntityPropertiesType() {
        super("EntityProperties", EntityProperties.class);
    }

    @Override
    public EntityProperties read(final ByteBuf buffer) {
        final int intPropertiesLength = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(buffer);
        final Int2IntMap intProperties = new Int2IntOpenHashMap(intPropertiesLength);
        for (int i = 0; i < intPropertiesLength; i++) {
            final int index = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(buffer);
            final int value = BedrockTypes.VAR_INT.readPrimitive(buffer);
            intProperties.put(index, value);
        }
        final int floatPropertiesLength = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(buffer);
        final Int2ObjectMap<Float> floatProperties = new Int2ObjectOpenHashMap<>(floatPropertiesLength);
        for (int i = 0; i < floatPropertiesLength; i++) {
            final int index = BedrockTypes.UNSIGNED_VAR_INT.readPrimitive(buffer);
            final float value = BedrockTypes.FLOAT_LE.readPrimitive(buffer);
            floatProperties.put(index, (Float) value);
        }
        return new EntityProperties(intProperties, floatProperties);
    }

    @Override
    public void write(final ByteBuf buffer, final EntityProperties value) {
        BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(buffer, value.intProperties().size());
        for (Int2IntMap.Entry entry : value.intProperties().int2IntEntrySet()) {
            BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(buffer, entry.getIntKey());
            BedrockTypes.VAR_INT.writePrimitive(buffer, entry.getIntValue());
        }
        BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(buffer, value.floatProperties().size());
        for (Int2ObjectMap.Entry<Float> entry : value.floatProperties().int2ObjectEntrySet()) {
            BedrockTypes.UNSIGNED_VAR_INT.writePrimitive(buffer, entry.getIntKey());
            BedrockTypes.FLOAT_LE.writePrimitive(buffer, entry.getValue());
        }
    }

}
