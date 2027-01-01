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
package net.raphimc.viabedrock.codegen.util;

import java.util.ArrayList;
import java.util.List;

public final class StringUtil {

    public static String indent(final String input) {
        return indent(input, 1);
    }

    public static String indent(final String input, final int level) {
        if (level <= 0) {
            return input;
        }
        if (input == null || input.isEmpty()) {
            return input;
        }
        return "    ".repeat(level) + input;
    }

    public static List<String> indent(final List<String> input) {
        return indent(input, 1);
    }

    public static List<String> indent(final List<String> input, final int level) {
        if (level <= 0) {
            return input;
        }
        if (input == null || input.isEmpty()) {
            return input;
        }
        final List<String> indented = new ArrayList<>(input.size());
        for (String line : input) {
            indented.add(indent(line, level));
        }
        return indented;
    }

    private StringUtil() {
    }

}
