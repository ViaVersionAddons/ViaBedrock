/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.Quaternion;
import com.viaversion.viaversion.api.minecraft.Vector3d;
import com.viaversion.viaversion.api.minecraft.Vector3f;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.longs.LongArrayList;
import com.viaversion.viaversion.libs.mcstructs.text.Style;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;
import com.viaversion.viaversion.libs.mcstructs.text.TextFormatting;
import com.viaversion.viaversion.libs.mcstructs.text.components.StringComponent;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.api.model.PrimitiveShape;
import net.raphimc.viabedrock.api.model.PrimitiveShapeGeometry;
import net.raphimc.viabedrock.api.model.PrimitiveShapesMessage;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ScriptModuleMinecraft_ScriptPrimitiveShapeType;
import net.raphimc.viabedrock.protocol.data.generated.java.EntityDataFields;
import net.raphimc.viabedrock.protocol.model.Position3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Shows script debug text shapes as Java text displays. Other shape types become native line lists for a client
 * that registers {@link PrimitiveShapesMessage#CHANNEL}; without it they stay hidden.
 */
public class PrimitiveShapeTracker extends StoredObject {

    /** Java text displays draw text in 1/40 block pixels with ten pixel lines. */
    static final float JAVA_LINE_HEIGHT = 10 * 0.025F;
    /** The Java text display background when none is set, which the Bedrock text plate resembles. */
    static final int DEFAULT_BACKGROUND = 0x40000000;
    private static final byte BILLBOARD_FIXED = 0;
    private static final byte BILLBOARD_CENTER = 3;
    private static final Quaternion IDENTITY = new Quaternion(0F, 0F, 0F, 1F);
    private static final byte STYLE_SEE_THROUGH = 0x02;
    private static final int FULL_BRIGHTNESS = 15 << 4 | 15 << 20;

    private final Long2ObjectMap<ShownText> texts = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LineShape> lineShapes = new Long2ObjectOpenHashMap<>();
    private final LongArrayList removedLines = new LongArrayList();
    private final List<PrimitiveShapesMessage.Shape> shownLines = new ArrayList<>();
    private boolean clearLines;

    public PrimitiveShapeTracker(final UserConnection user) {
        super(user);
    }

    public void apply(final List<PrimitiveShape> shapes) {
        for (PrimitiveShape shape : shapes) {
            this.applyLines(shape);
            if (shape.removal() || shape.type() != ScriptModuleMinecraft_ScriptPrimitiveShapeType.Text || shape.text() == null) {
                final ShownText removed = this.texts.remove(shape.networkId());
                if (removed != null) {
                    this.despawn(removed);
                }
                continue;
            }

            final ShownText shown = this.texts.computeIfAbsent(shape.networkId(), id -> new ShownText());
            final boolean moved = shown.shape == null || !Objects.equals(shown.shape.location(), shape.location())
                    || !Objects.equals(shown.shape.attachedEntity(), shape.attachedEntity());
            shown.shape = shape;
            shown.expiresAt = expiry(shape);
            if (shown.javaId != -1 && moved) {
                this.despawn(shown);
            }
            this.refresh(shown, true);
        }
        this.sendLines();
    }

    private void applyLines(final PrimitiveShape shape) {
        final boolean lines = !shape.removal() && shape.type() != ScriptModuleMinecraft_ScriptPrimitiveShapeType.Text && shape.data() != null;
        if (!lines) {
            final LineShape removed = this.lineShapes.remove(shape.networkId());
            if (removed != null && removed.sent) {
                this.removedLines.add(shape.networkId());
            }
            return;
        }
        final LineShape lineShape = this.lineShapes.computeIfAbsent(shape.networkId(), id -> new LineShape());
        lineShape.shape = shape;
        lineShape.lines = PrimitiveShapeGeometry.lines(shape);
        lineShape.expiresAt = expiry(shape);
        lineShape.sent = false;
        this.refreshLines(shape.networkId(), lineShape);
    }

    /** Sends the shape when it becomes visible and withdraws it when it stops being visible. */
    private void refreshLines(final long id, final LineShape lineShape) {
        final ChannelStorage channels = this.user().get(ChannelStorage.class);
        final EntityTracker entityTracker = this.user().get(EntityTracker.class);
        final ChunkTracker chunkTracker = this.user().get(ChunkTracker.class);
        final PrimitiveShape shape = lineShape.shape;
        Entity attached = null;
        boolean visible = channels != null && channels.hasChannel(PrimitiveShapesMessage.CHANNEL)
                && entityTracker != null && chunkTracker != null && shape.visibleIn(chunkTracker.getDimension().ordinal());
        if (visible && shape.attachedEntity() != null) {
            attached = entityTracker.getEntityByUid(shape.attachedEntity());
            visible = attached != null;
        }
        final int attachedJavaId = attached == null ? -1 : attached.javaId();
        if (visible && (!lineShape.sent || lineShape.attachedJavaId != attachedJavaId)) {
            lineShape.sent = true;
            lineShape.attachedJavaId = attachedJavaId;
            this.shownLines.add(lineMessage(id, shape, attachedJavaId, lineShape.lines));
        } else if (!visible && lineShape.sent) {
            lineShape.sent = false;
            this.removedLines.add(id);
        }
    }

    static PrimitiveShapesMessage.Shape lineMessage(final long id, final PrimitiveShape shape, final int attachedJavaId, final float[] lines) {
        final Position3f location = shape.location() == null ? new Position3f(0F, 0F, 0F) : shape.location();
        // Native fills a missing color with white; the line material ignores alpha.
        final int color = shape.color() == null ? 0xFFFFFFFF : shape.color();
        final float maxRenderDistance = shape.maxRenderDistance() != null && shape.maxRenderDistance() > 0F ? shape.maxRenderDistance() : 0F;
        return new PrimitiveShapesMessage.Shape(id, attachedJavaId, location.x(), location.y(), location.z(), color, maxRenderDistance, lines);
    }

    private void sendLines() {
        if (!this.clearLines && this.removedLines.isEmpty() && this.shownLines.isEmpty()) {
            return;
        }
        final ChannelStorage channels = this.user().get(ChannelStorage.class);
        if (channels != null && channels.hasChannel(PrimitiveShapesMessage.CHANNEL)) {
            final PacketWrapper message = PacketWrapper.create(ClientboundPackets26_4.CUSTOM_PAYLOAD, this.user());
            message.write(Types.STRING, PrimitiveShapesMessage.CHANNEL);
            message.write(PrimitiveShapesMessage.TYPE, new PrimitiveShapesMessage(this.clearLines, this.removedLines.toLongArray(), this.shownLines));
            message.send(BedrockProtocol.class);
        }
        this.clearLines = false;
        this.removedLines.clear();
        this.shownLines.clear();
    }

    private static long expiry(final PrimitiveShape shape) {
        return shape.timeLeft() != null && shape.timeLeft() > 0F
                ? System.nanoTime() + (long) (shape.timeLeft() * TimeUnit.SECONDS.toNanos(1))
                : Long.MAX_VALUE;
    }

    public void tick() {
        final long now = System.nanoTime();
        final var iterator = this.texts.values().iterator();
        while (iterator.hasNext()) {
            final ShownText shown = iterator.next();
            if (now >= shown.expiresAt) {
                iterator.remove();
                this.despawn(shown);
            } else {
                this.refresh(shown, false);
            }
        }
        final var lineIterator = this.lineShapes.long2ObjectEntrySet().iterator();
        while (lineIterator.hasNext()) {
            final var entry = lineIterator.next();
            if (now >= entry.getValue().expiresAt) {
                lineIterator.remove();
                if (entry.getValue().sent) {
                    this.removedLines.add(entry.getLongKey());
                }
            } else {
                this.refreshLines(entry.getLongKey(), entry.getValue());
            }
        }
        this.sendLines();
    }

    /** Removes the text entities before a dimension change. The next tick spawns the texts of the new dimension. */
    public void onRespawn() {
        for (ShownText shown : this.texts.values()) {
            this.despawn(shown);
        }
        for (LineShape lineShape : this.lineShapes.values()) {
            lineShape.sent = false;
        }
        this.clearLines = true;
        this.removedLines.clear();
        this.shownLines.clear();
        this.sendLines();
    }

    private void refresh(final ShownText shown, final boolean changed) {
        final EntityTracker entityTracker = this.user().get(EntityTracker.class);
        final ChunkTracker chunkTracker = this.user().get(ChunkTracker.class);
        final Position3f position = entityTracker == null || chunkTracker == null ? null : this.position(shown.shape, entityTracker);
        if (position == null || !shown.shape.visibleIn(chunkTracker.getDimension().ordinal())) {
            this.despawn(shown);
            return;
        }

        if (shown.javaId == -1) {
            shown.javaId = entityTracker.getNextJavaEntityId();
            shown.position = position;
            final PacketWrapper addEntity = PacketWrapper.create(ClientboundPackets26_4.ADD_ENTITY, this.user());
            addEntity.write(Types.VAR_INT, shown.javaId); // entity id
            addEntity.write(Types.UUID, UUID.randomUUID()); // uuid
            addEntity.write(Types.VAR_INT, EntityTypes26_4.TEXT_DISPLAY.getId()); // type id
            addEntity.write(Types.DOUBLE, (double) position.x()); // x
            addEntity.write(Types.DOUBLE, (double) position.y()); // y
            addEntity.write(Types.DOUBLE, (double) position.z()); // z
            addEntity.write(Types.LOW_PRECISION_VECTOR, Vector3d.ZERO); // velocity
            addEntity.write(Types.BYTE, (byte) 0); // pitch
            addEntity.write(Types.BYTE, (byte) 0); // yaw
            addEntity.write(Types.BYTE, (byte) 0); // head yaw
            addEntity.write(Types.VAR_INT, 0); // data
            addEntity.send(BedrockProtocol.class);
            this.sendData(shown);
            return;
        }

        if (changed) {
            this.sendData(shown);
        }
        if (!position.equals(shown.position)) {
            shown.position = position;
            final PacketWrapper positionSync = PacketWrapper.create(ClientboundPackets26_4.ENTITY_POSITION_SYNC, this.user());
            positionSync.write(Types.VAR_INT, shown.javaId); // entity id
            positionSync.write(Types.VAR_INT, 1); // Stepped
            positionSync.write(Types.VAR_INT, 1); // 1 step
            positionSync.write(Types.DOUBLE, (double) position.x()); // x
            positionSync.write(Types.DOUBLE, (double) position.y()); // y
            positionSync.write(Types.DOUBLE, (double) position.z()); // z
            positionSync.write(Types.VAR_INT, 1); // interpolation step ticks
            positionSync.write(Types.BOOLEAN, false); // start immediately
            positionSync.write(Types.FLOAT, 0F); // yaw
            positionSync.write(Types.FLOAT, 0F); // pitch
            positionSync.write(Types.FLOAT, 0F); // head yaw
            positionSync.write(Types.BOOLEAN, false); // on ground
            positionSync.send(BedrockProtocol.class);
        }
    }

    /** An attached shape uses its location as an offset from the entity's feet and waits until that entity exists. */
    private Position3f position(final PrimitiveShape shape, final EntityTracker entityTracker) {
        final Position3f location = shape.location() == null ? new Position3f(0F, 0F, 0F) : shape.location();
        if (shape.attachedEntity() == null) {
            return location;
        }
        final Entity entity = entityTracker.getEntityByUid(shape.attachedEntity());
        return entity == null ? null : entity.position().subtract(0F, entity.eyeOffset(), 0F).add(location);
    }

    private void sendData(final ShownText shown) {
        final ClientSettingsStorage settings = this.user().get(ClientSettingsStorage.class);
        final PacketWrapper setEntityData = PacketWrapper.create(ClientboundPackets26_4.SET_ENTITY_DATA, this.user());
        setEntityData.write(Types.VAR_INT, shown.javaId); // entity id
        setEntityData.write(VersionedTypes.V26_4.entityDataList, javaEntityData(shown.shape, settings == null ? 0 : settings.viewDistance(),
                BedrockProtocol.MAPPINGS.getJavaEntityDataFields().get(EntityTypes26_4.TEXT_DISPLAY)));
        setEntityData.send(BedrockProtocol.class);
    }

    /**
     * Maps a text shape to Java text display data. Native 1.26.60 draws the text centered half a line below its
     * location, colors uncolored text with the shape color, keeps it visible through blocks even when the script asks
     * for depth testing, and draws a dark plate unless the script overrides the background.
     * <p>
     * Text that uses its rotation faces north at zero rotation, while a Java text display faces south. The rotation
     * arrives in degrees and turns the text right-handed around each axis, applied as yaw, pitch, then roll.
     */
    static List<EntityData> javaEntityData(final PrimitiveShape shape, final int viewDistanceChunks, final List<String> display) {
        final var types = VersionedTypes.V26_4.entityDataTypes;
        final PrimitiveShape.Text text = shape.text();
        final float scale = shape.scale() == null ? 1F : shape.scale();
        final int color = shape.color() == null ? 0xFFFFFFFF : shape.color();
        final int lines = text.text().split("\n", -1).length;
        final float renderDistance = shape.maxRenderDistance() != null && shape.maxRenderDistance() > 0F
                ? shape.maxRenderDistance()
                : viewDistanceChunks * 16F;

        final TextComponent component = new StringComponent("")
                .setStyle(new Style().setFormatting(new TextFormatting(color & 0xFFFFFF)))
                .append(TextUtil.stringToTextComponent(text.text()));

        final Vector3f anchorOffset = new Vector3f(0F, -(lines + 1) / 2F * JAVA_LINE_HEIGHT * scale, 0F);
        final Quaternion rotation = text.useRotation() && shape.rotation() != null ? javaRotation(shape.rotation()) : IDENTITY;

        final List<EntityData> data = new ArrayList<>();
        data.add(new EntityData(display.indexOf(EntityDataFields.TRANSLATION), types.vector3FType, rotate(rotation, anchorOffset)));
        data.add(new EntityData(display.indexOf(EntityDataFields.SCALE), types.vector3FType, new Vector3f(scale, scale, scale)));
        data.add(new EntityData(display.indexOf(EntityDataFields.LEFT_ROTATION), types.quaternionType, rotation));
        data.add(new EntityData(display.indexOf(EntityDataFields.BILLBOARD_RENDER_CONSTRAINTS), types.byteType, text.useRotation() ? BILLBOARD_FIXED : BILLBOARD_CENTER));
        data.add(new EntityData(display.indexOf(EntityDataFields.BRIGHTNESS_OVERRIDE), types.varIntType, FULL_BRIGHTNESS));
        data.add(new EntityData(display.indexOf(EntityDataFields.VIEW_RANGE), types.floatType, renderDistance / 64F));
        data.add(new EntityData(display.indexOf(EntityDataFields.TEXT), types.componentType, TextUtil.textComponentToNbt(component)));
        data.add(new EntityData(display.indexOf(EntityDataFields.LINE_WIDTH), types.varIntType, Integer.MAX_VALUE));
        data.add(new EntityData(display.indexOf(EntityDataFields.BACKGROUND_COLOR), types.varIntType, text.backgroundColor() == null ? DEFAULT_BACKGROUND : text.backgroundColor()));
        data.add(new EntityData(display.indexOf(EntityDataFields.TEXT_OPACITY), types.byteType, (byte) (color >>> 24)));
        data.add(new EntityData(display.indexOf(EntityDataFields.STYLE_FLAGS), types.byteType, STYLE_SEE_THROUGH));
        return data;
    }

    private static Quaternion javaRotation(final Position3f degrees) {
        Quaternion rotation = axisAngle(0F, 1F, 0F, degrees.y());
        rotation = multiply(rotation, axisAngle(1F, 0F, 0F, degrees.x()));
        rotation = multiply(rotation, axisAngle(0F, 0F, 1F, degrees.z()));
        return multiply(rotation, axisAngle(0F, 1F, 0F, 180F));
    }

    private static Quaternion axisAngle(final float x, final float y, final float z, final float degrees) {
        final double half = Math.toRadians(degrees) / 2D;
        final float sin = (float) Math.sin(half);
        return new Quaternion(x * sin, y * sin, z * sin, (float) Math.cos(half));
    }

    private static Quaternion multiply(final Quaternion a, final Quaternion b) {
        return new Quaternion(
                a.w() * b.x() + a.x() * b.w() + a.y() * b.z() - a.z() * b.y(),
                a.w() * b.y() - a.x() * b.z() + a.y() * b.w() + a.z() * b.x(),
                a.w() * b.z() + a.x() * b.y() - a.y() * b.x() + a.z() * b.w(),
                a.w() * b.w() - a.x() * b.x() - a.y() * b.y() - a.z() * b.z());
    }

    private static Vector3f rotate(final Quaternion q, final Vector3f v) {
        final Quaternion rotated = multiply(multiply(q, new Quaternion(v.x(), v.y(), v.z(), 0F)), new Quaternion(-q.x(), -q.y(), -q.z(), q.w()));
        return new Vector3f(rotated.x(), rotated.y(), rotated.z());
    }

    private void despawn(final ShownText shown) {
        if (shown.javaId == -1) {
            return;
        }
        final PacketWrapper removeEntities = PacketWrapper.create(ClientboundPackets26_4.REMOVE_ENTITIES, this.user());
        removeEntities.write(Types.VAR_INT_ARRAY_PRIMITIVE, new int[]{shown.javaId}); // entity ids
        removeEntities.send(BedrockProtocol.class);
        shown.javaId = -1;
    }

    private static final class LineShape {

        private PrimitiveShape shape;
        private float[] lines;
        private long expiresAt;
        private boolean sent;
        private int attachedJavaId = -1;

    }

    private static final class ShownText {

        private PrimitiveShape shape;
        private long expiresAt;
        private int javaId = -1;
        private Position3f position;

    }

}
