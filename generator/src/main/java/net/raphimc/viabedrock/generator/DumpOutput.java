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
package net.raphimc.viabedrock.generator;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DumpOutput {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    public static final Path DIRECTORY = Path.of(System.getProperty("viabedrock.generator.output", "dumps"));

    private DumpOutput() {
    }

    public static void prepare() throws IOException {
        System.out.println("Preparing output directory..." + DIRECTORY.toAbsolutePath());
        Files.createDirectories(DIRECTORY);
        Files.deleteIfExists(DIRECTORY.resolve("registries.nbt"));
        Files.deleteIfExists(DIRECTORY.resolve("tags.nbt"));
    }

    public static void writeJson(final String name, final Object value) throws IOException {
        Files.writeString(DIRECTORY.resolve(name), GSON.toJson(value) + System.lineSeparator());
    }

    public static void writeNbt(final String name, final CompoundTag value) throws IOException {
        NbtIo.writeCompressed(value, DIRECTORY.resolve(name));
    }
}
