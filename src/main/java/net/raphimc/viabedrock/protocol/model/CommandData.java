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
package net.raphimc.viabedrock.protocol.model;

import net.raphimc.viabedrock.protocol.data.enums.bedrock.CommandRegistry_HardNonTerminal;

import java.util.*;

public record CommandData(String name, String description, int flags, byte permission, EnumData alias, OverloadData[] overloads) {

    public static class EnumData {

        private final String name;
        private final Map<String, Set<Byte>> values;
        private final boolean soft;

        public EnumData(final String name, final Set<String> values, final boolean soft) {
            this.name = name;
            this.values = new HashMap<>();
            for (String value : values) {
                this.values.put(value, new HashSet<>());
            }
            this.soft = soft;
        }

        public String name() {
            return this.name;
        }

        public Map<String, Set<Byte>> values() {
            return this.values;
        }

        public void addValues(final Set<String> values) {
            for (String value : values) {
                this.values.put(value, new HashSet<>());
            }
        }

        public void removeValues(final Set<String> values) {
            for (String value : values) {
                this.values.remove(value);
            }
        }

        public boolean soft() {
            return this.soft;
        }

        @Override
        public boolean equals(final Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }
            final EnumData enumData = (EnumData) o;
            return this.soft == enumData.soft && Objects.equals(this.name, enumData.name) && Objects.equals(this.values, enumData.values);
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.name, this.values, this.soft);
        }

        @Override
        public String toString() {
            return "EnumData{"
                + "name='" + this.name + '\''
                + ", values=" + this.values
                + ", soft=" + this.soft
                + '}';
        }

    }

    public record SubCommandData(String name, Map<String, Integer> values) {

        public void addValues(final Map<String, Integer> values) {
            this.values.putAll(values);
        }

    }

    public record OverloadData(boolean chaining, CommandData.OverloadData.ParamData[] parameters) {

        public record ParamData(String name, boolean optional, short flags, CommandRegistry_HardNonTerminal type, EnumData enumData, SubCommandData subCommandData, String postfix) {
        }

    }

}
