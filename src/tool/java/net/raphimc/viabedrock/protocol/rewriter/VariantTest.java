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
package net.raphimc.viabedrock.protocol.rewriter;

import com.viaversion.nbt.tag.ByteArrayTag;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.minecraft.data.StructuredDataKey;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.connection.UserConnectionImpl;
import com.viaversion.viaversion.protocol.packet.PacketWrapperImpl;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.api.resourcepack.definition.ParticleDefinitions;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ParticleType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemVersion;
import net.raphimc.viabedrock.protocol.data.generated.java.EntityDataFields;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.ItemEntry;
import net.raphimc.viabedrock.protocol.storage.CreativeContentStorage;
import net.raphimc.viabedrock.protocol.storage.ParticleTracker;
import net.raphimc.viabedrock.protocol.types.entitydata.EntityDataTypesBedrock;
import net.raphimc.viabedrock.tool.ToolPlatform;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;

public final class VariantTest {

    public static void main(final String[] args) throws Throwable {
        ToolPlatform.init();
        try {
            final var mappings = BedrockProtocol.MAPPINGS;
            mappings.load();
            final var user = new UserConnectionImpl(null);
            for (final boolean saddled : new boolean[]{true, false}) {
                final var equipment = new PacketWrapperImpl(ClientboundPackets26_4.SET_EQUIPMENT, null, user);
                PacketFactory.writeJavaSaddle(equipment, 61, saddled);
                check(equipment.get(Types.VAR_INT, 0) == 61, "strider entity id");
                check(equipment.get(Types.BYTE, 0) == 7, "single Java saddle slot");
                final var item = equipment.get(VersionedTypes.V26_4.item, 0);
                check(saddled ? item.identifier() == mappings.getJavaItems().get("minecraft:saddle") && item.amount() == 1
                    : item.isEmpty(), "strider saddle update");
            }
            final String[] names = {"arrow", "firework_star", "suspicious_stew", "ominous_bottle"};
            final ItemEntry[] entries = new ItemEntry[names.length];
            for (int i = 0; i < names.length; i++) {
                entries[i] = new ItemEntry("minecraft:" + names[i], i + 1, false, ItemVersion.None, null);
            }
            final var items = new ItemRewriter(user, entries);
            final var catalog = new CreativeContentStorage(user);
            final String[] potions = {"wind_charged", "weaving", "oozing", "infested", "freezing", "long_freezing"};
            for (short i = 0; i < 16; i++) {
                final var star = new BedrockItem(2, i, (byte) 1);
                catalog.add(100 + i, star, items.javaItem(star));
                check(catalog.find(items.javaItem(star)).networkId() == 100 + i, "star " + i);
                if (i < 13) {
                    final var stew = new BedrockItem(3, i, (byte) 1);
                    catalog.add(200 + i, stew, items.javaItem(stew));
                    final var effects = items.javaItem(stew).dataContainer().get(StructuredDataKey.SUSPICIOUS_STEW_EFFECTS);
                    check(effects.length == 1 && effects[0].duration() > 0, "stew " + i);
                    if (i == 12) {
                        check(effects[0].mobEffect() == mappings.getJavaEffects().get("minecraft:nausea"), "eyeblossom");
                        check(catalog.find(items.javaItem(stew)).networkId() == 212, "stew selection");
                    }
                }
                if (i < 5) {
                    final var bottle = new BedrockItem(4, i, (byte) 1);
                    catalog.add(300 + i, bottle, items.javaItem(bottle));
                    check(catalog.find(items.javaItem(bottle)).networkId() == 300 + i, "bottle " + i);
                }
                if (i < potions.length) {
                    final var arrow = new BedrockItem(1, (short) (44 + i), (byte) 1);
                    final var potion = items.javaItem(arrow).dataContainer().get(StructuredDataKey.POTION_CONTENTS1_21_2);
                    check(potion.potion().equals(mappings.getJavaPotion("minecraft:" + potions[i])), "arrow " + i);
                }
            }
            final var tag = new CompoundTag();
            final var star = new CompoundTag();
            star.put("FireworkColor", new ByteArrayTag(new byte[]{0, 15}));
            star.put("FireworkFade", new ByteArrayTag(new byte[]{1}));
            star.putBoolean("FireworkTrail", true);
            tag.put("FireworksItem", star);
            final var explosion = ItemVariants.explosion(5, tag);
            check(Arrays.equals(explosion.colors(), new int[]{0x1D1D21, 0xF0F0F0}) && explosion.hasTrail()
                && Arrays.equals(explosion.fadeColors(), new int[]{0xB02E26}), "custom star");
            for (final var type : new EntityTypes26_4[]{EntityTypes26_4.ZOMBIE_VILLAGER, EntityTypes26_4.TRADER_LLAMA}) {
                final var entity = new Entity(user, 1, 1, "test", 1, UUID.randomUUID(), type);
                final var value = new EntityData(0, EntityDataTypesBedrock.INT, 2);
                entity.entityData().put(ActorDataIds.VARIANT, value);
                final var result = new ArrayList<EntityData>();
                EntityMetadataRewriter.rewrite(user, entity, ActorDataIds.VARIANT, value, result);
                check(result.size() == 1 && result.get(0).value().equals(type == EntityTypes26_4.TRADER_LLAMA
                    ? Integer.valueOf(2) : EntityMetadataRewriter.villagerData(2, 0, 0)), type.name());
            }
            checkEntityFlags(user);
            for (final String name : new String[]{"diamond_shine", "glimmer", "brand_hexagon", "trail.icicles", "trail_aurora",
                "catpaw", "kill_effect.snowball_fight", "trophy_trail"}) {
                final var definition = new ParticleDefinitions.ParticleDefinition("example:" + name);
                check(mappings.getBedrockToJavaParticles().containsKey(definition.fallback()), name);
            }
            check(mappings.getBedrockToJavaLevelEventParticles().get(ParticleType.SnowballPoof).count() == 1, "snowball");
            final var tracker = new ParticleTracker();
            check(tracker.firstUnknown("unknown") && !tracker.firstUnknown("unknown"), "duplicate warning");
            for (int i = 0; i < 1000; i++) {
                check(tracker.allowDecoration(0) == (i < 3), "effect burst");
            }
            check(tracker.allowDecoration(50_000_000L), "effect recovery");
            System.out.println("Variant and particle checks passed");
        } finally {
            ToolPlatform.shutdown();
        }
    }

