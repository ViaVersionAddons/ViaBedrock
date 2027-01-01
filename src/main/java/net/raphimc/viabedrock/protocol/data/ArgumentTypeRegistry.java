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
package net.raphimc.viabedrock.protocol.data;

import com.mojang.brigadier.arguments.*;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import net.raphimc.viabedrock.api.brigadier.*;
import net.raphimc.viabedrock.protocol.BedrockProtocol;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

public final class ArgumentTypeRegistry {

    private static final Map<Class<? extends ArgumentType<?>>, ArgumentTypeMapping> ARGUMENT_TYPES = new HashMap<>();
    private static final Map<StringArgumentType.StringType, ArgumentTypeMapping> STRING_TYPES = new EnumMap<>(StringArgumentType.StringType.class);

    public static void init() {
        if (!ARGUMENT_TYPES.isEmpty() || !STRING_TYPES.isEmpty()) {
            throw new IllegalStateException("Argument types already initialized");
        }

        register(BoolArgumentType.class, "minecraft:bool", null);
        register(FloatArgumentType.class, "minecraft:float", (wrapper, argumentType) -> {
            final boolean hasMin = argumentType.getMinimum() != -Float.MAX_VALUE;
            final boolean hasMax = argumentType.getMaximum() != Float.MAX_VALUE;
            final byte flags = (byte) ((hasMin ? 1 : 0) | (hasMax ? 2 : 0));
            wrapper.write(Types.BYTE, flags); // flags
            if (hasMin) {
                wrapper.write(Types.FLOAT, argumentType.getMinimum()); // min value
            }
            if (hasMax) {
                wrapper.write(Types.FLOAT, argumentType.getMaximum()); // max value
            }
        });
        register(DoubleArgumentType.class, "minecraft:double", (wrapper, argumentType) -> {
            final boolean hasMin = argumentType.getMinimum() != -Double.MAX_VALUE;
            final boolean hasMax = argumentType.getMaximum() != Double.MAX_VALUE;
            final byte flags = (byte) ((hasMin ? 1 : 0) | (hasMax ? 2 : 0));
            wrapper.write(Types.BYTE, flags); // flags
            if (hasMin) {
                wrapper.write(Types.DOUBLE, argumentType.getMinimum()); // min value
            }
            if (hasMax) {
                wrapper.write(Types.DOUBLE, argumentType.getMaximum()); // max value
            }
        });
        register(IntegerArgumentType.class, "minecraft:integer", (wrapper, argumentType) -> {
            final boolean hasMin = argumentType.getMinimum() != Integer.MIN_VALUE;
            final boolean hasMax = argumentType.getMaximum() != Integer.MAX_VALUE;
            final byte flags = (byte) ((hasMin ? 1 : 0) | (hasMax ? 2 : 0));
            wrapper.write(Types.BYTE, flags); // flags
            if (hasMin) {
                wrapper.write(Types.INT, argumentType.getMinimum()); // min value
            }
            if (hasMax) {
                wrapper.write(Types.INT, argumentType.getMaximum()); // max value
            }
        });
        register(LongArgumentType.class, "minecraft:long", (wrapper, argumentType) -> {
            final boolean hasMin = argumentType.getMinimum() != Long.MIN_VALUE;
            final boolean hasMax = argumentType.getMaximum() != Long.MAX_VALUE;
            final byte flags = (byte) ((hasMin ? 1 : 0) | (hasMax ? 2 : 0));
            wrapper.write(Types.BYTE, flags); // flags
            if (hasMin) {
                wrapper.write(Types.LONG, argumentType.getMinimum()); // min value
            }
            if (hasMax) {
                wrapper.write(Types.LONG, argumentType.getMaximum()); // max value
            }
        });
        // Since 26.4 each string mode is its own argument type
        STRING_TYPES.put(StringArgumentType.StringType.SINGLE_WORD, mapping("minecraft:word", null));
        STRING_TYPES.put(StringArgumentType.StringType.QUOTABLE_PHRASE, mapping("minecraft:quoted_string", null));
        STRING_TYPES.put(StringArgumentType.StringType.GREEDY_PHRASE, mapping("minecraft:greedy_string", null));
        register(EnumArgumentType.class, "minecraft:word", null);
        register(ValueArgumentType.class, "minecraft:angle", null);
        register(WildcardIntegerArgumentType.class, "minecraft:integer", (wrapper, argumentType) -> {
            wrapper.write(Types.BYTE, (byte) 0); // flags
        });
        register(OperatorArgumentType.class, "minecraft:operation", null);
        register(CompareOperatorArgumentType.class, "minecraft:word", null);
        register(TargetArgumentType.class, "minecraft:entity", (wrapper, argumentType) -> {
            wrapper.write(Types.BYTE, (byte) 0); // flags
        });
        register(IntegerRangeArgumentType.class, "minecraft:int_range", null);
        register(EquipmentSlotArgumentType.class, "minecraft:word", null);
        register(BlockPositionArgumentType.class, "minecraft:block_pos", null);
        register(PositionArgumentType.class, "minecraft:vec3", (wrapper, argumentType) -> {
            wrapper.write(Types.BOOLEAN, true); // center correct
        });
        register(JsonArgumentType.class, "minecraft:greedy_string", null);
        register(BlockStatesArgumentType.class, "minecraft:greedy_string", null);
    }

    public static ArgumentTypeMapping getArgumentTypeMapping(final ArgumentType<?> type) {
        final ArgumentTypeMapping value = type instanceof StringArgumentType stringType ? STRING_TYPES.get(stringType.getType()) : ARGUMENT_TYPES.get(type.getClass());
        if (value == null) {
            throw new IllegalArgumentException("Unknown argument type: " + type.getClass().getName());
        }

        return value;
    }

    private static <T extends ArgumentType<?>> void register(final Class<T> clazz, final String name, final BiConsumer<PacketWrapper, T> writer) {
        ARGUMENT_TYPES.put(clazz, mapping(name, writer));
    }

    private static <T extends ArgumentType<?>> ArgumentTypeMapping mapping(final String name, final BiConsumer<PacketWrapper, T> writer) {
        if (!BedrockProtocol.MAPPINGS.getJavaCommandArgumentTypes().containsKey(name)) {
            throw new IllegalArgumentException("Unknown java argument type: " + name);
        }

        return new ArgumentTypeMapping(BedrockProtocol.MAPPINGS.getJavaCommandArgumentTypes().get(name), (BiConsumer<PacketWrapper, ArgumentType<?>>) writer);
    }

    private ArgumentTypeRegistry() {
    }

    public record ArgumentTypeMapping(int id, BiConsumer<PacketWrapper, ArgumentType<?>> writer) {
    }

}
