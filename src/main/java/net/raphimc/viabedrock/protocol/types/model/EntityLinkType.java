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
package net.raphimc.viabedrock.protocol.types.model;

import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ActorLinkType;
import net.raphimc.viabedrock.protocol.model.EntityLink;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

public class EntityLinkType extends Type<EntityLink> {

    public EntityLinkType() {
        super(EntityLink.class);
    }

    @Override
    public EntityLink read(final ByteBuf buffer) {
        return new EntityLink(BedrockTypes.VAR_LONG.read(buffer), BedrockTypes.VAR_LONG.read(buffer), ActorLinkType.getByValue(buffer.readByte()), buffer.readBoolean(), buffer.readBoolean(), buffer.readFloatLE());
    }

    @Override
    public void write(final ByteBuf buffer, final EntityLink value) {
        BedrockTypes.VAR_LONG.write(buffer, value.fromEntityUniqueId());
        BedrockTypes.VAR_LONG.write(buffer, value.toEntityUniqueId());
        buffer.writeByte(value.type().getValue());
        buffer.writeBoolean(value.immediate());
        buffer.writeBoolean(value.riderInitiated());
        buffer.writeFloatLE(value.vehicleAngularVelocity());
    }

}
