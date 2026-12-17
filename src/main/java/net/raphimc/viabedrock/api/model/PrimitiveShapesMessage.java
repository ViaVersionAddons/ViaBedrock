/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.api.model;

import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.api.type.Types;
import io.netty.buffer.ByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * Script debug shapes other than text for a client that draws native line geometry. Shapes listed in {@code removed}
 * disappear first, then each shape in {@code shown} replaces the shape with the same id. {@code clear} removes every
 * shape before both lists apply.
 */
public record PrimitiveShapesMessage(boolean clear, long[] removed, List<Shape> shown) {

    public static final String CHANNEL = "viabedrock:primitive_shapes_v1";
    /** The largest native line list: an ellipsoid with 255 segments draws 255 * 510 * 2 points at most. */
    private static final int MAX_POINTS = 255 * 510 * 2 * 3;
    public static final Type<PrimitiveShapesMessage> TYPE = new Type<>(PrimitiveShapesMessage.class) {
        @Override
        public PrimitiveShapesMessage read(final ByteBuf buffer) {
            final boolean clear = buffer.readBoolean();
            final int removedCount = count(buffer, 8);
            final long[] removed = new long[removedCount];
            for (int i = 0; i < removedCount; i++) {
                removed[i] = buffer.readLong();
            }
            final int shownCount = count(buffer, 33);
            final List<Shape> shown = new ArrayList<>(shownCount);
            for (int i = 0; i < shownCount; i++) {
                final long id = buffer.readLong();
                final int attachedJavaId = Types.VAR_INT.readPrimitive(buffer);
                final double x = buffer.readDouble();
                final double y = buffer.readDouble();
                final double z = buffer.readDouble();
                final int argb = buffer.readInt();
                final float maxRenderDistance = buffer.readFloat();
                final int pointCount = Types.VAR_INT.readPrimitive(buffer);
                if (pointCount < 0 || pointCount > MAX_POINTS || pointCount % 6 != 0 || pointCount > buffer.readableBytes() / Float.BYTES) {
                    throw new IllegalArgumentException("Primitive shape lines exceed the payload boundary");
                }
                final float[] lines = new float[pointCount];
                for (int j = 0; j < pointCount; j++) {
                    lines[j] = buffer.readFloat();
                }
                shown.add(new Shape(id, attachedJavaId, x, y, z, argb, maxRenderDistance, lines));
            }
            if (buffer.isReadable()) {
                throw new IllegalArgumentException("Unexpected primitive shape fields");
            }
            return new PrimitiveShapesMessage(clear, removed, shown);
        }

        @Override
        public void write(final ByteBuf buffer, final PrimitiveShapesMessage message) {
            buffer.writeBoolean(message.clear);
            Types.VAR_INT.writePrimitive(buffer, message.removed.length);
            for (long id : message.removed) {
                buffer.writeLong(id);
            }
            Types.VAR_INT.writePrimitive(buffer, message.shown.size());
            for (Shape shape : message.shown) {
                buffer.writeLong(shape.id());
                Types.VAR_INT.writePrimitive(buffer, shape.attachedJavaId());
                buffer.writeDouble(shape.x());
                buffer.writeDouble(shape.y());
                buffer.writeDouble(shape.z());
                buffer.writeInt(shape.argb());
                buffer.writeFloat(shape.maxRenderDistance());
                Types.VAR_INT.writePrimitive(buffer, shape.lines().length);
                for (float value : shape.lines()) {
                    buffer.writeFloat(value);
                }
            }
        }
    };

    public PrimitiveShapesMessage {
        removed = removed.clone();
        shown = List.copyOf(shown);
    }

    private static int count(final ByteBuf buffer, final int minimumEntryBytes) {
        final int count = Types.VAR_INT.readPrimitive(buffer);
        if (count < 0 || count > buffer.readableBytes() / minimumEntryBytes) {
            throw new IllegalArgumentException("Primitive shapes exceed the payload boundary");
        }
        return count;
    }

    /**
     * @param attachedJavaId    the Java entity whose feet the position is relative to, or -1 for a world position
     * @param x                 the world position, or the offset from the attached entity's feet
     * @param argb              the shape color; native lines ignore its alpha
     * @param maxRenderDistance the largest camera distance that draws the shape, or 0 for no limit
     * @param lines             x, y, z triples relative to the position, two points per line
     */
    public record Shape(long id, int attachedJavaId, double x, double y, double z, int argb, float maxRenderDistance, float[] lines) {

        public Shape {
            lines = lines.clone();
        }

    }

}
