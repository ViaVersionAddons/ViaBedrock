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
package net.raphimc.viabedrock.protocol.rewriter.resourcepack;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.pistonmaster.cubeconverter.resource.BitmapFont;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

// https://wiki.bedrock.dev/concepts/emojis
public class GlyphSheetResourceRewriter implements ResourcePackRewriter.Rewriter {

    @Override
    public void submitTasks(final ResourcePackStorage resourcePackStorage, final Consumer<Supplier<Content>> submitter) {
        submitter.accept(() -> this.handleGlyphSheets(resourcePackStorage));
    }

    private Content handleGlyphSheets(final ResourcePackStorage resourcePackStorage) {
        final Content javaContent = new InMemoryContent();
        final JsonArray providers = new JsonArray();

        final var pages = resourcePackStorage.resources().glyphPages();
        for (int i = 0; i <= 0xFF; i++) {
            final var page = pages.get(i);
            if (page == null) {
                continue;
            }
            final Content.LazyImage image = Content.of(page.layer().files()).readableImage(page.path());
            if (image == null) {
                continue;
            }
            final BufferedImage bitmap = image.getImage();
            if (bitmap.getWidth() % 16 != 0 || bitmap.getHeight() % 16 != 0) {
                continue;
            }
            final String javaPath = page.path().toLowerCase(Locale.ROOT);
            javaContent.putPngImage("assets/viabedrock/textures/" + javaPath, image);
            final int glyphHeight = BitmapFont.glyphHeight(bitmap.getHeight());

            final JsonObject glyphPage = new JsonObject();
            providers.add(glyphPage);
            glyphPage.addProperty("type", "bitmap");
            glyphPage.addProperty("file", "viabedrock:" + javaPath);
            glyphPage.addProperty("ascent", glyphHeight / 2 + 5);
            glyphPage.addProperty("height", glyphHeight);
            final JsonArray chars = new JsonArray();
            glyphPage.add("chars", chars);
            BitmapFont.rows(i).forEach(chars::add);
        }

        if (!providers.isEmpty()) {
            final JsonObject defaultJson = new JsonObject();
            defaultJson.add("providers", providers);
            javaContent.putJson("assets/minecraft/font/default.json", defaultJson);
        }
        return javaContent;
    }

}
