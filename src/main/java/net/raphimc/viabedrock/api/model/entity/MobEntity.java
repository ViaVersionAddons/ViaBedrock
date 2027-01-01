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
package net.raphimc.viabedrock.api.model.entity;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorFlags;
import net.raphimc.viabedrock.protocol.data.generated.java.Attributes;
import net.raphimc.viabedrock.protocol.model.EntityAttribute;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class MobEntity extends LivingEntity {

    private long leashHolderUniqueId = -1;
    private int javaLeashHolderId;

    public MobEntity(final UserConnection user, final long uniqueId, final long runtimeId, final String type, final int javaId, final UUID javaUuid, final EntityTypes26_4 javaType) {
        super(user, uniqueId, runtimeId, type, javaId, javaUuid, javaType);
    }

    @Override
    protected void onEntityDataChanged() {
        super.onEntityDataChanged();

        final EntityData holder = this.entityData.get(ActorDataIds.LEASH_HOLDER);
        this.leashHolderUniqueId = holder != null && holder.value() instanceof Long id && id != this.uniqueId && this.entityFlags().contains(ActorFlags.LEASHED) ? id : -1;
    }

    @Override
    public void tick() {
        super.tick();

        // The holder can spawn after the mob or reappear with a different Java id.
        final Entity holder = this.leashHolderUniqueId == -1 ? null : this.user.get(EntityTracker.class).getEntityByUid(this.leashHolderUniqueId);
        final int holderId = holder != null ? holder.javaId() : 0;
        if (holderId != this.javaLeashHolderId) {
            final PacketWrapper link = PacketWrapper.create(ClientboundPackets26_4.SET_ENTITY_LINK, this.user);
            link.write(Types.INT, this.javaId); // leashed entity
            link.write(Types.INT, holderId); // zero detaches the leash
            link.send(BedrockProtocol.class);
            this.javaLeashHolderId = holderId;
        }
    }

    @Override
    protected boolean translateAttribute(final EntityAttribute attribute, final PacketWrapper javaAttributes, final AtomicInteger attributeCount, final List<EntityData> javaEntityData) {
        if (attribute.name().equals("minecraft:follow_range")) {
            javaAttributes.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaEntityAttributes().get(Attributes.FOLLOW_RANGE)); // attribute id
            javaAttributes.write(Types.DOUBLE, (double) attribute.computeClampedValue()); // base value
            javaAttributes.write(Types.VAR_INT, 0); // modifier count
            attributeCount.incrementAndGet();
            return true;
        } else {
            return super.translateAttribute(attribute, javaAttributes, attributeCount, javaEntityData);
        }
    }

}
