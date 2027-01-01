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
package net.raphimc.viabedrock.protocol.types.array;

import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.api.type.TypeConverter;
import io.netty.buffer.ByteBuf;

import java.lang.reflect.Array;

public class ArrayType<T> extends Type<T[]> {

    private final Type<T> elementType;
    private final Type<? extends Number> lengthType;

    public ArrayType(final Type<T> type, final Type<? extends Number> lengthType) {
        super(type.getTypeName() + " " + lengthType.getTypeName() + "Array", (Class<T[]>) com.viaversion.viaversion.api.type.types.ArrayType.getArrayClass(type.getOutputClass()));
        if (!(lengthType instanceof TypeConverter)) {
            throw new IllegalArgumentException("Length type must be a TypeConverter<? extends Number>");
        }
        this.elementType = type;
        this.lengthType = lengthType;
    }

    @Override
    public T[] read(final ByteBuf buffer) {
        final int length = this.lengthType.read(buffer).intValue();
        final T[] array = (T[]) Array.newInstance(this.elementType.getOutputClass(), length);

        for (int i = 0; i < length; i++) {
            array[i] = this.elementType.read(buffer);
        }
        return array;
    }

    @Override
    public void write(final ByteBuf buffer, final T[] value) {
        final Type<Number> lengthType = (Type<Number>) this.lengthType;
        lengthType.write(buffer, ((TypeConverter<Number>) lengthType).from(value.length));
        for (T v : value) {
            this.elementType.write(buffer, v);
        }
    }

}
