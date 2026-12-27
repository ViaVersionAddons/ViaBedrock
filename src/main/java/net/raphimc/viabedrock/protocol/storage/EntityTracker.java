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

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectOpenHashMap;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.entity.*;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.model.BedrockItem;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public class EntityTracker extends StoredObject {

    // EnderDragon.recreateFromPacket assigns the next eight consecutive Java IDs
    // to client-side parts. Bedrock accepts attacks on the single parent actor.
    private static final int DRAGON_PARTS = 8;
    private final Int2ObjectMap<Entity> dragonParts = new Int2ObjectOpenHashMap<>();
    private final AtomicInteger idCounter = new AtomicInteger(2);

    private ClientPlayerEntity clientPlayerEntity = null;
    private final Long2ObjectMap<Entity> entities = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Long> runtimeIdToUniqueId = new Long2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Long> javaIdToUniqueId = new Int2ObjectOpenHashMap<>();
    private final ItemFrameTracker itemFrames = new ItemFrameTracker(this);

    private final LocatorBarStorage locatorBar;

    public LocatorBarStorage locatorBar() {
        return this.locatorBar;
    }

    public EntityTracker(final UserConnection user) {
        this(user, new LocatorBarStorage(user));
    }

    private EntityTracker(final UserConnection user, final LocatorBarStorage locatorBar) {
        super(user);
        this.locatorBar = locatorBar;
    }

    public Entity addEntity(final long uniqueId, final long runtimeId, final String type, final EntityTypes26_4 javaType) {
        final UUID javaUuid = UUID.randomUUID();
        final int javaId = this.idCounter.getAndAdd(javaType == EntityTypes26_4.ENDER_DRAGON ? 1 + DRAGON_PARTS : 1);
        if (javaType.isOrHasParent(EntityTypes26_4.ABSTRACT_HORSE)) {
            return this.addEntity(new AbstractHorseEntity(this.user(), uniqueId, runtimeId, type, javaId, javaUuid, javaType));
        } else if (javaType.isOrHasParent(EntityTypes26_4.MOB)) {
            return this.addEntity(new MobEntity(this.user(), uniqueId, runtimeId, type, javaId, javaUuid, javaType));
        } else if (javaType.isOrHasParent(EntityTypes26_4.LIVING_ENTITY)) {
            return this.addEntity(new LivingEntity(this.user(), uniqueId, runtimeId, type, javaId, javaUuid, javaType));
        } else {
            return this.addEntity(new Entity(this.user(), uniqueId, runtimeId, type, javaId, javaUuid, javaType));
        }
    }

    public ItemEntity addItemEntity(final long uniqueId, final long runtimeId, final BedrockItem item) {
        return this.addEntity(new ItemEntity(
                this.user(), uniqueId, runtimeId, this.getNextJavaEntityId(), UUID.randomUUID(), item
        ));
    }

    public <T extends Entity> T addEntity(final T entity) {
        return this.addEntity(entity, true);
    }

    public <T extends Entity> T addEntity(final T entity, final boolean updateTeam) {
        if (entity instanceof ClientPlayerEntity playerEntity) {
            this.clientPlayerEntity = playerEntity;
        }

        final Entity prevEntity = this.entities.get(entity.uniqueId());
        if (prevEntity != null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Duplicate entity unique ID: " + entity.uniqueId());
            this.removeEntity(prevEntity);
            final PacketWrapper removeEntities = PacketWrapper.create(ClientboundPackets26_4.REMOVE_ENTITIES, this.user());
            removeEntities.write(Types.VAR_INT_ARRAY_PRIMITIVE, new int[]{prevEntity.javaId()}); // entity ids
            removeEntities.send(BedrockProtocol.class);
        }
        this.entities.put(entity.uniqueId(), entity);
        if (this.javaIdToUniqueId.put(entity.javaId(), (Long) entity.uniqueId()) != null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Duplicate Java entity ID: " + entity.javaId());
        }
        if (this.runtimeIdToUniqueId.putIfAbsent(entity.runtimeId(), (Long) entity.uniqueId()) != null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Duplicate entity runtime ID: " + entity.runtimeId());
        }

        if (entity.javaType() == EntityTypes26_4.ENDER_DRAGON) {
            for (int part = 1; part <= DRAGON_PARTS; part++) {
                this.dragonParts.put(entity.javaId() + part, entity);
            }
        }
        if (updateTeam && entity instanceof PlayerEntity player) {
            player.createTeam();
        }

        return entity;
    }

    public void removeEntity(final Entity entity) {
        if (entity instanceof ClientPlayerEntity) {
            throw new IllegalArgumentException("Cannot remove client player entity");
        }

        final Entity vehicle = this.getEntityByRid(entity.mountEntityRuntimeId());
        if (vehicle != null) {
            this.unlinkPassenger(vehicle, entity.uniqueId());
        }
        for (final long passengerId : List.copyOf(entity.passengers())) {
            this.unlinkPassenger(entity, passengerId);
        }
        this.entities.remove(entity.uniqueId());
        this.runtimeIdToUniqueId.remove(entity.runtimeId());
        this.javaIdToUniqueId.remove(entity.javaId());
        if (entity.javaType() == EntityTypes26_4.ENDER_DRAGON) {
            for (int part = 1; part <= DRAGON_PARTS; part++) {
                this.dragonParts.remove(entity.javaId() + part);
            }
        }
        entity.remove();
    }

    public Entity linkPassenger(final Entity vehicle, final Entity passenger, final boolean controlling) {
        final Entity previousVehicle = this.getEntityByRid(passenger.mountEntityRuntimeId());
        if (previousVehicle != null && previousVehicle != vehicle) {
            previousVehicle.removePassenger(passenger.uniqueId());
        }
        vehicle.addPassenger(passenger.uniqueId(), controlling);
        passenger.setMountEntityRuntimeId(vehicle.runtimeId());
        return previousVehicle != vehicle ? previousVehicle : null;
    }

    public void unlinkPassenger(final Entity vehicle, final long passengerId) {
        vehicle.removePassenger(passengerId);
        final Entity passenger = this.getEntityByUid(passengerId);
        if (passenger != null && passenger.mountEntityRuntimeId() == vehicle.runtimeId()) {
            passenger.setMountEntityRuntimeId(-1);
        }
    }

    public ItemFrameTracker itemFrames() {
        return this.itemFrames;
    }

    public void tick() {
        this.locatorBar.tick(this);
        for (Entity entity : this.entities.values()) {
            if (entity != this.clientPlayerEntity) {
                entity.tick();
                entity.updateLeash(this);
            }
        }
    }

    public EntityTracker forNextDimension() {
        this.prepareForRespawn();
        return new EntityTracker(this.user(), this.locatorBar);
    }

    public void prepareForRespawn() {
        // Bedrock keeps waypoint handles across dimensions, but Java must stop
        // tracking the old dimension before its respawn packet arrives.
        this.locatorBar.hideAll();
        for (Entity entity : this.entities.values()) {
            entity.remove();
        }
    }

    public Entity getEntityByRid(final long runtimeId) {
        final Long uniqueId = this.runtimeIdToUniqueId.get(runtimeId);
        if (uniqueId == null) {
            return null;
        }
        return this.entities.get(uniqueId.longValue());
    }

    public Entity getEntityByUid(final long uniqueId) {
        return this.entities.get(uniqueId);
    }

    public Entity getAttackTarget(final int javaId) {
        final Entity entity = this.getEntityByJid(javaId);
        return entity != null ? entity : this.dragonParts.get(javaId);
    }

    public Entity getEntityByJid(final int javaId) {
        final Long uniqueId = this.javaIdToUniqueId.get(javaId);
        if (uniqueId == null) {
            return null;
        }
        return this.entities.get((long) this.javaIdToUniqueId.get(javaId));
    }

    public ClientPlayerEntity getClientPlayer() {
        return this.clientPlayerEntity;
    }

    public boolean isEmpty() {
        return this.entities.isEmpty() || (this.entities.size() == 1 && this.entities.containsKey(this.clientPlayerEntity.uniqueId()));
    }

    public int getNextJavaEntityId() {
        return this.idCounter.getAndIncrement();
    }

}
