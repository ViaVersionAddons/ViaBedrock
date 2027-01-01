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
package net.raphimc.viabedrock.test;

import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import net.raphimc.viabedrock.tool.ToolArgs;
import net.raphimc.viabedrock.tool.ToolPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class ResourcePackConverterTest {

    public static void main(final String[] args) throws Throwable {
        final ToolArgs toolArgs = ToolArgs.parse(args);
        final Path input = Path.of(toolArgs.require("input", "Pass the .mcpack which should be converted, for example --input=run/input.mcpack"));
        final Path output = toolArgs.path("output", ToolPaths.PROJECT_ROOT.resolve("run/converted_pack.zip"));

        long start = System.currentTimeMillis();
        final byte[] bytes = Files.readAllBytes(input);
        System.out.println("Reading took " + (System.currentTimeMillis() - start) + "ms");

        start = System.currentTimeMillis();
        final ResourcePack resourcePack = new ResourcePack(new ZipContent(bytes));

        final ResourcePackStorage resourcePackStorage = new ResourcePackStorage(List.of(resourcePack));
        System.out.println("Preparation took " + (System.currentTimeMillis() - start) + "ms");

        start = System.currentTimeMillis();
        final Content javaContent = ResourcePackRewriter.bedrockToJava(resourcePackStorage);
        System.out.println("Conversion took " + (System.currentTimeMillis() - start) + "ms");

        start = System.currentTimeMillis();
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.write(output, javaContent.toZip());
        System.out.println("Writing took " + (System.currentTimeMillis() - start) + "ms");
        System.out.println("Wrote " + output);
    }

    private ResourcePackConverterTest() {
    }

}
