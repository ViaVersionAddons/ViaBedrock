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
import net.pistonmaster.cubeconverter.converter.ItemExportOptions;
import net.pistonmaster.cubeconverter.data.bedrock.BedrockAttachableData;
import net.pistonmaster.cubeconverter.model.impl.bedrock.BedrockGeometryModel;
import net.pistonmaster.cubeconverter.model.impl.java.JavaItemModel;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.util.StringUtil;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.HashSet;
import java.util.Set;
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
        for (BedrockAttachableData attachableDefinition : resourcePackStorage.resources().attachables().values()) {
            submitter.accept(() -> this.handleAttachableDefinition(resourcePackStorage, attachableDefinition));
        }
    }

    private Content handleAttachableDefinition(final ResourcePackStorage resourcePackStorage, final BedrockAttachableData attachableDefinition) {
        final ItemModelContent javaContent = new ItemModelContent(attachableDefinition.identifier());
        final Set<String> exportedTextures = new HashSet<>();
        for (final var resolved : resourcePackStorage.resources().matchingModels(attachableDefinition)) {
            final String javaTexturePath = this.getJavaTexturePath(resolved.texture());
            if (!exportedTextures.contains(resolved.texture())) {
                final Content.LazyImage texture = resourcePackStorage.texture(resolved.texture());
                if (texture == null) {
                    continue;
                }
                javaContent.putPngImage("assets/viabedrock/textures/" + javaTexturePath + ".png", texture);
                exportedTextures.add(resolved.texture());
            }

            final BedrockGeometryModel bedrockGeometry = resolved.model();
            final JavaItemModel itemModelData = bedrockGeometry.toJavaItemModel("viabedrock:" + javaTexturePath, ItemExportOptions.MODERN);
            final JsonObject itemModel = itemModelData.toJsonWithDisplayScale();

            final String modelKey = resolved.binding().geometry();
            javaContent.putModel(modelKey, itemModel);
            resourcePackStorage.getConverterData().put("ca_" + attachableDefinition.identifier() + '_' + modelKey, true);
        }
        if (!exportedTextures.isEmpty()) {
            javaContent.generateItemDefinition();
        }
        return javaContent;
    }

}
