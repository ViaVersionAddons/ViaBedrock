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
package net.raphimc.viabedrock.api.resourcepack;

import net.pistonmaster.cubeconverter.codec.CodecException;
import net.pistonmaster.cubeconverter.codec.FormatVersion;
import net.pistonmaster.cubeconverter.io.BedrockPackIO;
import net.pistonmaster.cubeconverter.resource.BedrockResourcePack;
import net.pistonmaster.cubeconverter.resource.PackManifest;
import net.pistonmaster.cubeconverter.resource.PackManifestReader;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public class ResourcePack {

    private final Content content;
    private final BedrockResourcePack<byte[]> pack;

    public ResourcePack(Content content) {
        try {
            if (!hasRootManifest(content)) {
                // CDN packs are allowed to contain a single .zip file at the root
                final List<String> files = content.files();
                if (files.size() == 1 && files.get(0).endsWith(".zip")) {
                    content = new ZipContent(content.get(files.get(0)));
                }
            }
            this.pack = BedrockResourcePack.open(content, Content::decodeJson);
            final int formatVersion = this.pack.manifest().formatVersion();
            if (formatVersion < 1 || formatVersion > 3) {
                throw new IllegalStateException("Unsupported format version: " + formatVersion);
            }
            // Preserve a caller's existing selection and storage behavior when no directory needs stripping.
            this.content = hasRootManifest(content) ? content : Content.of(this.pack.files());
        } catch (final Throwable e) {
            throw new RuntimeException("Failed to parse resource pack", e);
        }
    }

    private ResourcePack(final ResourcePack source, final Content content) {
        this.pack = source.pack;
        this.content = content;
    }

    private static boolean hasRootManifest(final Content content) {
        return content.contains("manifest.json") || content.contains("pack_manifest.json");
    }

    /** An empty name requests automatic selection. Other names must match a declared folder. */
    public boolean hasSubpack(final String subpackName) {
        return this.pack.hasSubpack(subpackName);
    }

    public boolean hasSubpacks() {
        return !this.pack.subpacks().isEmpty();
    }

    public boolean supportsCurrentEngine() {
        try {
            return this.pack.manifest().supportsEngine(FormatVersion.parse(ProtocolConstants.BEDROCK_VERSION_NAME));
        } catch (final CodecException invalidVersion) {
            // PackResources reports malformed optional metadata during indexing.
            return true;
        }
    }

    /** The login memory tier and the manifest performance tier use different scales. */
    public ResourcePack selectSubpack(final String subpackName) {
        return new ResourcePack(this, Content.of(this.pack.selectForDevice(subpackName, PackManifestReader.MAX_PERFORMANCE_TIER)));
    }

    public void decryptContent(final byte[] contentKey, final String expectedContentId) {
        try {
            BedrockPackIO.decrypt(this.content, contentKey, expectedContentId,
                    path -> ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing resource pack file: " + path));
        } catch (final IOException e) {
            throw new IllegalStateException("Failed to decrypt content", e);
        }
    }

    public boolean isContentEncrypted() {
        return BedrockPackIO.encrypted(this.content);
    }

    public PackManifest.Id key() {
        return this.pack.id();
    }

    public UUID id() {
        return this.pack.id().uuid();
    }

    public String version() {
        return this.pack.id().version();
    }

    public String name() {
        return this.pack.manifest().name();
    }

    public Content content() {
        return this.content;
    }

    public PackManifest manifest() {
        return this.pack.graph();
    }

}
