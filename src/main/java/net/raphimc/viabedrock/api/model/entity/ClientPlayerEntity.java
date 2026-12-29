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
package net.raphimc.viabedrock.api.model.entity;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.ShortTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import com.viaversion.viaversion.util.Pair;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.util.EnumUtil;
import net.raphimc.viabedrock.api.util.MathUtil;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.Direction;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.AbilitiesIndex;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorFlags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.java.*;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.GameMode;
import net.raphimc.viabedrock.protocol.data.generated.java.Attributes;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.EntityAttribute;
import net.raphimc.viabedrock.protocol.model.PlayerAbilities;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.GameTypeRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.CommandsStorage;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;
import net.raphimc.viabedrock.protocol.storage.MovementPredictionTracker;
import net.raphimc.viabedrock.protocol.storage.PlayerListStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public class ClientPlayerEntity extends PlayerEntity {

    private static final int MAX_HORSE_HISTORY_TICKS = 200;
    private static final EntityAttribute.Modifier SPRINT_BOOST = new EntityAttribute.Modifier(
            "d208fc00-42aa-4aad-9276-d5446530de43", "Sprinting speed boost", 0.3F,
            AttributeModifierOperation.OPERATION_MULTIPLY_TOTAL, AttributeOperands.OPERAND_CURRENT, false);

    private static final int NO_DISMOUNT = Integer.MIN_VALUE;
    private static final int DISMOUNT_TIMEOUT_TICKS = 20;

    private final AtomicInteger teleportId = new AtomicInteger(1);
    private final GameSessionStorage gameSession;

    // Initial spawn and respawning
    private boolean initiallySpawned;
    private boolean deadOnJoin;
    private boolean awaitingRespawn;
    private EndCredits endCredits = EndCredits.IDLE;
    private DimensionChangeInfo dimensionChangeInfo;
    private long javaDimensionRespawnTick = Long.MIN_VALUE;
    private boolean wasInsideUnloadedChunk;

    // Position syncing
    private int pendingTeleportId;
    private int bedrockTeleportId;
    private Position3f pendingTeleportPosition;
    private boolean waitingForPositionSync;
    private boolean serverSideTeleportConfirmed;

    // Server Authoritative Movement
    private Position3f prevPosition;
    private boolean prevOnGround;
    private final MovementPredictionTracker movementPredictions = new MovementPredictionTracker();
    private final MovementPredictionTracker vehiclePredictions = new MovementPredictionTracker();
    private final Set<PlayerAuthInputData> authInputData = EnumSet.noneOf(PlayerAuthInputData.class);
    private final List<AuthInputBlockAction> authInputBlockActions = new ArrayList<>();
    private Set<InputFlag> inputFlags = EnumSet.noneOf(InputFlag.class);
    private Set<InputFlag> prevInputFlags = EnumSet.noneOf(InputFlag.class);
    private Set<InputFlag> earlierInputFlags = EnumSet.noneOf(InputFlag.class);
    private boolean horizontalCollision;
    private boolean sneaking;
    private double sneakingSpeed = 0.3D;
    private boolean sprinting;
    private boolean consuming;
    private boolean gliding;

    // Riding
    private int dismountRequestTick = NO_DISMOUNT;
    private boolean liftedOutOfSeat;
    private boolean paddlingLeft;
    private boolean paddlingRight;
    private boolean steeringVehicle;
    private boolean movedVehicle;

    // Misc data
    private GameType gameType;
    private GameMode javaGameMode;
    private boolean cancelNextSwingPacket;
    private BlockBreakingInfo blockBreakingInfo;
    private int lastMiningSwingTick;
    private boolean clientSwimming;
    private boolean localSwimStroke;
    private boolean clientClimbing;
    private boolean clientWaterContact;

    public ClientPlayerEntity(final UserConnection user, final long runtimeId, final UUID javaUuid, final PlayerAbilities abilities) {
        super(user, runtimeId, 1, javaUuid, abilities);
        this.attributes.put("minecraft:movement", new EntityAttribute("minecraft:movement", 0.7F, 0F, Float.MAX_VALUE));
        this.attributes.put("minecraft:player.hunger", new EntityAttribute("minecraft:player.hunger", 20F, 0F, 20F));
        this.attributes.put("minecraft:player.saturation", new EntityAttribute("minecraft:player.saturation", 5F, 0F, 20F));
        this.attributes.put("minecraft:player.experience", new EntityAttribute("minecraft:player.experience", 0F, 0F, 1F));
        this.attributes.put("minecraft:player.level", new EntityAttribute("minecraft:player.level", 0F, 0F, 24791F));

        this.gameSession = user.get(GameSessionStorage.class);
    }

    @Override
    public void tick() {
        super.tick();

        this.prevPosition = this.position;
        this.prevOnGround = this.onGround;
        this.earlierInputFlags = this.prevInputFlags;
        if (this.mountRuntimeId != -1) {
            final Entity vehicle = this.controlledVehicle();
            if (vehicle == null) {
                this.resetVehiclePrediction();
            } else if (!vehicle.isBoat()) {
                this.vehiclePredictions.expireVehiclePredictions(this.age, this.vehicleHistorySize(vehicle));
            }
        }
        this.steeringVehicle = this.movedVehicle;
        this.movedVehicle = false;
        this.prevInputFlags = this.inputFlags;
    }

    public void requestDismount() {
        if (this.mountRuntimeId == -1 || this.isDismounting()) {
            return;
        }

        PlayerActionPacketFactory.sendBedrockDismount(this.user, this.mountRuntimeId);
        this.dismountRequestTick = this.age;
        this.resetVehiclePrediction();
    }

    // The server can refuse a dismount without answering, so stop waiting after a second.
    private boolean isDismounting() {
        return this.dismountRequestTick != NO_DISMOUNT && this.age - this.dismountRequestTick < DISMOUNT_TIMEOUT_TICKS;
    }

    /**
     * Seats in boats and minecarts are below the ground beside them, so leaving from there drops the
     * player into it. Bedrock uses the position reported with the request, before it confirms.
     */
    public void liftOutOfSeat() {
        final Entity vehicle = this.isDismounting() ? this.user.get(EntityTracker.class).getEntityByRid(this.mountRuntimeId) : null;
        if (vehicle != null && this.isBelow(vehicle)) {
            this.position = this.positionAtBase(vehicle);
            this.liftedOutOfSeat = true;
        }
    }

    /** Call after Java has removed the rider, it ignores positions before that. */
    public void leaveVehicle(final Entity vehicle) {
        if (this.liftedOutOfSeat || this.isBelow(vehicle)) {
            this.liftedOutOfSeat = false;
            this.setPosition(this.positionAtBase(vehicle));
            this.sendPlayerPositionPacketToClient(EnumSet.of(Relative.X, Relative.Z, Relative.Y_ROT, Relative.X_ROT));
        }
    }

    private boolean isBelow(final Entity vehicle) {
        return vehicle.position() != null && this.position.y() < this.positionAtBase(vehicle).y();
    }

    private Position3f positionAtBase(final Entity vehicle) {
        return new Position3f(this.position.x(), vehicle.position().y() - vehicle.eyeOffset() + this.eyeOffset(), this.position.z());
    }

    public void setPaddling(final boolean left, final boolean right) {
        this.paddlingLeft = left;
        this.paddlingRight = right;
    }

    public boolean isPaddlingLeft() {
        return this.paddlingLeft;
    }

    public boolean isPaddlingRight() {
        return this.paddlingRight;
    }

    public void updateVehicleMovement(final Position3f javaPosition, final float javaYaw, final float javaPitch,
                                      final boolean onGround) {
        final Entity vehicle = this.controlledVehicle();
        if (vehicle == null) {
            return;
        }
        if (vehicle.isBoat() && !this.steeringVehicle) {
            this.vehiclePredictions.reset(this.age);
        }
        this.movedVehicle = true;
        this.steeringVehicle = true;
        this.updateVehiclePrediction(vehicle, javaPosition.add(0F, vehicle.eyeOffset(), 0F),
            new Position2f(javaPitch, vehicle.bedrockYaw(javaYaw)), onGround);
    }

    public void updateVehiclePrediction(final Entity vehicle, final Position3f bedrockPosition,
                                        final Position2f bedrockRotation, final boolean onGround) {
        vehicle.setPosition(bedrockPosition);
        vehicle.setRotation(new Position3f(bedrockRotation.x(), bedrockRotation.y(), bedrockRotation.y()));
        vehicle.setOnGround(onGround);
    }

    public Entity controlledVehicle() {
        final Entity vehicle = this.mountRuntimeId != -1 ? this.user.get(EntityTracker.class).getEntityByRid(this.mountRuntimeId) : null;
        if (vehicle == null || vehicle.position() == null || !vehicle.isControlledBy(this.uniqueId)) {
            return null;
        }
        // Bedrock takes the reported position as the player's own once it removes the rider. The
        // vehicle's position is lower than the player's eyes and would leave them in the ground.
        if (this.isDismounting()) {
            return null;
        }
        return vehicle.isClientPredictedVehicle() && this.initiallySpawned && !this.isDead() && this.dimensionChangeInfo == null ? vehicle : null;
    }

    public Entity clientPredictedVehicle() {
        final Entity vehicle = this.controlledVehicle();
        // Only advertise a horse on ticks Java actually steered it. An earlier tick can
        // still receive a correction while the current one has no MOVE_VEHICLE.
        return vehicle != null && (vehicle.isBoat() || this.steeringVehicle) ? vehicle : null;
    }

    void resetVehiclePrediction() {
        this.steeringVehicle = false;
        this.movedVehicle = false;
        this.vehiclePredictions.reset(this.age);
    }

    public void syncVehiclePosition(final Entity vehicle, final Position3f position, final Position2f rotation, final boolean onGround) {
        this.vehiclePredictions.reset(this.age);
        this.updateVehiclePrediction(vehicle, position, rotation, onGround);
    }

    public void updateRiderPosition(final double[] feet) {
        if (this.mountRuntimeId != -1 && feet != null) {
            this.position = new Position3f((float) feet[0], (float) feet[1] + this.eyeOffset(), (float) feet[2]);
        }
    }

    public static Position2f bedrockBoatRotation(final float javaYaw, final float javaPitch) {
        return new Position2f(javaPitch, MathUtil.wrapDegrees(javaYaw + 90F));
    }

    @Override
    public void setMountEntityRuntimeId(final long runtimeId) {
        if (this.mountRuntimeId != runtimeId) {
            this.dismountRequestTick = NO_DISMOUNT;
            if (runtimeId != -1) {
                this.liftedOutOfSeat = false;
            }
            this.paddlingLeft = false;
            this.paddlingRight = false;
            this.resetVehiclePrediction();
            this.movementPredictions.reset(this.age);
        }
        super.setMountEntityRuntimeId(runtimeId);
    }

    public void sendPlayerPositionPacketToClient(final Set<Relative> relatives) {
        final PacketWrapper playerPosition = PacketWrapper.create(ClientboundPackets26_4.PLAYER_POSITION, this.user);
        this.writePlayerPositionPacketToClient(playerPosition, relatives, true);
        playerPosition.send(BedrockProtocol.class);
    }

    public void writePlayerPositionPacketToClient(final PacketWrapper wrapper, final Set<Relative> relatives, final boolean fakeTeleport) {
        this.movementPredictions.reset(this.age);
        this.writePositionPacketToClient(wrapper, relatives, fakeTeleport, Position3f.ZERO, Position3f.ZERO);
    }

    public void writeMovementCorrectionPacketToClient(final PacketWrapper wrapper, final Set<Relative> relatives,
                                                      final Position3f velocity) {
        this.writePositionPacketToClient(wrapper, relatives, true, velocity, Position3f.ZERO);
    }

    public void writeHorizontalAdjustmentToClient(final PacketWrapper wrapper, final Position3f offset) {
        this.writePositionPacketToClient(wrapper, EnumSet.range(Relative.X, Relative.DELTA_Z), true, Position3f.ZERO, offset);
    }

    public void noteExternalMotion(final long serverTick) {
        this.movementPredictions.noteExternalMotion(serverTick, this.age, this.clientWaterContact
            || !this.isOnGround() && this.movementPredictions.recentlyInWater(this.age));
    }

    public boolean takeExternalMotionCorrection(final long correctionTick) {
        return this.movementPredictions.takeExternalMotionCorrection(correctionTick, this.age);
    }

    private void writePositionPacketToClient(final PacketWrapper wrapper, final Set<Relative> relatives,
                                              final boolean fakeTeleport, final Position3f velocity, final Position3f offset) {
        this.pendingTeleportId = this.teleportId.getAndIncrement();
        // Local resyncs can overlap a real teleport on a delayed connection.
        if (!fakeTeleport) {
            this.bedrockTeleportId = this.pendingTeleportId;
            this.pendingTeleportPosition = this.position;
            this.authInputData.remove(PlayerAuthInputData.HandledTeleport);
        }

        wrapper.write(Types.VAR_INT, this.pendingTeleportId * (fakeTeleport ? -1 : 1)); // teleport id
        wrapper.write(Types.DOUBLE, relatives.contains(Relative.X) ? (double) offset.x() : (double) this.position.x()); // x
        wrapper.write(Types.DOUBLE, relatives.contains(Relative.Y) ? 0D : (double) (this.position.y() - this.eyeOffset())); // y
        wrapper.write(Types.DOUBLE, relatives.contains(Relative.Z) ? (double) offset.z() : (double) this.position.z()); // z
        wrapper.write(Types.DOUBLE, (double) velocity.x()); // velocity x
        wrapper.write(Types.DOUBLE, (double) velocity.y()); // velocity y
        wrapper.write(Types.DOUBLE, (double) velocity.z()); // velocity z
        wrapper.write(Types.FLOAT, relatives.contains(Relative.Y_ROT) ? 0F : this.rotation.y()); // yaw
        wrapper.write(Types.FLOAT, relatives.contains(Relative.X_ROT) ? 0F : this.rotation.x()); // pitch
        wrapper.write(Types.INT, EnumUtil.getIntBitmaskFromEnumSet(relatives, Relative::ordinal)); // flags
    }

    public void sendPlayerActionPacketToServer(final PlayerActionType action) {
        this.sendPlayerActionPacketToServer(action, 0);
    }

    public void sendPlayerActionPacketToServer(final PlayerActionType action, final int direction) {
        this.sendPlayerActionPacketToServer(action, new BlockPosition(0, 0, 0), direction);
    }

    public void sendPlayerActionPacketToServer(final PlayerActionType action, final BlockPosition blockPosition, final int direction) {
        final PacketWrapper playerAction = PacketWrapper.create(ServerboundBedrockPackets.PLAYER_ACTION, this.user);
        playerAction.write(BedrockTypes.UNSIGNED_VAR_LONG, this.runtimeId); // entity runtime id
        playerAction.write(BedrockTypes.VAR_INT, action.getValue()); // action
        playerAction.write(BedrockTypes.BLOCK_POSITION, blockPosition); // block position
        playerAction.write(BedrockTypes.BLOCK_POSITION, new BlockPosition(0, 0, 0)); // result position
        playerAction.write(BedrockTypes.VAR_INT, direction); // facing
        playerAction.sendToServer(BedrockProtocol.class);
    }

    public void sendSwingPacketToServer() {
        this.sendSwingPacketToServer(ActorSwingSource.Attack);
    }

    public boolean repeatMiningSwing() {
        // Java sends a punch every tick, but the arm takes six ticks to swing.
        if (this.blockBreakingInfo == null || this.age - this.lastMiningSwingTick < 6) {
            return false;
        }
        this.lastMiningSwingTick = this.age;
        return true;
    }

    public void sendSwingPacketToServer(final ActorSwingSource source) {
        if (source == ActorSwingSource.Mine) {
            this.lastMiningSwingTick = this.age;
        }
        final PacketWrapper animate = PacketWrapper.create(ServerboundBedrockPackets.ANIMATE, this.user);
        PlayerActionPacketFactory.writeSwing(animate, this.runtimeId, source);
        animate.sendToServer(BedrockProtocol.class);
    }

    public void updatePlayerPosition(final short flags) {
        final boolean newOnGround = (flags & MovePlayerFlag.ON_GROUND.getBit()) != 0;
        final boolean newHorizontalCollision = (flags & MovePlayerFlag.HORIZONTAL_COLLISION.getBit()) != 0;
        if (!this.preMove(null, null, newOnGround, newHorizontalCollision)) {
            return;
        }

        this.onGround = newOnGround;
        this.horizontalCollision = newHorizontalCollision;
    }

    public void updatePlayerPosition(final double x, final double y, final double z, final short flags) {
        final Position3f newPosition = new Position3f((float) x, (float) y + this.eyeOffset(), (float) z);
        final boolean newOnGround = (flags & MovePlayerFlag.ON_GROUND.getBit()) != 0;
        final boolean newHorizontalCollision = (flags & MovePlayerFlag.HORIZONTAL_COLLISION.getBit()) != 0;
        if (!this.preMove(newPosition, null, newOnGround, newHorizontalCollision)) {
            return;
        }

        this.position = newPosition;
        this.onGround = newOnGround;
        this.horizontalCollision = newHorizontalCollision;
    }

    public void updatePlayerPosition(final double x, final double y, final double z, final float yaw, final float pitch, final short flags) {
        final Position3f newPosition = new Position3f((float) x, (float) y + this.eyeOffset(), (float) z);
        final Position3f newRotation = new Position3f(pitch, yaw, yaw);
        final boolean newOnGround = (flags & MovePlayerFlag.ON_GROUND.getBit()) != 0;
        final boolean newHorizontalCollision = (flags & MovePlayerFlag.HORIZONTAL_COLLISION.getBit()) != 0;
        if (!this.preMove(newPosition, newRotation, newOnGround, newHorizontalCollision)) {
            return;
        }

        this.position = newPosition;
        this.rotation = newRotation;
        this.onGround = newOnGround;
        this.horizontalCollision = newHorizontalCollision;
    }

    public void updatePlayerPosition(final float yaw, final float pitch, final short flags) {
        final Position3f newRotation = new Position3f(pitch, yaw, yaw);
        final boolean newOnGround = (flags & MovePlayerFlag.ON_GROUND.getBit()) != 0;
        final boolean newHorizontalCollision = (flags & MovePlayerFlag.HORIZONTAL_COLLISION.getBit()) != 0;
        if (!this.preMove(null, newRotation, newOnGround, newHorizontalCollision)) {
            return;
        }

        this.rotation = newRotation;
        this.onGround = newOnGround;
        this.horizontalCollision = newHorizontalCollision;
    }

    public void confirmTeleport(final int teleportId) {
        if (teleportId < 0) { // Fake teleport
            if (this.pendingTeleportId == -teleportId) {
                this.pendingTeleportId = 0;
                this.waitingForPositionSync = false;
            }
        } else if (teleportId > 0 && this.bedrockTeleportId == teleportId) {
            this.bedrockTeleportId = 0;
            if (this.pendingTeleportId == teleportId) {
                this.pendingTeleportId = 0;
                this.waitingForPositionSync = false;
            }
            this.serverSideTeleportConfirmed = true;
            if (!this.initiallySpawned) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received teleport confirm for teleport id " + teleportId + " but player is not spawned yet");
            }
            this.authInputData.add(PlayerAuthInputData.HandledTeleport);
        }
    }

    // Java may already have sent its next sprint step before CLIENT_TICK_END.
    // The single HandledTeleport input must still acknowledge the actual destination.
    public Position3f authInputPosition() {
        return this.pendingTeleportPosition != null && this.authInputData.contains(PlayerAuthInputData.HandledTeleport)
            ? this.pendingTeleportPosition : this.position;
    }

    public Position3f prevPosition() {
        return this.prevPosition;
    }

    public boolean prevOnGround() {
        return this.prevOnGround;
    }

    public Position3f replayGlideVelocity(final long tick, final Position3f velocity) {
        return this.movementPredictions.replayGlideVelocity(tick, velocity);
    }

    public void recordMovementPrediction(final Position3f movement) {
        this.recordMovementPrediction(movement, null);
    }

    public void recordMovementPrediction(final Position3f movement, final Position3f glideVelocity) {
        if (this.isOnClimbable() && movement.y() > 0F) {
            this.movementPredictions.recordClimbing(this.age);
        }
        this.movementPredictions.record(
            this.age, this.authInputPosition(), movement, this.onGround, this.horizontalCollision,
            this.hasContinuousVerticalMovement(),
            this.gameSession.getMovementRewindHistorySize(), glideVelocity
        );
    }

    public void recordTakeoff() {
        this.movementPredictions.recordTakeoff(this.age);
    }

    private int vehicleHistorySize(final Entity vehicle) {
        final int size = this.gameSession.getMovementRewindHistorySize();
        return vehicle.isBoat() ? size : Math.max(0, Math.min(MAX_HORSE_HISTORY_TICKS, size));
    }

    public Position3f recordVehiclePrediction(final Entity vehicle, final float[] velocitySnapshot) {
        final Position3f position = vehicle.position();
        final Position3f movement = this.vehiclePredictions.movementSinceLastSnapshot(position);
        final Position3f velocity = velocitySnapshot == null ? movement
            : new Position3f(velocitySnapshot[0], velocitySnapshot[1], velocitySnapshot[2]);
        this.vehiclePredictions.recordVehicle(this.age, position, movement, vehicle.isOnGround(),
            this.vehicleHistorySize(vehicle), new MovementPredictionTracker.VehicleMotion(
                velocity, new Position2f(vehicle.rotation().x(), vehicle.rotation().y())));
        return velocity;
    }

    public MovementPredictionTracker.VehicleMotion replayVehicleMotion(final long tick, final Position3f velocity,
                                                                        final Position2f rotation) {
        return this.vehiclePredictions.replayVehicleMotion(tick, new MovementPredictionTracker.VehicleMotion(velocity, rotation));
    }

    public MovementPredictionTracker.Correction replayVehicleCorrection(final Entity vehicle, final long tick,
                                                                         final Position3f position, final Position3f velocity,
                                                                         final boolean onGround) {
        if (!this.vehiclePredictions.acceptsCorrection(tick, this.age, this.vehicleHistorySize(vehicle))) {
            return null;
        }
        if (!vehicle.isBoat()) {
            return this.vehiclePredictions.replayHorse(tick, position, onGround, vehicle.position(), vehicle.isOnGround());
        }
        return this.vehiclePredictions.replay(tick, position, velocity, onGround, this.age, vehicle.position(),
            vehicle.isOnGround(), false, false, false);
    }

    public boolean acceptsMovementCorrection(final long tick) {
        return this.movementPredictions.acceptsCorrection(tick, this.age, this.gameSession.getMovementRewindHistorySize());
    }

    public MovementPredictionTracker.Correction replayMovementCorrection(final long tick, final Position3f position,
                                                                          final Position3f velocity, final boolean onGround) {
        final boolean verticalStabilizationInput = this.inputFlags.contains(InputFlag.SHIFT);
        return this.movementPredictions.replay(
            tick, position, velocity, onGround, this.age, this.position, this.onGround, this.horizontalCollision,
            verticalStabilizationInput, this.hasContinuousVerticalMovement()
        );
    }

    /** True when Java is moving vertically without normal gravity/jump reconciliation. */
    public boolean hasContinuousVerticalMovement() {
        return this.abilities.getBooleanValue(AbilitiesIndex.Flying) || this.isOnClimbable() || this.clientWaterContact;
    }

    public void updateMovementEnvironment(final boolean climbing, final boolean waterContact) {
        this.clientClimbing = climbing;
        this.clientWaterContact = waterContact;
        if (waterContact) {
            this.movementPredictions.recordWaterContact(this.age);
        }
    }

    public boolean isWaterAt(final float y) {
        final ChunkTracker chunks = this.user.get(ChunkTracker.class);
        final BlockStateRewriter rewriter = this.user.get(BlockStateRewriter.class);
        if (chunks == null || rewriter == null) {
            return false;
        }
        final BlockPosition block = new BlockPosition((int) Math.floor(this.position.x()),
            (int) Math.floor(y), (int) Math.floor(this.position.z()));
        return isWater(rewriter.blockState(chunks.getBlockState(block)))
            || isWater(rewriter.blockState(chunks.getBlockState(1, block)));
    }

    private static boolean isWater(final BlockState state) {
        return state != null && ("water".equals(state.identifier()) || "flowing_water".equals(state.identifier()));
    }

    public boolean isRiding() {
        return this.mountRuntimeId != -1;
    }

    public boolean isOnLadder() {
        final ChunkTracker chunks = this.user.get(ChunkTracker.class);
        final BlockStateRewriter rewriter = this.user.get(BlockStateRewriter.class);
        if (chunks == null || rewriter == null) {
            return false;
        }
        final BlockPosition feet = new BlockPosition((int) Math.floor(this.position.x()),
            (int) Math.floor(this.position.y() - this.eyeOffset() + 0.001F), (int) Math.floor(this.position.z()));
        final BlockState state = rewriter.blockState(chunks.getBlockState(feet));
        return state != null && "ladder".equals(state.identifier());
    }

    /**
     * Uses both Bedrock's entity state and the translated world state. The latter avoids a
     * one-or-more-tick metadata delay when Java starts climbing a ladder or vine.
     */
    public boolean isOnClimbable() {
        if (this.clientClimbing || this.hasEntityFlag(ActorFlags.WALLCLIMBING)
            || this.hasEntityFlag(ActorFlags.IN_ASCENDABLE_BLOCK)
            || this.hasEntityFlag(ActorFlags.IN_SCAFFOLDING)) {
            return true;
        }

        final ChunkTracker chunkTracker = this.user.get(ChunkTracker.class);
        final BlockStateRewriter blockStateRewriter = this.user.get(BlockStateRewriter.class);
        if (chunkTracker == null || blockStateRewriter == null) {
            return false;
        }

        final int x = (int) Math.floor(this.position.x());
        final int z = (int) Math.floor(this.position.z());
        final float feetY = this.position.y() - this.eyeOffset();
        final int feetBlockY = (int) Math.floor(feetY + 0.001F);
        return this.isClimbable(chunkTracker, blockStateRewriter, new BlockPosition(x, feetBlockY, z))
            || this.isClimbable(chunkTracker, blockStateRewriter, new BlockPosition(x, feetBlockY + 1, z));
    }

    private boolean isClimbable(final ChunkTracker chunkTracker, final BlockStateRewriter blockStateRewriter,
                                final BlockPosition position) {
        final BlockState blockState =
            blockStateRewriter.blockState(chunkTracker.getBlockState(position));
        return blockState != null && isClimbableBlockIdentifier(blockState.identifier());
    }

    public static boolean isClimbableBlockIdentifier(final String identifier) {
        return switch (identifier) {
            case "ladder", "vine", "scaffolding", "weeping_vines", "weeping_vines_plant",
                 "twisting_vines", "twisting_vines_plant", "cave_vines",
                 "cave_vines_body_with_berries", "cave_vines_head_with_berries" -> true;
            default -> false;
        };
    }

    public Set<PlayerAuthInputData> authInputData() {
        return this.authInputData;
    }

    public void addAuthInputData(final PlayerAuthInputData data) {
        this.authInputData.add(data);
    }

    public void addAuthInputData(final PlayerAuthInputData... data) {
        this.authInputData.addAll(Arrays.asList(data));
    }

    public List<AuthInputBlockAction> authInputBlockActions() {
        return this.authInputBlockActions;
    }

    public void addAuthInputBlockAction(final AuthInputBlockAction blockAction) {
        this.authInputData.add(PlayerAuthInputData.PerformBlockActions);
        this.authInputBlockActions.add(blockAction);
    }

    @Override
    public void setPosition(final Position3f position) {
        super.setPosition(position);
        this.prevPosition = position;
    }

    @Override
    public void setOnGround(final boolean onGround) {
        super.setOnGround(onGround);
        this.prevOnGround = onGround;
    }

    @Override
    public String name() {
        final PlayerListStorage playerList = this.user.get(PlayerListStorage.class);
        final Pair<Long, String> entry = playerList.getPlayer(this.javaUuid);
        if (entry != null) {
            return entry.value();
        }

        return this.name;
    }

    @Override
    public void setAbilities(final PlayerAbilities abilities) {
        final PacketWrapper playerAbilities = PacketWrapper.create(ClientboundPackets26_4.PLAYER_ABILITIES, this.user);
        this.setAbilities(abilities, playerAbilities);
        playerAbilities.send(BedrockProtocol.class);
    }

    public void setAbilities(final PlayerAbilities abilities, final PacketWrapper javaAbilities) {
        final PlayerAbilities prevAbilities = this.abilities;
        super.setAbilities(abilities);

        if (abilities.commandPermission() != prevAbilities.commandPermission()) {
            final CommandsStorage commandsStorage = this.user.get(CommandsStorage.class);
            if (commandsStorage != null) {
                commandsStorage.updateCommandTree();
            }
        }

        final PlayerPermissionLevel playerPermission = PlayerPermissionLevel.getByValue(abilities.playerPermission());
        if (playerPermission == PlayerPermissionLevel.Operator || (playerPermission == PlayerPermissionLevel.Custom && abilities.getBooleanValue(AbilitiesIndex.OperatorCommands))) {
            PacketFactory.sendJavaEntityEvent(this.user, this, EntityEvent.PERMISSION_LEVEL_OWNERS);
        } else {
            PacketFactory.sendJavaEntityEvent(this.user, this, EntityEvent.PERMISSION_LEVEL_ALL);
        }

        byte flags = 0;
        if (abilities.getBooleanValue(AbilitiesIndex.Invulnerable)) {
            flags |= AbilitiesFlag.INVULNERABLE.getBit();
        }
        if (abilities.getBooleanValue(AbilitiesIndex.Flying)) {
            flags |= AbilitiesFlag.FLYING.getBit();
        }
        if (abilities.getBooleanValue(AbilitiesIndex.MayFly)) {
            flags |= AbilitiesFlag.CAN_FLY.getBit();
        }
        if (abilities.getBooleanValue(AbilitiesIndex.Instabuild)) {
            flags |= AbilitiesFlag.INSTABUILD.getBit();
        }
        javaAbilities.write(Types.BYTE, flags); // flags
        javaAbilities.write(Types.FLOAT, abilities.getFloatValue(AbilitiesIndex.FlySpeed)); // fly speed
        javaAbilities.write(Types.FLOAT, abilities.getFloatValue(AbilitiesIndex.WalkSpeed)); // walk speed
    }

    // A saved zero-health player may be revived by the first live health update alone.
    // Once alive, ordinary deaths must use the normal Bedrock respawn handshake.
    void trackJoinHealth(final float health) {
        this.deadOnJoin = (this.deadOnJoin || !this.initiallySpawned) && health <= 0F;
        if (health > 0F) {
            this.awaitingRespawn = false;
        } else {
            this.resetVehiclePrediction();
            this.endCredits = EndCredits.IDLE;
        }
    }

    public boolean startEndCredits(final long runtimeId) {
        if (runtimeId != this.runtimeId() || this.endCredits != EndCredits.IDLE || this.isDead()) {
            return false;
        }
        this.endCredits = EndCredits.SHOWING;
        return true;
    }

    public boolean finishEndCredits() {
        if (this.endCredits != EndCredits.SHOWING || this.isDead()) {
            return false;
        }
        this.endCredits = EndCredits.AWAITING_TRANSFER;
        return true;
    }

    // Immediate respawn may trigger multiple Java commands from the same death.
    // Ignore duplicate win-screen callbacks until the host moves us out of the End.
    public boolean beginRespawnRequest() {
        if (!this.isDead()) {
            return this.endCredits == EndCredits.IDLE;
        }
        if (this.awaitingRespawn) {
            return false;
        }
        this.awaitingRespawn = true;
        return true;
    }

    public boolean isDeadOnJoin() {
        return this.deadOnJoin && this.isDead();
    }

    public boolean isInitiallySpawned() {
        return this.initiallySpawned;
    }

    public void setInitiallySpawned() {
        this.initiallySpawned = true;
    }

    public DimensionChangeInfo dimensionChangeInfo() {
        return this.dimensionChangeInfo;
    }

    public void setDimensionChangeInfo(final DimensionChangeInfo dimensionChangeInfo) {
        if (dimensionChangeInfo != null) {
            this.resetVehiclePrediction();
            this.endCredits = EndCredits.IDLE;
        }
        this.dimensionChangeInfo = dimensionChangeInfo;
    }

    public void markJavaDimensionRespawnSent() {
        this.javaDimensionRespawnTick = this.age;
    }

    public boolean consumeRecentJavaDimensionRespawn() {
        final long elapsedTicks = this.age - this.javaDimensionRespawnTick;
        this.javaDimensionRespawnTick = Long.MIN_VALUE;
        return elapsedTicks >= 0 && elapsedTicks <= 20;
    }

    public Set<InputFlag> inputFlags() {
        return this.inputFlags;
    }

    public void setInputFlags(final Set<InputFlag> inputFlags) {
        this.inputFlags = inputFlags;
    }

    public Set<InputFlag> prevInputFlags() {
        return this.prevInputFlags;
    }

    /** The input before {@link #prevInputFlags()}. */
    public Set<InputFlag> earlierInputFlags() {
        return this.earlierInputFlags;
    }

    public boolean horizontalCollision() {
        return this.horizontalCollision;
    }

    public void setHorizontalCollision(final boolean horizontalCollision) {
        this.horizontalCollision = horizontalCollision;
    }

    static double sneakingSpeed(final BedrockItem leggings) {
        if (leggings != null && !leggings.isEmpty() && leggings.tag() != null && leggings.tag().get("ench") instanceof ListTag<?> enchantments) {
            for (final Object entry : enchantments) {
                if (entry instanceof CompoundTag enchantment
                        && enchantment.get("id") instanceof ShortTag id && id.asInt() == Enchant_Type.SwiftSneak.getValue()
                        && enchantment.get("lvl") instanceof ShortTag level && level.asInt() > 0) {
                    return 0.3D + 0.15D * Math.min(3, level.asInt());
                }
            }
        }
        return 0.3D;
    }

    public void sendInteractionRanges() {
        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_4.UPDATE_ATTRIBUTES, this.user);
        writeInteractionRanges(packet, this.javaId, this.javaGameMode, BedrockProtocol.MAPPINGS.getJavaEntityAttributes());
        packet.send(BedrockProtocol.class);
    }

    // Bedrock crosshair input reaches five blocks in both modes. Only Creative extends entity targeting.
    static void writeInteractionRanges(final PacketWrapper packet, final int entityId, final GameMode gameMode, final Map<String, Integer> attributes) {
        packet.write(Types.VAR_INT, entityId);
        packet.write(Types.VAR_INT, 2);
        packet.write(Types.VAR_INT, attributes.get(Attributes.BLOCK_INTERACTION_RANGE));
        packet.write(Types.DOUBLE, 5D);
        packet.write(Types.VAR_INT, 0); // modifier count
        packet.write(Types.VAR_INT, attributes.get(Attributes.ENTITY_INTERACTION_RANGE));
        packet.write(Types.DOUBLE, gameMode == GameMode.CREATIVE ? 5D : 3D);
        packet.write(Types.VAR_INT, 0); // modifier count
    }

    // Java relies on the server to synchronize this attribute when leggings change.
    public float syncSneakingSpeed(final InventoryTracker inventory) {
        final double speed = sneakingSpeed(inventory.getArmorContainer().getItem(2));
        if (this.sneakingSpeed != speed) {
            final PacketWrapper attributes = PacketWrapper.create(ClientboundPackets26_4.UPDATE_ATTRIBUTES, this.user);
            attributes.write(Types.VAR_INT, this.javaId);
            attributes.write(Types.VAR_INT, 1);
            attributes.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaEntityAttributes().get(Attributes.SNEAKING_SPEED));
            attributes.write(Types.DOUBLE, speed);
            attributes.write(Types.VAR_INT, 0);
            attributes.send(BedrockProtocol.class);
            this.sneakingSpeed = speed;
        }
        return (float) speed;
    }

    public boolean isSneaking() {
        return this.sneaking;
    }

    public void setSneaking(final boolean sneaking) {
        this.sneaking = sneaking;
    }

    public void setConsuming(final boolean consuming) {
        if (consuming && !this.consuming) {
            this.addAuthInputData(PlayerAuthInputData.StartUsingItem);
        }
        this.consuming = consuming;
    }

    public boolean isSprinting() {
        return this.sprinting;
    }

    public void setSprinting(final boolean sprinting) {
        this.sprinting = sprinting;

        final EntityAttribute oldMovementAttribute = this.attributes.get("minecraft:movement");
        final List<EntityAttribute.Modifier> modifiers = new ArrayList<>(Arrays.asList(oldMovementAttribute.modifiers()));
        modifiers.removeIf(modifier -> modifier.id().equals(SPRINT_BOOST.id()) && modifier.name().equals(SPRINT_BOOST.name()) && modifier.operation() == SPRINT_BOOST.operation());
        if (this.sprinting) {
            modifiers.add(SPRINT_BOOST);
        }
        final EntityAttribute newMovementAttribute = oldMovementAttribute.withModifiers(modifiers.toArray(new EntityAttribute.Modifier[0]));
        // Compute the current value, as the client only updates it when a modifier is changed by itself
        this.updateAttributes(new EntityAttribute[]{newMovementAttribute.withValue(newMovementAttribute.computeCurrentValue())});
    }

    public boolean isGliding() {
        return this.gliding;
    }

    public void setGliding(final boolean gliding) {
        this.gliding = gliding;
    }

    public GameType gameType() {
        return this.gameType;
    }

    public void setGameType(final GameType gameType) {
        this.gameType = gameType;
        this.updateJavaGameMode();
    }

    public GameMode javaGameMode() {
        return this.javaGameMode;
    }

    public void updateJavaGameMode() {
        this.javaGameMode = GameTypeRewriter.getEffectiveGameMode(this.gameType, this.gameSession.getLevelGameType());

        final PlayerAbilities.AbilitiesLayer abilitiesLayer = this.abilities.getOrCreateCacheLayer();
        switch (this.javaGameMode) {
            case CREATIVE -> {
                abilitiesLayer.setAbility(AbilitiesIndex.Invulnerable, true);
                abilitiesLayer.setAbility(AbilitiesIndex.MayFly, true);
                abilitiesLayer.setAbility(AbilitiesIndex.Instabuild, true);
                abilitiesLayer.setAbility(AbilitiesIndex.NoClip, false);
            }
            case SPECTATOR -> {
                abilitiesLayer.setAbility(AbilitiesIndex.Invulnerable, true);
                abilitiesLayer.setAbility(AbilitiesIndex.Flying, true);
                abilitiesLayer.setAbility(AbilitiesIndex.MayFly, true);
                abilitiesLayer.setAbility(AbilitiesIndex.Instabuild, false);
                abilitiesLayer.setAbility(AbilitiesIndex.NoClip, true);
            }
            default -> {
                abilitiesLayer.setAbility(AbilitiesIndex.Invulnerable, false);
                abilitiesLayer.setAbility(AbilitiesIndex.Flying, false);
                abilitiesLayer.setAbility(AbilitiesIndex.MayFly, false);
                abilitiesLayer.setAbility(AbilitiesIndex.Instabuild, false);
                abilitiesLayer.setAbility(AbilitiesIndex.NoClip, false);
            }
        }
    }

    public boolean checkCancelSwingPacket() {
        final boolean cancel = this.cancelNextSwingPacket;
        this.cancelNextSwingPacket = false;
        return cancel;
    }

    public void cancelNextSwingPacket() {
        this.cancelNextSwingPacket = true;
    }

    public BlockBreakingInfo blockBreakingInfo() {
        return this.blockBreakingInfo;
    }

    public void setLocalSwimStroke(final boolean active) {
        this.localSwimStroke = active;
    }

    public boolean localSwimStroke() {
        return this.localSwimStroke && this.sprinting && !this.isOnGround() && !this.isRiding() && !this.isDead();
    }

    public boolean clientSwimming() {
        return this.clientSwimming;
    }

    public void setClientSwimming(final boolean swimming) {
        this.clientSwimming = swimming;
    }

    public void setBlockBreakingInfo(final BlockBreakingInfo blockBreakingInfo) {
        this.blockBreakingInfo = blockBreakingInfo;
    }

    @Override
    protected boolean translateAttribute(final EntityAttribute attribute, final PacketWrapper javaAttributes, final AtomicInteger attributeCount, final List<EntityData> javaEntityData) {
        // Java removes its sprint modifier immediately when Shift is pressed.
        // Folding our own boost into the base leaves one extra sprint step until
        // the following attribute update. Preserve unrelated server modifiers.
        if ("minecraft:movement".equals(attribute.name()) && Arrays.asList(attribute.modifiers()).contains(SPRINT_BOOST)) {
            javaAttributes.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaEntityAttributes().get(Attributes.MOVEMENT_SPEED));
            javaAttributes.write(Types.DOUBLE, attribute.computeClampedValue() / (1D + SPRINT_BOOST.amount()));
            javaAttributes.write(Types.VAR_INT, 1);
            javaAttributes.write(Types.STRING, "minecraft:sprinting");
            javaAttributes.write(Types.DOUBLE, (double) SPRINT_BOOST.amount());
            javaAttributes.write(Types.BYTE, (byte) 2); // add_multiplied_total
            attributeCount.incrementAndGet();
            return true;
        }
        return switch (attribute.name()) {
            case "minecraft:health", "minecraft:player.hunger", "minecraft:player.saturation" -> {
                final EntityAttribute health = attribute.name().equals("minecraft:health") ? attribute : this.attributes.get("minecraft:health");
                final EntityAttribute hunger = attribute.name().equals("minecraft:player.hunger") ? attribute : this.attributes.get("minecraft:player.hunger");
                final EntityAttribute saturation = attribute.name().equals("minecraft:player.saturation") ? attribute : this.attributes.get("minecraft:player.saturation");
                if (attribute.name().equals("minecraft:health")) {
                    this.trackJoinHealth(health.computeClampedValue());
                }
                final PacketWrapper setHealth = PacketWrapper.create(ClientboundPackets26_4.SET_HEALTH, this.user);
                setHealth.write(Types.FLOAT, health.computeClampedValue()); // health
                setHealth.write(Types.VAR_INT, (int) hunger.computeClampedValue()); // food
                setHealth.write(Types.FLOAT, saturation.computeClampedValue()); // saturation
                setHealth.send(BedrockProtocol.class);

                if (attribute.name().equals("minecraft:health")) { // Call super to translate max health
                    yield super.translateAttribute(attribute, javaAttributes, attributeCount, javaEntityData);
                } else {
                    yield true;
                }
            }
            case "minecraft:player.experience", "minecraft:player.level" -> {
                final EntityAttribute experience = attribute.name().equals("minecraft:player.experience") ? attribute : this.attributes.get("minecraft:player.experience");
                final EntityAttribute level = attribute.name().equals("minecraft:player.level") ? attribute : this.attributes.get("minecraft:player.level");
                final PacketWrapper setExperience = PacketWrapper.create(ClientboundPackets26_4.SET_EXPERIENCE, this.user);
                setExperience.write(Types.FLOAT, experience.computeClampedValue()); // bar progress
                setExperience.write(Types.VAR_INT, (int) level.computeClampedValue()); // experience level
                setExperience.write(Types.VAR_INT, 0); // total experience
                setExperience.send(BedrockProtocol.class);
                yield true;
            }
            case "minecraft:player.exhaustion" -> true; // Ignore exhaustion
            default -> super.translateAttribute(attribute, javaAttributes, attributeCount, javaEntityData);
        };
    }

    private boolean preMove(final Position3f newPosition, final Position3f newRotation, final boolean newOnGround,
                            final boolean newHorizontalCollision) {
        // Java acknowledges the absolute host teleport before sending moves from
        // the destination. In-flight moves still belong to the previous location.
        // Recording one here would replay the teleport itself on a late correction.
        // Local correction IDs are independent and must not end this wait.
        if (this.bedrockTeleportId != 0) {
            return false;
        }

        final ChunkTracker chunkTracker = this.user.get(ChunkTracker.class);

        // Allow position packet which is sent immediately after confirming a teleport
        if (this.serverSideTeleportConfirmed) {
            this.serverSideTeleportConfirmed = false;
            return true;
        }
        // Waiting for position sync
        if (this.waitingForPositionSync) {
            return false;
        }
        // Not spawned yet or respawning
        if (!this.initiallySpawned || this.dimensionChangeInfo != null) {
            if (newPosition != null && !this.position.equals(newPosition)) {
                this.sendPlayerPositionPacketToClient(Relative.NONE);
            }
            return false;
        }
        // Is in unloaded chunk
        if (chunkTracker.isInUnloadedChunkSection(this.position)) {
            this.wasInsideUnloadedChunk = true;
            if (newPosition != null && !this.position.equals(newPosition)) {
                this.waitingForPositionSync = true;
                this.sendPlayerPositionPacketToClient(Relative.ROTATION);
            }
            return false;
        } else if (this.wasInsideUnloadedChunk) {
            this.wasInsideUnloadedChunk = false;
            this.waitingForPositionSync = true;
            this.sendPlayerPositionPacketToClient(Relative.ROTATION);
            return false;
        }
        // Loaded -> Unloaded chunk
        if (newPosition != null && chunkTracker.isInUnloadedChunkSection(newPosition)) {
            this.waitingForPositionSync = true;
            this.sendPlayerPositionPacketToClient(Relative.ROTATION);
            return false;
        }

        if (newPosition != null && !this.position.equals(newPosition)) {
            return true;
        } else if (newRotation != null && !this.rotation.equals(newRotation)) {
            return true;
        } else if (this.onGround != newOnGround || this.horizontalCollision != newHorizontalCollision) {
            return true;
        }

        return false;
    }

    private enum EndCredits {
        IDLE, SHOWING, AWAITING_TRANSFER
    }

    public record DimensionChangeInfo(Long loadingScreenId, boolean respawning) {

        public DimensionChangeInfo(final Long loadingScreenId) {
            this(loadingScreenId, false);
        }

        public boolean usesLoadingScreen() {
            return this.loadingScreenId != null || !this.respawning;
        }

    }

    public record BlockBreakingInfo(BlockPosition position, Direction direction) {
    }

    public record AuthInputBlockAction(PlayerActionType action, BlockPosition position, int direction) {

        public AuthInputBlockAction(final PlayerActionType action) {
            this(action, null, -1);
        }

    }

}
