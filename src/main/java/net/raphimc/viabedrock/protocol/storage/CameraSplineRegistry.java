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
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** A full replacement of the named camera paths, independent of playback instructions. */
public record CameraSplineRegistry(List<Spline> splines) implements StorableObject {

    public static CameraSplineRegistry read(final PacketWrapper wrapper) {
        final List<Spline> splines = readList(wrapper, () -> new Spline(
                readString(wrapper), wrapper.read(BedrockTypes.FLOAT_LE), readString(wrapper),
                readList(wrapper, () -> wrapper.read(BedrockTypes.POSITION_3F)),
                readList(wrapper, () -> new Progress(wrapper.read(BedrockTypes.FLOAT_LE), wrapper.read(BedrockTypes.FLOAT_LE), readEase(wrapper))),
                readList(wrapper, () -> new Rotation(wrapper.read(BedrockTypes.POSITION_3F), wrapper.read(BedrockTypes.FLOAT_LE), readEase(wrapper)))));
        if (wrapper.read(Types.REMAINING_BYTES).length != 0) {
            throw new IllegalArgumentException("Unexpected camera spline fields");
        }
        return new CameraSplineRegistry(splines);
    }

    private static String readEase(final PacketWrapper wrapper) {
        return wrapper.read(Types.BOOLEAN) ? readString(wrapper) : null;
    }

    private static String readString(final PacketWrapper wrapper) {
        final String value = wrapper.read(BedrockTypes.STRING);
        if (value.length() > 1024) {
            throw new IllegalArgumentException("Camera spline string exceeds 1024 characters");
        }
        return value;
    }

    private static <T> List<T> readList(final PacketWrapper wrapper, final Supplier<T> reader) {
        final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (count < 0 || count > 4096) {
            throw new IllegalArgumentException("Invalid camera spline entry count");
        }
        final List<T> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(reader.get());
        }
        return List.copyOf(values);
    }

    public record Spline(String name, float totalTime, String type, List<Position3f> curve, List<Progress> progress, List<Rotation> rotations) {
    }

    public record Progress(float value, float time, String easing) {
    }

    public record Rotation(Position3f value, float time, String easing) {
    }

}
