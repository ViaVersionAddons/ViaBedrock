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
package net.raphimc.viabedrock.api.util;

import com.viaversion.nbt.tag.*;

public final class NbtUtil {

    public static Tag createTag(final Object obj) {
        if (obj instanceof Byte) {
            return new ByteTag((Byte) obj);
        } else if (obj instanceof Integer) {
            return new IntTag((Integer) obj);
        } else if (obj instanceof String) {
            return new StringTag((String) obj);
        } else if (obj instanceof Short) {
            return new ShortTag((Short) obj);
        } else {
            throw new IllegalArgumentException("Unknown value type: " + obj.getClass());
        }
    }

    private NbtUtil() {
    }

}
