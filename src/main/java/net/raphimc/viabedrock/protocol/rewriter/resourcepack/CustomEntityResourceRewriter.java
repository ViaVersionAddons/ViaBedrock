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
import com.viaversion.viaversion.util.Key;
import net.pistonmaster.cubeconverter.converter.ItemExportOptions;
import net.pistonmaster.cubeconverter.data.bedrock.controller.ModelBindings;
import net.pistonmaster.cubeconverter.model.impl.bedrock.BedrockGeometryModel;
import net.pistonmaster.cubeconverter.model.impl.java.JavaItemModel;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.definition.EntityDefinitions;
import net.raphimc.viabedrock.api.util.StringUtil;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class CustomEntityResourceRewriter extends ItemModelResourceRewriter {

    private static final String SUB_FOLDER = "entities";

    public static ItemModel getItemModel(final String entityIdentifier) {
        return new ItemModel(Key.of("viabedrock", SUB_FOLDER + '/' + StringUtil.makeIdentifierValueSafe(entityIdentifier)));
    }

    public CustomEntityResourceRewriter() {
        super(SUB_FOLDER);
    }

    @Override
    public void submitTasks(final ResourcePackStorage resourcePackStorage, final Consumer<Supplier<Content>> submitter) {
        for (EntityDefinitions.EntityDefinition entityDefinition : resourcePackStorage.getEntities().entities().values()) {
            submitter.accept(() -> this.handleEntityDefinition(resourcePackStorage, entityDefinition));
        }
    }

    private Content handleEntityDefinition(final ResourcePackStorage resourcePackStorage, final EntityDefinitions.EntityDefinition entityDefinition) {
        final ItemModelContent javaContent = new ItemModelContent(entityDefinition.identifier());
        final var resources = entityDefinition.entityData().resources();
        for (String bedrockPath : resources.textures().values()) {
            for (ResourcePack pack : resourcePackStorage.getPackStackTopToBottom()) {
                final Content.LazyImage texture = pack.content().getShortnameImage(bedrockPath);
                if (texture != null) {
                    javaContent.putPngImage("assets/viabedrock/textures/" + this.getJavaTexturePath(bedrockPath) + ".png", texture);
                    break;
                }
            }
        }
        for (ModelBindings.Binding binding : ModelBindings.collect(entityDefinition.entityData(), resourcePackStorage.getRenderControllers()::get)) {
            final BedrockGeometryModel geometry = resourcePackStorage.getModels().getEntityModel(resources.geometries().get(binding.geometry()));
            if (geometry == null) {
                continue;
            }

            final String modelKey = binding.geometry() + "_" + binding.texture();
            final String texture = resources.textures().get(binding.texture());
            final JavaItemModel itemModel = geometry.toJavaItemModel("viabedrock:" + this.getJavaTexturePath(texture), ItemExportOptions.MODERN);
            javaContent.putModel(modelKey, itemModel.toJson());
            resourcePackStorage.getConverterData().put("ce_" + entityDefinition.identifier() + '_' + modelKey + "_scale", itemModel.scale());
        }
        javaContent.generateItemDefinition();
        return javaContent;
    }

}
