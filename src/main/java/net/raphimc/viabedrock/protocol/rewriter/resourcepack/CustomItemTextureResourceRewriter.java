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

import com.viaversion.viaversion.api.minecraft.item.data.ItemModel;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.pistonmaster.cubeconverter.resource.TextureAtlas;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.util.StringUtil;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class CustomItemTextureResourceRewriter extends ItemModelResourceRewriter {

    private static final String SUB_FOLDER = "item_textures";

    public static final ItemModel EMPTY_ICON = new ItemModel(Key.of("viabedrock", "empty_icon"));
    private static final ItemModel MISSING_ICON = new ItemModel(Key.of("viabedrock", "missing_icon"));

    public static ItemModel getItemModel(final ResourcePackStorage storage, final String itemTextureName, final int variant) {
        if (!storage.resources().itemTextures().containsKey(itemTextureName)) {
            return EMPTY_ICON;
        }
        if (!storage.getConverterData().containsKey(variantKey(itemTextureName, variant))) {
            return MISSING_ICON;
        }
        return new ItemModel(Key.of("viabedrock", SUB_FOLDER + '/' + StringUtil.makeIdentifierValueSafe(itemTextureName)));
    }

    private static String variantKey(final String name, final int variant) {
        return "it_" + variant + '_' + name;
    }

    public CustomItemTextureResourceRewriter() {
        super(SUB_FOLDER);
    }

    @Override
    public void submitTasks(final ResourcePackStorage resourcePackStorage, final Consumer<Supplier<Content>> submitter) {
        submitter.accept(CustomItemTextureResourceRewriter::fallbackIcons);
        for (Map.Entry<String, TextureAtlas.Tile> entry : resourcePackStorage.resources().itemTextures().entrySet()) {
            submitter.accept(() -> this.handleItemTextureDefinitions(resourcePackStorage, entry.getKey(), entry.getValue()));
        }
    }

    private static Content fallbackIcons() {
        final Content content = new InMemoryContent();
        content.putString("assets/viabedrock/items/empty_icon.json", """
                {"model":{"type":"minecraft:empty"}}
                """);
        content.putString("assets/viabedrock/items/missing_icon.json", """
                {"model":{"type":"minecraft:model","model":"viabedrock:item/missing_icon"}}
                """);
        content.putString("assets/viabedrock/models/item/missing_icon.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"viabedrock:item/missing_icon"}}
                """);
        final BufferedImage checker = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                checker.setRGB(x, y, (x < 8) == (y < 8) ? 0xFFFF00FF : 0xFF000000);
            }
        }
        content.putPngImage("assets/viabedrock/textures/item/missing_icon.png", checker);
        return content;
    }

    private Content handleItemTextureDefinitions(final ResourcePackStorage resourcePackStorage, final String name, final TextureAtlas.Tile itemTextureDefinitions) {
        final ItemModelContent javaContent = new ItemModelContent(name);
        for (int i = 0; i < itemTextureDefinitions.textures().groups().size(); i++) {
            final String texturePath = itemTextureDefinitions.path(i);
            if (texturePath == null || !javaContent.copyTexture(resourcePackStorage, texturePath)) {
                continue;
            }
            final JsonObject itemModel = new JsonObject();
            itemModel.addProperty("parent", "minecraft:item/generated");
            final JsonObject layer0 = new JsonObject();
            layer0.addProperty("layer0", "viabedrock:" + this.getJavaTexturePath(texturePath));
            itemModel.add("textures", layer0);
            javaContent.putModel(String.valueOf(i), itemModel);
            resourcePackStorage.getConverterData().put(variantKey(name, i), true);
        }
        javaContent.generateItemDefinition();
        return javaContent;
    }

}
