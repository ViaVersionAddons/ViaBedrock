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
package net.raphimc.viabedrock.api.model.scoreboard;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectOpenHashMap;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.api.resourcepack.definition.HudDefinitions;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.IdentityDefinition_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ObjectiveSortOrder;

public class ScoreboardObjective {

    private final String name;
    private final ObjectiveSortOrder sortOrder;
    private HudDefinitions.Sidebar sidebar;
    private final Long2ObjectMap<ScoreboardEntry> entries = new Long2ObjectOpenHashMap<>();

    public ScoreboardObjective(final String name, final ObjectiveSortOrder sortOrder) {
        this(name, sortOrder, null);
    }

    public ScoreboardObjective(final String name, final ObjectiveSortOrder sortOrder, final HudDefinitions.Sidebar sidebar) {
        this.sidebar = sidebar;
        this.name = name;
        this.sortOrder = sortOrder;
    }

    public HudDefinitions.Sidebar sidebar() {
        return this.sidebar;
    }

    public void changeSidebar(final UserConnection user, final HudDefinitions.Sidebar sidebar) {
        final boolean leavingHud = this.sidebar != null && sidebar == null;
        this.sidebar = sidebar;
        final var iterator = this.entries.values().iterator();
        while (iterator.hasNext()) {
            final ScoreboardEntry entry = iterator.next();
            if (entry.type() != IdentityDefinition_Type.FakePlayer) {
                continue;
            }
            this.removeEntry0(user, entry);
            if (leavingHud) {
                // Wait for fresh scores instead of exposing the old control data.
                iterator.remove();
            } else {
                entry.updateJavaName(user, true);
                this.updateEntry0(user, entry);
            }
        }
    }

    public ScoreboardEntry getEntry(final long scoreboardId) {
        return this.entries.get(scoreboardId);
    }

    public ScoreboardEntry getEntryWithSameTarget(final ScoreboardEntry entry) {
        for (ScoreboardEntry value : this.entries.values()) {
            if (value.isSameTarget(entry)) {
                return value;
            }
        }

        return null;
    }

    public ScoreboardEntry getEntryForPlayer(final long entityUniqueId) {
        for (ScoreboardEntry value : this.entries.values()) {
            if (value.entityUniqueId() != null && value.type() == IdentityDefinition_Type.Player && entityUniqueId == value.entityUniqueId()) {
                return value;
            }
        }

        return null;
    }

    public void addEntry(final UserConnection user, final long scoreboardId, final ScoreboardEntry entry) {
        this.entries.put(scoreboardId, entry);
        entry.setScoreboardId(scoreboardId);
        entry.updateJavaName(user, this.sidebar != null);
        this.updateEntry0(user, entry);
    }

    public void updateEntry(final UserConnection user, final ScoreboardEntry entry) {
        this.removeEntry0(user, entry);
        entry.updateJavaName(user, this.sidebar != null);
        this.updateEntry0(user, entry);
    }

    public void updateEntryInPlace(final UserConnection user, final ScoreboardEntry entry) {
        this.updateEntry0(user, entry);
    }

    public void removeEntry(final UserConnection user, final long scoreboardId) {
        this.removeEntry0(user, this.entries.remove(scoreboardId));
    }

    private void updateEntry0(final UserConnection user, final ScoreboardEntry entry) {
        String display = null;
        if (this.sidebar != null && entry.type() == IdentityDefinition_Type.FakePlayer) {
            display = this.sidebar.line(entry.fakePlayerName());
            if (display == null) {
                return;
            }
        }
        final PacketWrapper setScore = PacketWrapper.create(ClientboundPackets26_4.SET_SCORE, user);
        setScore.write(Types.STRING, entry.javaName()); // player name
        setScore.write(Types.STRING, this.name); // objective name
        setScore.write(Types.VAR_INT, this.sortOrder == ObjectiveSortOrder.Ascending ? -entry.score() : entry.score()); // score
        setScore.write(Types.OPTIONAL_TAG, display == null ? null : TextUtil.stringToNbt(display)); // display name
        setScore.write(Types.BOOLEAN, false); // has number format
        setScore.send(BedrockProtocol.class);
    }

    private void removeEntry0(final UserConnection user, final ScoreboardEntry entry) {
        if (entry == null) {
            return;
        }
        final PacketWrapper resetScore = PacketWrapper.create(ClientboundPackets26_4.RESET_SCORE, user);
        resetScore.write(Types.STRING, entry.javaName()); // player name
        resetScore.write(Types.OPTIONAL_STRING, this.name); // objective name
        resetScore.send(BedrockProtocol.class);
    }

}
