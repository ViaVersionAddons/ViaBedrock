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
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ServerWaypointGroup_Action;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class LocatorBarStorage extends StoredObject {

    private static final int POSITION = 1;
    private static final int VISIBILITY = 2;
    private static final int SIZE = 8;
    private static final int COLOR = 16;
    private static final int CLIENT_AUTHORITY = 32;
    private static final int ALL = 63;
    private static final int TRACK = 0;
    private static final int UNTRACK = 1;
    private static final int UPDATE = 2;

    private final Map<UUID, Group> groups = new HashMap<>();
    private final Map<Long, Position3f> locations = new HashMap<>();
    private final Map<UUID, Marker> shown = new HashMap<>();

    public LocatorBarStorage(final UserConnection user) {
        super(user);
    }

    public void read(final PacketWrapper wrapper) {
        final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        for (int i = 0; i < count; i++) {
            final UUID id = wrapper.read(BedrockTypes.UUID);
            final int flags = wrapper.read(BedrockTypes.INT_LE);
            final Boolean visible = wrapper.read(Types.BOOLEAN) ? wrapper.read(Types.BOOLEAN) : null;
            final Position3f position = wrapper.read(BedrockTypes.OPTIONAL_POSITION_3F);
            final int dimension = position != null ? wrapper.read(BedrockTypes.VAR_INT) : -1;
            if (wrapper.read(Types.BOOLEAN)) {
                wrapper.read(BedrockTypes.STRING); // Java uses a registered icon style instead of a texture path
            }
            final boolean hasSize = wrapper.read(Types.BOOLEAN);
            if (hasSize) {
                wrapper.read(BedrockTypes.FLOAT_LE);
                wrapper.read(BedrockTypes.FLOAT_LE);
            }
            final Integer color = wrapper.read(Types.BOOLEAN) ? wrapper.read(BedrockTypes.INT_LE) : null;
            final Boolean authority = wrapper.read(Types.BOOLEAN) ? wrapper.read(Types.BOOLEAN) : null;
            final Long actor = wrapper.read(Types.BOOLEAN) ? wrapper.read(BedrockTypes.VAR_LONG) : null;
            final ServerWaypointGroup_Action action = ServerWaypointGroup_Action.getByValue(wrapper.read(Types.UNSIGNED_BYTE));
            if (action == ServerWaypointGroup_Action.Remove) {
                this.groups.remove(id);
            } else if (action == ServerWaypointGroup_Action.Add && flags == ALL && !this.groups.containsKey(id)) {
                final Group group = new Group(actor);
                group.apply(flags, visible, position, dimension, hasSize, color, authority);
                this.groups.put(id, group);
            } else if (action == ServerWaypointGroup_Action.Update && this.groups.containsKey(id)) {
                this.groups.get(id).apply(flags, visible, position, dimension, hasSize, color, authority);
            }
        }
        this.refresh();
    }

    public void setLocation(final long actor, final Position3f position) {
        if (position == null) {
            this.locations.remove(actor);
        } else {
            this.locations.put(actor, position);
        }
        this.refresh();
    }

    public void clear() {
        this.groups.clear();
        this.locations.clear();
        this.refresh();
    }

    private void refresh() {
        final Map<UUID, Marker> next = new HashMap<>();
        final EntityTracker entities = this.user().get(EntityTracker.class);
        final int dimension = this.user().get(ChunkTracker.class).getDimension().ordinal();
        for (final Map.Entry<UUID, Group> entry : this.groups.entrySet()) {
            final Group group = entry.getValue();
            if (!group.visible) {
                continue;
            }
            UUID id = entry.getKey();
            Position3f position = group.dimension == dimension ? group.position : null;
            if (group.actor != null && group.authority) {
                final Entity entity = entities.getEntityByUid(group.actor);
                if (entity != null) {
                    if (entity == entities.getClientPlayer()) {
                        continue;
                    }
                    id = entity.javaUuid();
                    position = entity.position();
                } else if (this.locations.containsKey(group.actor)) {
                    position = this.locations.get(group.actor);
                }
            }
            if (position != null) {
                next.put(id, new Marker(new BlockPosition((int) Math.floor(position.x()), (int) Math.floor(position.y()), (int) Math.floor(position.z())), group.color));
            }
        }
        this.shown.keySet().removeIf(id -> {
            if (next.containsKey(id)) {
                return false;
            }
            this.send(UNTRACK, id, null);
            return true;
        });
        next.forEach((id, marker) -> {
            final Marker previous = this.shown.put(id, marker);
            if (!marker.equals(previous)) {
                this.send(previous == null ? TRACK : UPDATE, id, marker);
            }
        });
    }

    private void send(final int action, final UUID id, final Marker marker) {
        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_4.TRACKED_WAYPOINT, this.user());
        packet.write(Types.VAR_INT, action);
        packet.write(Types.BOOLEAN, true);
        packet.write(Types.UUID, id);
        packet.write(Types.STRING, "minecraft:default");
        final boolean colored = marker != null && marker.color != null;
        packet.write(Types.BOOLEAN, colored);
        if (colored) {
            // Java 26.4 encodes the optional tint as three RGB bytes.
            packet.write(Types.BYTE, (byte) (marker.color >>> 16));
            packet.write(Types.BYTE, (byte) (marker.color >>> 8));
            packet.write(Types.BYTE, marker.color.byteValue());
        }
        packet.write(Types.VAR_INT, marker == null ? 0 : 1); // empty or Vec3i
        if (marker != null) {
            packet.write(Types.VAR_INT, marker.position.x());
            packet.write(Types.VAR_INT, marker.position.y());
            packet.write(Types.VAR_INT, marker.position.z());
        }
        packet.send(BedrockProtocol.class);
    }

    private record Marker(BlockPosition position, Integer color) {
    }

    private static final class Group {
        private final Long actor;
        private Position3f position;
        private int dimension;
        private boolean visible;
        private boolean authority;
        private Integer color;

        private Group(final Long actor) {
            this.actor = actor;
        }

        // Bedrock applies dirty fields in order and stops at a missing position, visibility or size.
        private void apply(final int flags, final Boolean visible, final Position3f position, final int dimension,
                           final boolean hasSize, final Integer color, final Boolean authority) {
            if ((flags & POSITION) != 0) {
                if (position == null) {
                    return;
                }
                this.position = position;
                this.dimension = dimension;
            }
            if ((flags & COLOR) != 0) {
                this.color = color;
            }
            if ((flags & VISIBILITY) != 0) {
                if (visible == null) {
                    return;
                }
                this.visible = visible;
            }
            if ((flags & SIZE) != 0 && !hasSize) {
                return;
            }
            if ((flags & CLIENT_AUTHORITY) != 0 && authority != null) {
                this.authority = authority;
            }
        }
    }

}
