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
package net.raphimc.viabedrock.api.resourcepack.content;

import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.GsonUtil;
import net.pistonmaster.cubeconverter.image.PackImage;
import net.pistonmaster.cubeconverter.io.BedrockPackIO;
import net.pistonmaster.cubeconverter.resource.LanguageFile;
import net.pistonmaster.cubeconverter.resource.PackFiles;
import net.pistonmaster.cubeconverter.resource.PackResources;
import net.pistonmaster.cubeconverter.resource.TextureSet;
import net.raphimc.viabedrock.api.util.JsonUtil;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Content implements PackFiles<byte[]> {

    private final Map<String, Map<String, String>> langCache = new ConcurrentHashMap<>();

    private final PackFiles<byte[]> files;

    public Content(final PackFiles<byte[]> files) {
        this.files = files;
    }

    public static Content of(final PackFiles<byte[]> files) {
        return files instanceof Content content ? content : new Content(files);
    }

    @Override
    public Content source() {
        final PackFiles<byte[]> source = this.files.source();
        return source == this.files ? this : of(source);
    }

    @Override
    public String selectedSubpack() {
        return this.files.selectedSubpack();
    }

    @Override
    public List<String> files() {
        return this.files.files();
    }

    @Override
    public boolean contains(final String path) {
        return this.files.contains(path);
    }

    @Override
    public byte[] get(final String path) {
        return this.files.get(path);
    }

    @Override
    public boolean put(final String path, final byte[] data) {
        this.langCache.remove(path);
        return this.files.put(path, data);
    }

    public String getString(final String path) {
        final byte[] bytes = this.get(path);
        if (bytes == null) {
            return null;
        }

        return new String(bytes, StandardCharsets.UTF_8);
    }

    public boolean putString(final String path, final String string) {
        return this.put(path, string.getBytes(StandardCharsets.UTF_8));
    }

    public Map<String, String> getLang(final String path) {
        return this.langCache.computeIfAbsent(path, key -> {
            final byte[] input = this.get(key);
            return input == null ? Map.of() : LanguageFile.parse(input).translations();
        });
    }

    public JsonObject getJson(final String path) {
        final String string = this.getString(path);
        if (string == null) {
            return null;
        }

        return decodeJson(string);
    }

    public static JsonObject decodeJson(final byte[] bytes) {
        return decodeJson(new String(bytes, StandardCharsets.UTF_8));
    }

    private static JsonObject decodeJson(final String string) {
        return GsonUtil.getGson().fromJson(string.trim(), JsonObject.class);
    }

    public JsonObject getSortedJson(final String path) {
        return JsonUtil.sort(this.getJson(path), Comparator.naturalOrder());
    }

    public boolean putJson(final String path, final JsonObject json) {
        return this.putString(path, GsonUtil.getGson().toJson(json));
    }

    /** The classic pipeline uses only the color channel of the winning texture set. */
    public static LazyImage textureSetColor(final PackResources resources, final String path) {
        final TextureSet.Resolved set = resources.textureSet(path);
        if (set == null) {
            return null;
        }
        if (set.definition().color() instanceof TextureSet.Image image) {
            final PackResources.Texture texture = set.texture(image);
            if (texture == null) {
                return null;
            }
            final String file = texture.path();
            final String name = file.endsWith(image.name()) ? file : file.substring(0, file.lastIndexOf('.'));
            return Content.of(texture.layer().files()).readableTexture(name, file);
        }

        final List<Integer> rgba = ((TextureSet.Uniform) set.definition().color()).channels();
        final BufferedImage pixel = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        pixel.setRGB(0, 0, rgba.get(3) << 24 | rgba.get(0) << 16 | rgba.get(1) << 8 | rgba.get(2));
        try {
            return new LazyImage(PackImage.png(pixel), "png");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public LazyImage readableTexture(final String name, final String file) {
        final LazyImage preferred = this.readableImage(file);
        if (preferred != null || name.equals(file)) {
            return preferred;
        }
        // An unreadable preferred format must not hide a usable sibling in the same pack.
        for (String extension : TEXTURE_EXTENSIONS) {
            final String candidate = name + "." + extension;
            if (!candidate.equals(file) && this.contains(candidate)) {
                final LazyImage image = this.readableImage(candidate);
                if (image != null) {
                    return image;
                }
            }
        }
        return null;
    }

    private LazyImage readableImage(final String path) {
        try {
            final LazyImage image = this.getImage(path);
            // PNG export preserves the original bytes, so it cannot validate the image for us.
            return image != null && image.getImage() != null ? image : null;
        } catch (final IllegalArgumentException | UncheckedIOException invalidImage) {
            return null;
        }
    }

    public LazyImage getShortnameImage(final String path) {
        final String fullPath = this.resolvePath(path, "png", "jpg", "tga");
        return fullPath == null ? null : this.getImage(fullPath);
    }

    public LazyImage getImage(final String path) {
        final byte[] bytes = this.get(path);
        if (bytes == null) {
            return null;
        }

        final String format = PackImage.format(path, bytes);
        return format == null ? null : new LazyImage(bytes, format);
    }

    public boolean putPngImage(final String path, final LazyImage image) {
        return this.put(path, image.getPngBytes());
    }

    public boolean putPngImage(final String path, final BufferedImage image) {
        try {
            return this.put(path, PackImage.png(image));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void putAll(final Content content) {
        for (String path : content.files()) {
            this.copyFrom(content, path, path);
        }
    }

    public void copyFrom(final Content content, final String sourcePath, final String targetPath) {
        this.put(targetPath, content.get(sourcePath));
    }

    public byte[] toZip() throws IOException {
        return BedrockPackIO.write(this);
    }

    public static class LazyImage {

        private final PackImage image;

        public LazyImage(final byte[] bytes, final String format) {
            this.image = new PackImage(bytes, format, Runtime.getRuntime().maxMemory() / Integer.BYTES);
        }

        public BufferedImage getImage() {
            try {
                return this.image.image();
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public byte[] getPngBytes() {
            return this.getPngBytes(false);
        }

        public byte[] getPngBytes(final boolean forceWrite) {
            try {
                return this.image.png(forceWrite);
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }

    }

}