    // A field which the Java entity lacks aborts the connection, so cover every type a server can spawn.
    private static void checkEntityFlags(final UserConnectionImpl user) {
        final var failures = new ArrayList<String>();
        for (final EntityTypes26_4 type : new HashSet<>(BedrockProtocol.MAPPINGS.getBedrockToJavaEntities().values())) {
            for (final long flags : new long[]{0L, -1L}) {
                final var entity = new Entity(user, 1, 1, "test", 1, UUID.randomUUID(), type);
                final var value = new EntityData(0, EntityDataTypesBedrock.LONG, flags);
                entity.entityData().put(ActorDataIds.RESERVED_0, value);
                entity.entityData().put(ActorDataIds.RESERVED_092, value);
                for (final ActorDataIds id : new ActorDataIds[]{ActorDataIds.RESERVED_0, ActorDataIds.RESERVED_092}) {
                    final var result = new ArrayList<EntityData>();
                    try {
                        EntityMetadataRewriter.rewrite(user, entity, id, value, result);
                    } catch (final RuntimeException e) {
                        failures.add(type + ": " + e);
                    }
                    if (type.isOrHasParent(EntityTypes26_4.ABSTRACT_HORSE) && failures.isEmpty()) {
                        final int horseFlags = entity.getJavaEntityDataIndex(EntityDataFields.FLAGS);
                        check(result.stream().anyMatch(data -> data.id() == horseFlags
                            && data.value().equals((byte) (flags == 0L ? 0 : 0x02))), "tamed " + type);
                    }
                    if (type == EntityTypes26_4.SNOW_GOLEM && failures.isEmpty()) {
                        final int pumpkin = entity.getJavaEntityDataIndex(EntityDataFields.PUMPKIN);
                        check(result.stream().anyMatch(data -> data.id() == pumpkin
                            && data.value().equals((byte) (flags == 0L ? 0x10 : 0))), "snow golem pumpkin");
                    }
                }
            }
        }
        check(failures.isEmpty(), "entity flags: " + new HashSet<>(failures));
    }

    private static void check(final boolean success, final String name) {
        if (!success) {
            throw new AssertionError(name);
        }
    }

    private VariantTest() {
    }

}
