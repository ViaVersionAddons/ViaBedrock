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
package net.raphimc.viabedrock.api.model.entity;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.util.MathUtil;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorFlags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.DataItemType;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.BossEventOperationType;
import net.raphimc.viabedrock.protocol.model.EntityProperties;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.rewriter.EntityMetadataRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomEntityResourceRewriter.LegacyEntityModel;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.types.entitydata.EntityDataTypesBedrock;

import java.util.*;
import java.util.logging.Level;

public class Entity {

    protected final UserConnection user;
    protected final long uniqueId;
    protected final long runtimeId;
    protected final String type;
    protected final int javaId;
    protected final UUID javaUuid;
    protected final EntityTypes26_4 javaType;

    /**
     * x, y, z
     */
    protected Position3f position;
    /**
     * pitch, yaw, headYaw
     */
    protected Position3f rotation = Position3f.ZERO;
    protected boolean onGround;
    protected final Map<ActorDataIds, EntityData> entityData = new EnumMap<>(ActorDataIds.class);
    protected String name;
    protected int age;
    protected boolean hasBossBar;
    private int javaLeashHolderId;
    private LegacyEntityModel legacyModel;
    private LegacyEntityDisplay legacyDisplay;

    // Mounting
    protected List<Long> passengers = new ArrayList<>();
    private Long controllingPassenger;
    protected long mountRuntimeId = -1;

    public Entity(final UserConnection user, final long uniqueId, final long runtimeId, final String type, final int javaId, final UUID javaUuid, final EntityTypes26_4 javaType) {
        this.user = user;
        this.uniqueId = uniqueId;
        this.runtimeId = runtimeId;
        this.type = type;
        this.javaId = javaId;
        this.javaUuid = javaUuid;
        this.javaType = javaType;
    }

    // Resolve after spawn. The holder can arrive later, or return with a new Java id.
    public final void updateLeash(final EntityTracker tracker) {
        int holderId = 0;
        if (this.hasEntityFlag(ActorFlags.LEASHED)) {
            final EntityData data = this.entityData.get(ActorDataIds.LEASH_HOLDER);
            if (data != null && data.value() instanceof Long uid && uid != -1L && uid != this.uniqueId) {
                final Entity holder = tracker.getEntityByUid(uid);
                if (holder != null) {
                    holderId = holder.javaId();
                }
            }
        }
        if (this.javaLeashHolderId != holderId) {
            this.sendLeashLink(holderId);
            this.javaLeashHolderId = holderId;
        }
    }

    protected void sendLeashLink(final int holderId) {
        final PacketWrapper link = PacketWrapper.create(ClientboundPackets26_4.SET_ENTITY_LINK, this.user);
        link.write(Types.INT, this.javaId);
        link.write(Types.INT, holderId); // zero detaches
        link.send(BedrockProtocol.class);
    }

    public void tick() {
        this.age++;
    }

    public void remove() {
        if (this.legacyDisplay != null) {
            this.legacyDisplay.remove();
            this.legacyDisplay = null;
        }
        if (this.hasBossBar) {
            this.hasBossBar = false;
            final PacketWrapper bossEvent = PacketWrapper.create(ClientboundPackets26_4.BOSS_EVENT, this.user);
            bossEvent.write(Types.UUID, this.javaUuid()); // uuid
            bossEvent.write(Types.VAR_INT, BossEventOperationType.REMOVE.ordinal()); // operation
            bossEvent.send(BedrockProtocol.class);
        }
    }

    public final void updateEntityData(final EntityData[] entityData) {
        final List<EntityData> javaEntityData = new ArrayList<>();
        this.updateEntityData(entityData, javaEntityData);
        if (javaEntityData.isEmpty()) {
            return;
        }
        final PacketWrapper setEntityData = PacketWrapper.create(ClientboundPackets26_4.SET_ENTITY_DATA, this.user);
        setEntityData.write(Types.VAR_INT, this.javaId); // entity id
        setEntityData.write(VersionedTypes.V26_4.entityDataList, javaEntityData); // entity data
        setEntityData.send(BedrockProtocol.class);
    }

