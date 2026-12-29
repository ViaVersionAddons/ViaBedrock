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
package net.raphimc.viabedrock.api.resourcepack.definition;

import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class ParticleDefinitions {

    private final Map<String, ParticleDefinition> particles = new HashMap<>();

    public ParticleDefinitions(final ResourcePackStorage resourcePackStorage) {
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            for (String particlePath : pack.content().getFilesDeep("particles/", ".json")) {
                this.handle(pack, particlePath);
            }
            for (String particlePath : pack.content().getFilesDeep("__brarchive/particles/", ".json")) {
                this.handle(pack, particlePath);
            }
        }
    }

    private void handle(final ResourcePack pack, final String particlePath) {
        try {
            final JsonObject particleEffect = pack.content().getJson(particlePath).getAsJsonObject("particle_effect");
            final JsonObject description = particleEffect.getAsJsonObject("description");
            final String identifier = Key.namespaced(description.get("identifier").getAsString());
            final var render = description.get("basic_render_parameters");
            final var texture = render != null && render.isJsonObject() ? render.getAsJsonObject().get("texture") : null;
            this.particles.put(identifier, new ParticleDefinition(identifier,
                    texture != null && texture.isJsonPrimitive() ? texture.getAsString() : ""));
        } catch (final Throwable e) {
            System.err.println("Failed to load particle " + particlePath + ": " + e.getMessage());
            //ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse particle definition " + particlePath + " in pack " + pack.key(), e);
        }
    }

    public ParticleDefinition get(final String identifier) {
        return this.particles.get(identifier);
    }

    public Map<String, ParticleDefinition> particles() {
        return Collections.unmodifiableMap(this.particles);
    }

    public static class ParticleDefinition {

        private final String identifier;
        private final String fallback;

        public ParticleDefinition(final String identifier) {
            this(identifier, "");
        }

        public ParticleDefinition(final String identifier, final String texture) {
            this.identifier = identifier;
            this.fallback = classify(identifier, texture);
        }

        public String fallback() {
            return this.fallback;
        }

        // Classify once at pack load. Only use the local effect name and the
        // sprite basename, never the pack namespace or its directory names.
        private static String classify(final String identifier, final String texture) {
            final int colon = identifier.indexOf(':');
            if (colon < 1 || identifier.startsWith("minecraft:") || identifier.length() > 256) {
                return null;
            }
            final String sprite = texture.length() > 256 ? "" : texture.substring(texture.lastIndexOf('/') + 1);
            final String names = sprite + " " + identifier.substring(colon + 1);
            String trail = null;
            for (String word : names.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (word.endsWith("paw") || word.endsWith("paws") || word.endsWith("pawprint")) {
                    return "minecraft:heart_particle";
                }
                switch (word) {
                    case "ice", "icicle", "icicles", "snow", "snowflake", "snowflakes", "snowball", "frost" -> {
                        return "minecraft:snowflake_particle";
                    }
                    case "heart", "hearts", "love" -> {
                        return "minecraft:heart_particle";
                    }
                    case "aurora", "glow", "glowing", "halo", "hexagon", "neon" -> {
                        return "minecraft:glow_particle";
                    }
                    case "shine", "glimmer", "glitter", "twinkle", "sparkle", "sparkles", "star", "stars" -> {
                        return "minecraft:endrod";
                    }
                    case "smoke" -> {
                        return "minecraft:basic_smoke_particle";
                    }
                    case "fire", "flame", "flames" -> {
                        return "minecraft:basic_flame_particle";
                    }
                    case "bubble", "bubbles" -> {
                        return "minecraft:basic_bubble_particle";
                    }
                    case "splash" -> {
                        return "minecraft:water_splash_particle";
                    }
                    case "lightning", "electric", "spark", "sparks" -> {
                        return "minecraft:electric_spark_particle";
                    }
                    case "trail", "trails" -> trail = "minecraft:endrod";
                }
            }
            return trail;
        }

        public String identifier() {
            return this.identifier;
        }

    }

}
