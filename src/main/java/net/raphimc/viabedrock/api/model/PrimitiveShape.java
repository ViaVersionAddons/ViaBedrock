/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.api.model;

import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.api.type.Types;
import io.netty.buffer.ByteBuf;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ScriptModuleMinecraft_ScriptPrimitiveShapeType;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;

/**
 * One entry of a PrimitiveShapesPacket. Script debug shapes add, update and remove shapes by network id. A removal
 * carries only the id, so every other field is optional on the wire.
 */
public record PrimitiveShape(long networkId, ScriptModuleMinecraft_ScriptPrimitiveShapeType type, Position3f location,
                             Float scale, Position3f rotation, Float timeLeft, Float maxRenderDistance, Integer color,
                             Integer dimension, Long attachedEntity, Data data) {

    /** The dimension id that scripts send when they add a shape without a dimension. */
    public static final int ANY_DIMENSION = 3;

    public static List<PrimitiveShape> readList(final ByteBuf buffer) {
        final int count = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
        final List<PrimitiveShape> shapes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            shapes.add(read(buffer));
        }
        return shapes;
    }

    private static PrimitiveShape read(final ByteBuf buffer) {
        final long networkId = BedrockTypes.UNSIGNED_VAR_LONG.read(buffer);
        final Short type = optional(buffer, Types.UNSIGNED_BYTE);
        final Position3f location = optional(buffer, BedrockTypes.POSITION_3F);
        final Float scale = optional(buffer, BedrockTypes.FLOAT_LE);
        final Position3f rotation = optional(buffer, BedrockTypes.POSITION_3F);
        final Float timeLeft = optional(buffer, BedrockTypes.FLOAT_LE);
        final Float maxRenderDistance = optional(buffer, BedrockTypes.FLOAT_LE);
        final Integer color = optional(buffer, BedrockTypes.INT_LE);
        final Integer dimension = optional(buffer, BedrockTypes.VAR_INT);
        final Long attachedEntity = optional(buffer, BedrockTypes.VAR_LONG);
        final Data data = readExtraData(buffer);
        return new PrimitiveShape(networkId, type == null ? null : ScriptModuleMinecraft_ScriptPrimitiveShapeType.getByValue(type),
                location, scale, rotation, timeLeft, maxRenderDistance, color, dimension, attachedEntity, data);
    }

    /**
     * Reads the shape specific payload. Its variant index follows the payload order of the protocol schema, not the
     * shape type enum, so every variant has to be read to reach the next shape.
     */
    private static Data readExtraData(final ByteBuf buffer) {
        final int variant = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
        return switch (variant) {
            case 0 -> null;
            case 1 -> new Arrow(
                    optional(buffer, BedrockTypes.POSITION_3F),
                    optional(buffer, BedrockTypes.FLOAT_LE),
                    optional(buffer, BedrockTypes.FLOAT_LE),
                    optional(buffer, Types.UNSIGNED_BYTE));
            case 2 -> new Text(
                    BedrockTypes.STRING.read(buffer),
                    buffer.readBoolean(),
                    optional(buffer, BedrockTypes.INT_LE),
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readBoolean());
            case 3 -> new Box(BedrockTypes.POSITION_3F.read(buffer));
            case 4 -> new Line(BedrockTypes.POSITION_3F.read(buffer));
            case 5 -> new Segments(buffer.readUnsignedByte()); // sphere and circle
            case 6 -> {
                // BDS 1.26.66 writes the radii pair twice before the height: a 3 by 1 cylinder of height 2 arrived as
                // 3, 1, 3, 1, 2. Native draws the first value along x and the second along z.
                final float radiusX = BedrockTypes.FLOAT_LE.readPrimitive(buffer);
                final float radiusZ = BedrockTypes.FLOAT_LE.readPrimitive(buffer);
                BedrockTypes.FLOAT_LE.readPrimitive(buffer);
                BedrockTypes.FLOAT_LE.readPrimitive(buffer);
                final float height = BedrockTypes.FLOAT_LE.readPrimitive(buffer);
                yield new Cylinder(radiusX, radiusZ, height, buffer.readUnsignedByte());
            }
            case 7 -> new Pyramid(
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer),
                    optional(buffer, BedrockTypes.FLOAT_LE),
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer));
            case 8 -> new Ellipsoid(BedrockTypes.POSITION_3F.read(buffer), buffer.readUnsignedByte());
            case 9 -> new Cone(
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer),
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer),
                    BedrockTypes.FLOAT_LE.readPrimitive(buffer),
                    buffer.readUnsignedByte());
            default -> throw new IllegalArgumentException("Unknown primitive shape payload: " + variant);
        };
    }

    private static <T> T optional(final ByteBuf buffer, final Type<T> type) {
        return buffer.readBoolean() ? type.read(buffer) : null;
    }

    public boolean removal() {
        return this.type == null;
    }

    public boolean visibleIn(final int dimension) {
        return this.dimension == null || this.dimension == ANY_DIMENSION || this.dimension == dimension;
    }

    public Text text() {
        return this.data instanceof Text text ? text : null;
    }

    /** The shape specific payload. */
    public sealed interface Data permits Text, Arrow, Box, Line, Segments, Cylinder, Pyramid, Ellipsoid, Cone {
    }

    public record Text(String text, boolean useRotation, Integer backgroundColor, float lineGapHeight, boolean depthTest,
                       boolean showBackface, boolean showTextBackface) implements Data {
    }

    /** Head length, head radius and head segments are optional on the wire. */
    public record Arrow(Position3f end, Float headLength, Float headRadius, Short headSegments) implements Data {
    }

    public record Box(Position3f bound) implements Data {
    }

    public record Line(Position3f end) implements Data {
    }

    /** The segment count of a sphere or a circle. */
    public record Segments(int segments) implements Data {
    }

    public record Cylinder(float radiusX, float radiusZ, float height, int segments) implements Data {
    }

    /** A missing depth uses the width. */
    public record Pyramid(float width, Float depth, float height) implements Data {
    }

    public record Ellipsoid(Position3f radii, int segments) implements Data {
    }

    public record Cone(float radiusX, float radiusZ, float height, int segments) implements Data {
    }

}