    public final void updateEntityData(final EntityData[] entityData, final List<EntityData> javaEntityData) {
        final boolean wasBaby = this.hasEntityFlag(ActorFlags.BABY);
        final boolean wasSaddled = this.isSaddled();
        boolean scaleChanged = false;
        ActorDataIds flagsToTranslate = null;
        for (EntityData data : entityData) {
            final ActorDataIds dataId = ActorDataIds.getByValue(data.id());
            if (dataId == null) {
                ViaBedrock.getPlatform().getLogger().fine(() -> "Unknown ActorDataIds: " + data.id());
                continue;
            }
            final DataItemType expectedType = BedrockProtocol.MAPPINGS.getBedrockEntityDataTypes().get(dataId);
            if (expectedType != null && expectedType != ((EntityDataTypesBedrock) data.dataType()).dataItemType()) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Discarding entity data " + dataId + " for entity type " + this.type + " due to unexpected data type: " + data.dataType());
                continue;
            }
            this.entityData.put(dataId, data);
            // SCALE can precede the baby flag in the same packet. Translate it once
            // after both flag words, and re-evaluate cached scale on age changes.
            if (dataId == ActorDataIds.RESERVED_038 && EntityMetadataRewriter.usesJavaBabyFlag(this.javaType)) {
                scaleChanged = true;
                continue;
            }
            // Both wire words update the same Java fields. Decode the final pair once
            // so a packet cannot briefly combine new low bits with stale high bits.
            if (dataId == ActorDataIds.RESERVED_0 || dataId == ActorDataIds.RESERVED_092) {
                if (flagsToTranslate == null || dataId == ActorDataIds.RESERVED_0) {
                    flagsToTranslate = dataId;
                }
                continue;
            }
            if (!this.translateEntityData(dataId, data, javaEntityData)) {
                // TODO: Log warning when entity data translation is fully implemented
                // ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received unknown entity data: " + dataId + " for entity type: " + this.type);
            }
        }
        if (flagsToTranslate != null) {
            this.translateEntityData(flagsToTranslate, this.entityData.get(flagsToTranslate), javaEntityData);
            if (this.controllingPassenger != null && !this.isClientPredictedVehicle()) {
                this.clearRiderPrediction();
            }
            // Bedrock includes the saddle in its flags, including on spawn. Java renders it from
            // equipment, and only lets a rider steer a saddled horse. Only mirror confirmed changes.
            if (wasSaddled != this.isSaddled()) {
                final PacketWrapper equipment = PacketWrapper.create(ClientboundPackets26_4.SET_EQUIPMENT, this.user);
                PacketFactory.writeJavaSaddle(equipment, this.javaId, !wasSaddled);
                equipment.send(BedrockProtocol.class);
            }
        }
        if (scaleChanged || (wasBaby != this.hasEntityFlag(ActorFlags.BABY) && EntityMetadataRewriter.usesJavaBabyFlag(this.javaType))) {
            final EntityData scale = this.entityData.get(ActorDataIds.RESERVED_038);
            if (scale != null) {
                this.translateEntityData(ActorDataIds.RESERVED_038, scale, javaEntityData);
            }
        }
        if (this instanceof PlayerEntity player) {
            player.updateSleepingPose(javaEntityData);
        }
        if (this.legacyModel != null) {
            final var flags = this.entityFlags();
            final EntityData sharedFlags = EntityMetadataRewriter.sharedFlags(this, flags);
            javaEntityData.removeIf(data -> data.id() == sharedFlags.id());
            javaEntityData.add(sharedFlags);
            if (flags.contains(ActorFlags.INVISIBLE)) {
                if (this.legacyDisplay != null) {
                    this.legacyDisplay.remove();
                    this.legacyDisplay = null;
                }
            } else if (this.legacyDisplay == null) {
                this.legacyDisplay = new LegacyEntityDisplay(this, this.legacyModel);
                this.legacyDisplay.spawn();
            }
        }
        this.onEntityDataChanged();
    }

    public void setLegacyModel(final LegacyEntityModel legacyModel) {
        this.legacyModel = legacyModel;
    }

    public boolean hasLegacyModel() {
        return this.legacyModel != null;
    }

    public final void translateEntityProperties(final EntityProperties properties, final List<EntityData> javaEntityData) {
        EntityMetadataRewriter.rewriteProperties(this.user, this, properties, javaEntityData);
    }

    public void playSound(final String soundEvent) {
        final PacketWrapper levelSoundEvent = PacketWrapper.create(ClientboundBedrockPackets.LEVEL_SOUND_EVENT, this.user);
        levelSoundEvent.write(BedrockTypes.STRING, soundEvent); // event
        levelSoundEvent.write(BedrockTypes.POSITION_3F, this.position); // position
        levelSoundEvent.write(BedrockTypes.VAR_INT, 0); // data
        levelSoundEvent.write(BedrockTypes.STRING, this.type); // entity identifier
        levelSoundEvent.write(Types.BOOLEAN, false); // is baby mob
        levelSoundEvent.write(Types.BOOLEAN, false); // is global sound
        levelSoundEvent.write(BedrockTypes.LONG_LE, -1L); // entity unique id
        levelSoundEvent.write(BedrockTypes.OPTIONAL_POSITION_3F, null); // fire at position
        levelSoundEvent.send(BedrockProtocol.class, false);
    }

    public float eyeOffset() {
        return this.isBoat() ? 0.375F : 0F;
    }

    public boolean isBoat() {
        return "minecraft:boat".equals(this.type) || "minecraft:chest_boat".equals(this.type);
    }

    /** True for mobs whose saddle Java shows from their equipment. */
    public boolean isSaddled() {
        return (this.javaType == EntityTypes26_4.STRIDER || this.isRideableHorse()) && this.hasEntityFlag(ActorFlags.SADDLED);
    }

    /** Horses, donkeys, mules and camels. Llamas cannot be steered. */
    private boolean isRideableHorse() {
        return this.javaType != null && this.javaType.isOrHasParent(EntityTypes26_4.ABSTRACT_HORSE)
            && !this.javaType.isOrHasParent(EntityTypes26_4.LLAMA);
    }

    /** True for vehicles which the Bedrock client moves itself and reports in its input. */
    public boolean isClientPredictedVehicle() {
        if (this.isBoat()) {
            return true;
        }
        // Camels still display saddle equipment, but Bedrock moves them on the server.
        if (this.javaType == null || !this.hasEntityFlag(ActorFlags.TAMED) || !this.hasEntityFlag(ActorFlags.SADDLED)) {
            return false;
        }
        return switch (this.javaType) {
            case HORSE, DONKEY, MULE, SKELETON_HORSE, ZOMBIE_HORSE -> true;
            default -> false;
        };
    }

    public float javaYaw(final float bedrockYaw) {
        return this.isBoat() ? MathUtil.wrapDegrees(bedrockYaw - 90F) : bedrockYaw;
    }

    public float bedrockYaw(final float javaYaw) {
        return this.isBoat() ? MathUtil.wrapDegrees(javaYaw + 90F) : javaYaw;
    }

    public long uniqueId() {
        return this.uniqueId;
    }

    public long runtimeId() {
        return this.runtimeId;
    }

    public String type() {
        return this.type;
    }

    public int javaId() {
        return this.javaId;
    }

    public UUID javaUuid() {
        return this.javaUuid;
    }

    public EntityTypes26_4 javaType() {
        return this.javaType;
    }

    public Position3f position() {
        return this.position;
    }

    public void setPosition(final Position3f position) {
        this.position = position;
        if (this.legacyDisplay != null) {
            this.legacyDisplay.sync();
        }
    }

    public Position3f rotation() {
        return this.rotation;
    }

    public void setRotation(final Position3f rotation) {
        this.rotation = rotation;
        if (this.legacyDisplay != null) {
            this.legacyDisplay.sync();
        }
    }

    public boolean isOnGround() {
        return this.onGround;
    }

    public void setOnGround(final boolean onGround) {
        this.onGround = onGround;
    }

    public Map<ActorDataIds, EntityData> entityData() {
        return this.entityData;
    }

    private long flagWord(final ActorDataIds id) {
        final EntityData data = this.entityData.get(id);
        return data == null ? 0L : data.<Long>value();
    }

    public boolean hasEntityFlag(final ActorFlags flag) {
        final int bit = flag.getValue();
        if (bit < 0 || bit >= 2 * Long.SIZE) {
            return false;
        }
        final long word = this.flagWord(bit < Long.SIZE ? ActorDataIds.RESERVED_0 : ActorDataIds.RESERVED_092);
        return (word & (1L << (bit % Long.SIZE))) != 0;
    }

    public Set<ActorFlags> entityFlags() {
        // Each word is an independent unsigned bitmask. Sign extension of EATING
        // (bit 63) would otherwise change movement flags in the second word.
        final EnumSet<ActorFlags> flags = EnumSet.noneOf(ActorFlags.class);
        addFlags(flags, this.flagWord(ActorDataIds.RESERVED_0), 0);
        addFlags(flags, this.flagWord(ActorDataIds.RESERVED_092), Long.SIZE);
        return flags;
    }

    private static void addFlags(final Set<ActorFlags> flags, long word, final int offset) {
        while (word != 0) {
            final ActorFlags flag = ActorFlags.getByValue(offset + Long.numberOfTrailingZeros(word));
            if (flag != null) {
                flags.add(flag);
            }
            word &= word - 1;
        }
    }

    public String name() {
        return this.name;
    }

    public void setName(final String name) {
        this.name = name;
    }

    public int age() {
        return this.age;
    }

    public boolean hasBossBar() {
        return this.hasBossBar;
    }

    public void setHasBossBar(final boolean hasBossBar) {
        this.hasBossBar = hasBossBar;
    }

    public void addPassenger(final long passengerUniqueId, final boolean controlling) {
        if (!controlling && this.passengers.contains(passengerUniqueId) && !this.isControlledBy(passengerUniqueId)) {
            return;
        }
        this.passengers.remove(passengerUniqueId);
        this.passengers.add(controlling ? 0 : this.passengers.size(), passengerUniqueId);
        if (controlling != this.isControlledBy(passengerUniqueId)) {
            this.clearRiderPrediction();
            this.controllingPassenger = controlling ? passengerUniqueId : null;
        }
    }

    // The rider can lose and regain control between two Java ticks.
    private void clearRiderPrediction() {
        if (this.controllingPassenger == null || this.user == null) {
            return;
        }
        final EntityTracker tracker = this.user.get(EntityTracker.class);
        if (tracker != null && tracker.getEntityByUid(this.controllingPassenger) instanceof ClientPlayerEntity player
            && player.mountEntityRuntimeId() == this.runtimeId) {
            player.resetVehiclePrediction();
        }
    }

    public void removePassenger(final long passengerUniqueId) {
        this.passengers.remove(passengerUniqueId);
        if (this.isControlledBy(passengerUniqueId)) {
            this.clearRiderPrediction();
            this.controllingPassenger = null;
        }
    }

    public boolean isControlledBy(final long passengerUniqueId) {
        return this.controllingPassenger != null && this.controllingPassenger == passengerUniqueId;
    }

    public List<Long> passengers() {
        return Collections.unmodifiableList(this.passengers);
    }

    public void setMountEntityRuntimeId(final long runtimeId) {
        this.mountRuntimeId = runtimeId;
    }

    public long mountEntityRuntimeId() {
        return this.mountRuntimeId;
    }

    public final int getJavaEntityDataIndex(final String fieldName) {
        final int index = BedrockProtocol.MAPPINGS.getJavaEntityDataFields().get(this.javaType).indexOf(fieldName);
        if (index == -1) {
            throw new IllegalStateException("Unknown java entity data field: " + fieldName + " for entity type: " + this.javaType);
        }
        return index;
    }

    protected boolean translateEntityData(final ActorDataIds id, final EntityData entityData, final List<EntityData> javaEntityData) {
        return EntityMetadataRewriter.rewrite(this.user, this, id, entityData, javaEntityData);
    }

    protected void onEntityDataChanged() {
    }

}
