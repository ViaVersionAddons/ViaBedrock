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
package net.raphimc.viabedrock.protocol.data;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.definition.BiomeDefinitions;
import net.raphimc.viabedrock.api.resourcepack.definition.FogDefinitions;
import net.raphimc.viabedrock.api.util.MathUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.Dimension;
import net.raphimc.viabedrock.protocol.data.generated.java.RegistryKeys;
import net.raphimc.viabedrock.protocol.model.DimensionDefinition;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.awt.*;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public final class JavaRegistries {

    private static final int BEDROCK_DEFAULT_WATER_COLOR = 4501493;
    private static final int JAVA_DEFAULT_FOG_COLOR = 12638463;

    public static CompoundTag createJavaRegistries(final GameSessionStorage gameSession, final ResourcePackStorage resourcePackStorage) {
        final CompoundTag registries = BedrockProtocol.MAPPINGS.getJavaRegistries().copy();

        registries.put(RegistryKeys.WORLDGEN_BIOME, buildJavaBiomeRegistry(gameSession.getBedrockBiomeDefinitions(), resourcePackStorage));
        modifyDimensionRegistry(gameSession, registries.getCompoundTag(RegistryKeys.DIMENSION_TYPE));
        registries.remove(RegistryKeys.DIALOG); // Not needed
        registries.remove(RegistryKeys.TEST_INSTANCE); // Not needed
        registries.remove(RegistryKeys.CHAT_TYPE); // Not needed
        registries.remove(RegistryKeys.TEST_ENVIRONMENT); // Not needed

        return registries;
    }

    private static void modifyDimensionRegistry(final GameSessionStorage gameSession, final CompoundTag dimensionRegistry) {
        dimensionRegistry.remove("minecraft:overworld_caves");
        if (gameSession.getBedrockVanillaVersion().isLowerThan("1.18.0")) {
            dimensionRegistry.getCompoundTag(Dimension.OVERWORLD.getKey()).putInt("min_y", 0);
            dimensionRegistry.getCompoundTag(Dimension.OVERWORLD.getKey()).putInt("height", 256);
            dimensionRegistry.getCompoundTag(Dimension.OVERWORLD.getKey()).putInt("logical_height", 256);
        }
        for (Map.Entry<String, DimensionDefinition> entry : gameSession.getBedrockDimensionDefinitions().entrySet()) {
            applyDimensionDefinition(dimensionRegistry.getCompoundTag(entry.getKey()), entry.getValue());
        }
    }

    static void applyDimensionDefinition(final CompoundTag dimensionTag, final DimensionDefinition definition) {
        dimensionTag.putInt("min_y", definition.minimumY());
        dimensionTag.putInt("height", definition.height());
        dimensionTag.putInt("logical_height", definition.height());
        CompoundTag attributes = dimensionTag.getCompoundTag("attributes");
        if (attributes == null) {
            attributes = new CompoundTag();
            dimensionTag.put("attributes", attributes);
        }
        attributes.putFloat("minecraft:visual/cloud_height", definition.cloudHeight());
        if (!definition.renderClouds()) {
            // Java's day timeline multiplies cloud color, preserving zero alpha.
            attributes.putString("minecraft:visual/cloud_color", "#00ffffff");
        }
    }

    private static CompoundTag buildJavaBiomeRegistry(final CompoundTag biomeDefinitions, final ResourcePackStorage resourcePackStorage) {
        final CompoundTag javaBiomes = new CompoundTag();
        javaBiomes.put("minecraft:the_void", getTheVoidBiome());

        final Map<String, Object> foliageColor = BedrockProtocol.MAPPINGS.getBedrockToJavaBiomeExtraData().get("foliage_color");
        final Map<String, Object> grassColor = BedrockProtocol.MAPPINGS.getBedrockToJavaBiomeExtraData().get("grass_color");
        final Map<String, Object> grassColorModifier = BedrockProtocol.MAPPINGS.getBedrockToJavaBiomeExtraData().get("grass_color_modifier");

        for (String bedrockBiomeName : BedrockProtocol.MAPPINGS.getBedrockBiomes().keySet()) {
            final CompoundTag bedrockBiome = biomeDefinitions.getCompoundTag(Key.namespaced(bedrockBiomeName));
            final BiomeDefinitions.BiomeDefinition bedrockBiomeDefinition = resourcePackStorage.getBiomes().get(bedrockBiomeName);
            final FogDefinitions.FogDefinition bedrockFogDefinition = bedrockBiomeDefinition != null ? resourcePackStorage.getFogs().get(bedrockBiomeDefinition.fog()) : null;
            if (bedrockBiome == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing biome definition for " + bedrockBiomeName);
                continue;
            }

            final String javaIdentifier = Key.namespaced(bedrockBiomeName);
            final CompoundTag javaBiome = new CompoundTag();
            javaBiome.put("temperature", bedrockBiome.get("temperature"));
            javaBiome.put("downfall", bedrockBiome.get("downfall"));
            javaBiome.put("has_precipitation", bedrockBiome.get("rain"));

            final CompoundTag effects = new CompoundTag();
            javaBiome.put("effects", effects);

            final CompoundTag attributes = new CompoundTag();
            javaBiome.put("attributes", attributes);

            final ListTag<CompoundTag> ambientParticles = new ListTag<>(CompoundTag.class);
            final float blueSpores = bedrockBiome.getDoubleTag("blueSporeDensity").asFloat();
            final float whiteAsh = bedrockBiome.getDoubleTag("whiteAshDensity").asFloat();
            final float redSpores = bedrockBiome.getDoubleTag("redSporeDensity").asFloat();
            final float ash = bedrockBiome.getDoubleTag("ashDensity").asFloat();
            if (blueSpores > 0) {
                ambientParticles.add(createBiomeParticle("minecraft:warped_spore", blueSpores / 10F));
            } else if (whiteAsh > 0) {
                ambientParticles.add(createBiomeParticle("minecraft:white_ash", whiteAsh / 10F));
            } else if (redSpores > 0) {
                ambientParticles.add(createBiomeParticle("minecraft:crimson_spore", redSpores / 10F));
            } else if (ash > 0) {
                ambientParticles.add(createBiomeParticle("minecraft:ash", ash / 10F));
            }
            if (!ambientParticles.isEmpty()) {
                attributes.put("minecraft:visual/ambient_particles", ambientParticles);
            }

            if (bedrockBiomeDefinition != null && bedrockBiomeDefinition.waterSurfaceColor() != null) {
                effects.putInt("water_color", bedrockBiomeDefinition.waterSurfaceColor());
            } else {
                effects.putInt("water_color", BEDROCK_DEFAULT_WATER_COLOR);
            }
            if (bedrockBiomeDefinition != null && bedrockBiomeDefinition.skyColor() != null) {
                attributes.putInt("minecraft:visual/sky_color", bedrockBiomeDefinition.skyColor());
            } else {
                attributes.putInt("minecraft:visual/sky_color", getSkyColor(bedrockBiome.getDoubleTag("temperature").asFloat()));
            }
            if (bedrockFogDefinition != null && bedrockFogDefinition.colors().containsKey("air")) {
                attributes.putInt("minecraft:visual/fog_color", bedrockFogDefinition.colors().get("air"));
            } else {
                attributes.putInt("minecraft:visual/fog_color", JAVA_DEFAULT_FOG_COLOR);
            }
            if (bedrockFogDefinition != null && bedrockFogDefinition.colors().containsKey("water")) {
                attributes.putInt("minecraft:visual/water_fog_color", bedrockFogDefinition.colors().get("water"));
            } else {
                attributes.putInt("minecraft:visual/water_fog_color", BEDROCK_DEFAULT_WATER_COLOR);
            }

            final List<String> tags = bedrockBiome.getListTag("tags").stream().map(StringTag.class::cast).map(StringTag::getValue).toList();
            for (String tag : tags) {
                if (foliageColor.containsKey(tag)) {
                    effects.putInt("foliage_color", (Integer) foliageColor.get(tag));
                }
                if (grassColor.containsKey(tag)) {
                    effects.putInt("grass_color", (Integer) grassColor.get(tag));
                }
                if (grassColorModifier.containsKey(tag)) {
                    effects.putString("grass_color_modifier", (String) grassColorModifier.get(tag));
                }
                /*if (moodSound.containsKey(tag)) {
                 *     effects.put("mood_sound", createMoodSound((String) moodSound.get(tag)));
                 * }*/
            }

            // One warning is enough
            /*if (!effects.contains("mood_sound")) {
             *     ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing mood sound for " + bedrockBiomeName + ": " + bedrockBiome);
             * }*/

            // TODO: Enhancement: Biome sounds

            javaBiomes.put(javaIdentifier, javaBiome);
        }

        return javaBiomes;
    }

    private static CompoundTag getTheVoidBiome() {
        final CompoundTag biome = new CompoundTag();
        biome.putFloat("temperature", 0.5F);
        biome.putFloat("downfall", 0.5F);
        biome.putBoolean("has_precipitation", false);

        final CompoundTag effects = new CompoundTag();
        biome.put("effects", effects);
        final CompoundTag attributes = new CompoundTag();
        biome.put("attributes", attributes);
        attributes.putInt("minecraft:visual/sky_color", getSkyColor(0.5F));
        attributes.putInt("minecraft:visual/water_fog_color", BEDROCK_DEFAULT_WATER_COLOR);
        attributes.putInt("minecraft:visual/fog_color", JAVA_DEFAULT_FOG_COLOR);
        effects.putInt("water_color", BEDROCK_DEFAULT_WATER_COLOR);
        return biome;
    }

    private static CompoundTag createBiomeParticle(final String identifier, final float probability) {
        final CompoundTag particleContainer = new CompoundTag();
        particleContainer.putFloat("probability", probability);
        final CompoundTag particle = new CompoundTag();
        particleContainer.put("particle", particle);
        particle.putString("type", identifier);
        return particleContainer;
    }

    /*private static CompoundTag createMoodSound(final String soundId) {
     *     final CompoundTag moodSound = new CompoundTag();
     *     moodSound.putInt("tick_delay", 6000);
     *     moodSound.putFloat("offset", 2F);
     *     moodSound.putString("sound", soundId);
     *     moodSound.putInt("block_search_extent", 8);
     *     return moodSound;
     * }*/

    private static int getSkyColor(final float temperature) {
        float f = temperature / 3F;
        f = MathUtil.clamp(f, -1F, 1F);
        return Color.HSBtoRGB(0.62222224F - f * 0.05F, 0.5F + f * 0.1F, 1F) & 0xFFFFFF;
    }

    private JavaRegistries() {
    }

}
