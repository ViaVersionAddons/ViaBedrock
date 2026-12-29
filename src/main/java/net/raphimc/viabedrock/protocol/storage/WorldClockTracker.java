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

import com.viaversion.viaversion.api.connection.StorableObject;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.exception.InformativeException;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class WorldClockTracker implements StorableObject {

    private static final int SYNC_STATE = 0;
    private static final int INITIALIZE_REGISTRY = 1;
    private static final int ADD_TIME_MARKERS = 2;
    private static final int REMOVE_TIME_MARKERS = 3;
    private static final int MAX_CLOCKS = 256;

    private final Map<Long, String> clockNames = new HashMap<>();
    private final Map<Long, ClockSample> clocks = new LinkedHashMap<>();
    private LegacyClock legacyOverworld;
    private boolean daylightCycle = true;

    public void setLegacyTime(final long gameTime, final long time, final boolean running) {
        this.clocks.values().removeIf(clock -> Key.namespaced(clock.wireUpdate().name()).equals("minecraft:overworld"));
        this.legacyOverworld = new LegacyClock(gameTime, time, running);
        this.daylightCycle = running;
    }

    public Optional<ClockUpdate> updateDayCycle(final long gameTime, final int clientTick, final boolean running) {
        if (this.legacyOverworld != null) {
            this.daylightCycle = running;
            if (this.legacyOverworld.running() == running) {
                return Optional.empty();
            }
            final long time = this.legacyOverworld.time() + (this.legacyOverworld.running()
                ? Math.max(0L, gameTime - this.legacyOverworld.gameTime()) : 0L);
            this.setLegacyTime(gameTime, time, running);
            return Optional.of(new ClockUpdate("minecraft:overworld", time, !running));
        }
        if (this.daylightCycle == running) {
            return Optional.empty();
        }
        ClockUpdate changed = null;
        for (Map.Entry<Long, ClockSample> entry : this.clocks.entrySet()) {
            final ClockSample sample = entry.getValue();
            if (Key.namespaced(sample.wireUpdate().name()).equals("minecraft:overworld")) {
                final ClockUpdate current = this.project(sample, clientTick);
                changed = new ClockUpdate(sample.wireUpdate().name(), current.time(), sample.wireUpdate().paused());
                entry.setValue(new ClockSample(changed, clientTick));
            }
        }
        this.daylightCycle = running;
        return changed != null ? Optional.of(this.resolve(changed, 0L)) : Optional.empty();
    }

    public List<ClockUpdate> readUpdates(final PacketWrapper wrapper) throws InformativeException {
        return this.readUpdates(wrapper, 0);
    }

    public List<ClockUpdate> readUpdates(final PacketWrapper wrapper, final int clientTick) throws InformativeException {
        final int type = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (type == ADD_TIME_MARKERS || type == REMOVE_TIME_MARKERS) {
            // Marker changes do not affect the current time or rate.
            return List.of();
        }
        if (type != INITIALIZE_REGISTRY && type != SYNC_STATE) {
            throw new IllegalArgumentException("Invalid world clock update type: " + type);
        }

        // A truncated registry or state list must not replace any part of the last usable sample.
        final int count = readCount(wrapper);
        final Map<Long, ClockSample> samples = new LinkedHashMap<>();
        final List<ClockUpdate> updates = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final long id = wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG);
            final String name = type == INITIALIZE_REGISTRY ? readName(wrapper) : this.clockNames.get(id);
            final int time = wrapper.read(BedrockTypes.VAR_INT);
            final boolean paused = wrapper.read(Types.BOOLEAN);
            if (type == INITIALIZE_REGISTRY) {
                readMarkers(wrapper);
            }
            if (name != null) {
                final ClockUpdate update = new ClockUpdate(name, time, paused);
                samples.put(id, new ClockSample(update, clientTick));
                updates.add(this.resolve(update, 0L));
            }
        }
        if (type == INITIALIZE_REGISTRY) {
            this.clockNames.clear();
            samples.forEach((id, sample) -> this.clockNames.put(id, sample.wireUpdate().name()));
            this.clocks.clear();
        }
        this.clocks.putAll(samples);
        if (updates.stream().anyMatch(update -> Key.namespaced(update.name()).equals("minecraft:overworld"))) {
            this.legacyOverworld = null;
        }
        return updates;
    }

    public List<ClockUpdate> currentClocks(final int clientTick) {
        return this.clocks.values().stream().map(sample -> this.project(sample, clientTick)).toList();
    }

    private ClockUpdate project(final ClockSample sample, final int clientTick) {
        return this.resolve(sample.wireUpdate(), Math.max(0L, (long) clientTick - sample.clientTick()));
    }

    private ClockUpdate resolve(final ClockUpdate update, final long elapsed) {
        // Native Overworld rendering also honors the game rule when the explicit wire clock is unpaused.
        final boolean paused = update.paused() || (!this.daylightCycle && Key.namespaced(update.name()).equals("minecraft:overworld"));
        return new ClockUpdate(update.name(), update.time() + (paused ? 0L : elapsed), paused);
    }

    private static void readMarkers(final PacketWrapper wrapper) throws InformativeException {
        final int count = readCount(wrapper);
        for (int i = 0; i < count; i++) {
            wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG); // marker id
            readName(wrapper);
            wrapper.read(BedrockTypes.VAR_INT); // time
            if (wrapper.read(Types.BOOLEAN)) {
                wrapper.read(BedrockTypes.INT_LE); // period
            }
        }
    }

    private static String readName(final PacketWrapper wrapper) throws InformativeException {
        final String name = wrapper.read(BedrockTypes.STRING);
        if (name.length() > 128) {
            throw new IllegalArgumentException("World clock or marker name exceeds 128 characters");
        }
        return name;
    }

    private static int readCount(final PacketWrapper wrapper) throws InformativeException {
        final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (count < 0 || count > MAX_CLOCKS) {
            throw new IllegalArgumentException("Too many world clocks or time markers: " + count);
        }
        return count;
    }

    public record ClockUpdate(String name, long time, boolean paused) {
    }

    private record ClockSample(ClockUpdate wireUpdate, int clientTick) {
    }

    private record LegacyClock(long gameTime, long time, boolean running) {
    }

}
