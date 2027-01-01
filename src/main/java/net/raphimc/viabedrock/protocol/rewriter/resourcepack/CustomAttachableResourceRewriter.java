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
package net.raphimc.viabedrock.protocol.rewriter.resourcepack;

import com.viaversion.viaversion.api.minecraft.item.data.ItemModel;
import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.pistonmaster.cubeconverter.converter.ItemExportOptions;
import net.pistonmaster.cubeconverter.model.impl.bedrock.BedrockGeometryModel;
import net.pistonmaster.cubeconverter.model.impl.java.JavaItemModel;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.definition.AttachableDefinitions;
import net.raphimc.viabedrock.api.util.StringUtil;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class CustomAttachableResourceRewriter extends ItemModelResourceRewriter {

    private static final String SUB_FOLDER = "attachables";

    public static ItemModel getItemModel(final String attachableIdentifier) {
        return new ItemModel(Key.of("viabedrock", SUB_FOLDER + '/' + StringUtil.makeIdentifierValueSafe(attachableIdentifier)));
    }

    public CustomAttachableResourceRewriter() {
        super(SUB_FOLDER);
    }

    @Override
    public void submitTasks(final ResourcePackStorage resourcePackStorage, final Consumer<Supplier<Content>> submitter) {
        for (AttachableDefinitions.AttachableDefinition attachableDefinition : resourcePackStorage.getAttachables().attachables().values()) {
            submitter.accept(() -> this.handleAttachableDefinition(resourcePackStorage, attachableDefinition));
        }
    }

    private Content handleAttachableDefinition(final ResourcePackStorage resourcePackStorage, final AttachableDefinitions.AttachableDefinition attachableDefinition) {
        final ItemModelContent javaContent = new ItemModelContent(attachableDefinition.identifier());
        final var resources = attachableDefinition.attachableData().resources();
        for (String bedrockPath : resources.textures().values()) {
            for (ResourcePack pack : resourcePackStorage.getPackStackTopToBottom()) {
                final Content.LazyImage texture = pack.content().getShortnameImage(bedrockPath);
                if (texture != null) {
                    javaContent.putPngImage("assets/viabedrock/textures/" + this.getJavaTexturePath(bedrockPath) + ".png", texture);
                    break;
                }
            }
        }
        for (Map.Entry<String, String> modelEntry : resources.geometries().entrySet()) {
            final BedrockGeometryModel bedrockGeometry = resourcePackStorage.getModels().getEntityModel(modelEntry.getValue());
            if (bedrockGeometry == null) {
                continue;
            }
            if (!resources.textures().containsKey(modelEntry.getKey())) {
                continue;
            }

            final String javaTexturePath = this.getJavaTexturePath(resources.textures().get(modelEntry.getKey()));
            final JavaItemModel itemModelData = bedrockGeometry.toJavaItemModel("viabedrock:" + javaTexturePath, ItemExportOptions.MODERN);
            final JsonObject itemModel = itemModelData.toJson();

            final JsonObject display = new JsonObject();
            final JsonArray scaling = new JsonArray();
            scaling.add(itemModelData.scale());
            scaling.add(itemModelData.scale());
            scaling.add(itemModelData.scale());

            final JsonObject value = new JsonObject();
            value.add("scale", scaling);

            display.add("firstperson_righthand", value);
            display.add("firstperson_lefthand", value);
            display.add("thirdperson_righthand", value);
            display.add("thirdperson_lefthand", value);
            display.add("head", value);
            display.add("gui", value);
            display.add("ground", value);
            display.add("fixed", value);

            itemModel.add("display", display);

            final String modelKey = attachableDefinition.identifier() + "_" + modelEntry.getKey();
            javaContent.putModel(modelKey, itemModel);
            resourcePackStorage.getConverterData().put("ca_" + attachableDefinition.identifier() + '_' + modelKey, true);
        }
        javaContent.generateItemDefinition();
        return javaContent;
    }

}
