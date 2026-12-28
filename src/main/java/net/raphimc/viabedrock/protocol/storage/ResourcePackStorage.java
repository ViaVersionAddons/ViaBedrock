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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StorableObject;
import net.pistonmaster.cubeconverter.resource.LanguageTable;
import net.pistonmaster.cubeconverter.resource.PackManifest;
import net.pistonmaster.cubeconverter.resource.PackResources;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class ResourcePackStorage implements StorableObject {

    private final Set<ResourcePack> packStackBottomToTop = Collections.newSetFromMap(new LinkedHashMap<>(128, 0.75F, true));
    private final Set<ResourcePack> packStackTopToBottom = Collections.newSetFromMap(new LinkedHashMap<>(128, 0.75F, false));

    private boolean loadedOnJavaClient;
    private final Map<String, Object> converterData = new ConcurrentHashMap<>();

    private final PackResources resources;

    public ResourcePackStorage(final List<ResourcePack> resourcePacksTopToBottom) {
        final List<ResourcePack> vanilla = BedrockProtocol.MAPPINGS.getBedrockVanillaResourcePacks();
        if (vanilla != null) {
            this.packStackBottomToTop.addAll(vanilla);
        }
        final List<ResourcePack> ordered = PackManifest.orderTopToBottom(resourcePacksTopToBottom, ResourcePack::manifest);
        for (int i = ordered.size() - 1; i >= 0; i--) {
            this.packStackBottomToTop.add(ordered.get(i));
        }
        final List<ResourcePack> reversed = new ArrayList<>(this.packStackBottomToTop);
        Collections.reverse(reversed);
        this.packStackTopToBottom.addAll(reversed);

        this.resources = new PackResources(this.packStackBottomToTop.stream()
                .map(pack -> new PackResources.Layer(pack.key().toString(), pack.content())).toList(),
                ProtocolConstants.BEDROCK_VERSION_NAME, problem -> ViaBedrock.getPlatform().getLogger().log(Level.WARNING,
                "Failed to read " + problem.path() + " in pack " + problem.pack(), problem.cause()));
    }

    public Collection<ResourcePack> getPackStackBottomToTop() {
        return this.packStackBottomToTop;
    }

    public Collection<ResourcePack> getPackStackTopToBottom() {
        return this.packStackTopToBottom;
    }

    public boolean isLoadedOnJavaClient() {
        return this.loadedOnJavaClient;
    }

    public void setLoadedOnJavaClient() {
        this.loadedOnJavaClient = true;
    }

    public Map<String, Object> getConverterData() {
        return this.converterData;
    }

    public Content.LazyImage texture(final String path) {
        if (this.resources.textureSets().get(path) != null) {
            return Content.textureSetColor(this.resources, path);
        }
        return this.resources.texture(path, (layer, file) -> Content.of(layer.files()).readableImage(file));
    }

    public PackResources resources() {
        return this.resources;
    }

    public LanguageTable getTexts() {
        return this.resources.language("en_US");
    }

}
