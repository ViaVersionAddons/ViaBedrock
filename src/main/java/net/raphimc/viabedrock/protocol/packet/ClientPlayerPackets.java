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
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.Vector3d;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandlers;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import com.viaversion.viaversion.util.Pair;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.BitSets;
import net.raphimc.viabedrock.api.util.EnumUtil;
import net.raphimc.viabedrock.api.util.MathUtil;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.Dimension;
import net.raphimc.viabedrock.protocol.data.enums.Direction;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.AbilitiesIndex;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorFlags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ComplexInventoryTransaction_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.java.*;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.*;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.model.PlayerFluidInput;
import net.raphimc.viabedrock.protocol.rewriter.GameTypeRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

public final class ClientPlayerPackets {

    static final PacketHandler CLIENT_PLAYER_GAME_MODE_INFO_UPDATE = wrapper -> {
        final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();

        final PacketWrapper playerInfoUpdate = PacketWrapper.create(ClientboundPackets26_4.PLAYER_INFO_UPDATE, wrapper.user());
        playerInfoUpdate.write(Types.PROFILE_ACTIONS_ENUM1_21_4, BitSets.create(8, PlayerInfoUpdateAction.UPDATE_GAME_MODE)); // actions
        playerInfoUpdate.write(Types.VAR_INT, 1); // length
        playerInfoUpdate.write(Types.UUID, clientPlayer.javaUuid()); // uuid
        playerInfoUpdate.write(Types.VAR_INT, clientPlayer.javaGameMode().ordinal()); // game mode
        playerInfoUpdate.send(BedrockProtocol.class);
    };

    private static final PacketHandler CLIENT_PLAYER_GAME_MODE_UPDATE = wrapper -> {
        final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
        PacketFactory.sendJavaGameEvent(wrapper.user(), GameEventType.CHANGE_GAME_MODE, clientPlayer.javaGameMode().ordinal());
        // Creative and survival keep the same Bedrock player inventory, but the Java client
        // rebuilds its inventory screen and can immediately emit creative slot updates. Refresh
        // authoritative contents first so those updates use the host's current stack IDs.
        wrapper.user().get(InventoryTracker.class).schedulePlayerInventoryResync();
    };

    // Only the server can confirm a mode change. A Java CHANGE_GAME_MODE request is speculative.
    private static final PacketHandler CLIENT_PLAYER_INTERACTION_RANGES = wrapper ->
            wrapper.user().get(EntityTracker.class).getClientPlayer().sendInteractionRanges();

    private static final PacketHandler CLIENT_PLAYER_ABILITIES_UPDATE = wrapper -> {
        final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
        clientPlayer.setAbilities(clientPlayer.abilities());
    };

    static void sendJavaRespawn(final PacketWrapper source, final ClientPlayerEntity clientPlayer) {
        final GameSessionStorage session = source.user().get(GameSessionStorage.class);
        final ChunkTracker chunks = source.user().get(ChunkTracker.class);
        final PacketWrapper respawn = PacketWrapper.create(ClientboundPackets26_4.RESPAWN, source.user());
        PacketFactory.writeJavaSpawnInfo(respawn, chunks.getDimension(), clientPlayer.javaGameMode(), session.isFlatGenerator());
        respawn.write(Types.BYTE, (byte) (RespawnKeepFlag.ATTRIBUTE_MODIFIERS.getBit() | RespawnKeepFlag.ENTITY_DATA.getBit()));
        respawn.send(BedrockProtocol.class);
        clientPlayer.sendInteractionRanges();
        clientPlayer.sendAttribute("minecraft:health");
        clientPlayer.setAbilities(clientPlayer.abilities());
        PacketFactory.sendJavaGameEvent(source.user(), GameEventType.LEVEL_CHUNKS_LOAD_START, 0F);
        resendInventory(source, source.user().get(InventoryTracker.class));
    }

    private static void resendInventory(final PacketWrapper source, final InventoryTracker inventory) {
        PacketFactory.sendJavaContainerSetContent(source.user(), inventory.getInventoryContainer());
        inventory.getInventoryContainer().sendSelectedHotbarSlotToClient();
    }

    static void handleCredits(final PacketWrapper wrapper, final ClientPlayerEntity player, final Dimension dimension) {
        final long runtimeId = wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG);
        final int state = wrapper.read(BedrockTypes.VAR_INT);
        if (state != ShowCreditsPacketPayload_CreditsState.Start.getValue() || dimension != Dimension.END || !player.startEndCredits(runtimeId)) {
            wrapper.cancel();
            return;
        }
        wrapper.write(Types.UNSIGNED_BYTE, (short) GameEventType.WIN_GAME.ordinal());
        wrapper.write(Types.FLOAT, 1F);
    }

    static void handleRespawnCommand(final PacketWrapper wrapper, final ClientPlayerEntity clientPlayer) {
        // Closing Java's win screen sends the same command as respawning.
        // Bedrock waits for the credits acknowledgement before changing dimension.
        if (clientPlayer.finishEndCredits()) {
            wrapper.setPacketType(ServerboundBedrockPackets.SHOW_CREDITS);
            wrapper.write(BedrockTypes.UNSIGNED_VAR_LONG, clientPlayer.runtimeId());
            wrapper.write(BedrockTypes.VAR_INT, ShowCreditsPacketPayload_CreditsState.Finished.getValue());
            return;
        }
        if (!clientPlayer.beginRespawnRequest()) {
            wrapper.cancel();
            return;
        }
        wrapper.write(BedrockTypes.POSITION_3F, Position3f.ZERO); // position
        wrapper.write(Types.BYTE, (byte) PlayerRespawnState.ClientReadyToSpawn.getValue()); // state
        wrapper.write(BedrockTypes.UNSIGNED_VAR_LONG, clientPlayer.runtimeId()); // entity runtime id
    }

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientbound(ClientboundBedrockPackets.SHOW_CREDITS, ClientboundPackets26_4.GAME_EVENT, wrapper -> {
            final ClientPlayerEntity player = wrapper.user().get(EntityTracker.class).getClientPlayer();
            handleCredits(wrapper, player, wrapper.user().get(ChunkTracker.class).getDimension());
        });
        protocol.registerClientbound(ClientboundBedrockPackets.RESPAWN, ClientboundPackets26_4.RESPAWN, wrapper -> {
            final Position3f position = wrapper.read(BedrockTypes.POSITION_3F); // position
            final byte rawState = wrapper.read(Types.BYTE); // state
            final PlayerRespawnState state = PlayerRespawnState.getByValue(rawState);
            if (state == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown PlayerRespawnState: " + rawState);
                wrapper.cancel();
                return;
            }
            wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG); // entity runtime id

            switch (state) {
                case ReadyToSpawn -> {
                    final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
                    clientPlayer.setPosition(position);

                    if (clientPlayer.isInitiallySpawned()) {
                        final GameRulesStorage gameRulesStorage = wrapper.user().get(GameRulesStorage.class);
                        final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
                        // A death in another dimension can produce CHANGE_DIMENSION followed by
                        // ReadyToSpawn. CHANGE_DIMENSION has already emitted Java's respawn packet;
                        // emitting a second one here corrupts the immediately following play-packet
                        // boundary on the local client.
                        final boolean dimensionRespawnAlreadySent = clientPlayer.consumeRecentJavaDimensionRespawn();

                        if (clientPlayer.isDead() && !gameRulesStorage.<Boolean>getGameRule("keepInventory")) {
                            inventoryTracker.getInventoryContainer().clearItems();
                            inventoryTracker.getOffhandContainer().clearItems();
                            inventoryTracker.getArmorContainer().clearItems();
                            inventoryTracker.getHudContainer().clearItems();
                            // TODO: InventoryTransactionPacket(legacyRequestId=0, legacySlots=[], actions=[], transactionType=INVENTORY_MISMATCH, actionType=0, entityRuntimeId=0, blockPosition=null, blockFace=0, hotbarSlot=0, itemInHand=null, playerPosition=null, clickPosition=null, headPosition=null, usingNetIds=false, blockDefinition=null)
                        }
                        clientPlayer.clearEffects();

                        clientPlayer.setHealth(clientPlayer.attributes().get("minecraft:health").maxValue());
                        clientPlayer.sendPlayerActionPacketToServer(PlayerActionType.Respawn, -1);
                        if (dimensionRespawnAlreadySent) {
                            clientPlayer.sendAttribute("minecraft:health");
                            resendInventory(wrapper, inventoryTracker);
                        } else {
                            sendJavaRespawn(wrapper, clientPlayer);
                        }
                    }
                    wrapper.cancel();

                    clientPlayer.sendPlayerPositionPacketToClient(Relative.NONE);
                }
                case SearchingForSpawn, ClientReadyToSpawn -> wrapper.cancel();
                default -> throw new IllegalStateException("Unhandled PlayerRespawnState: " + state);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.PLAYER_ACTION, null, wrapper -> {
            wrapper.cancel();
            wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG); // entity runtime id
            final int rawAction = wrapper.read(BedrockTypes.VAR_INT); // action
            final PlayerActionType action = PlayerActionType.getByValue(rawAction);
            if (action == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown PlayerActionType: " + rawAction);
                return;
            }
            wrapper.read(BedrockTypes.BLOCK_POSITION); // block position
            wrapper.read(BedrockTypes.BLOCK_POSITION); // result position
            wrapper.read(BedrockTypes.VAR_INT); // face

            if (action == PlayerActionType.ChangeDimensionAck) {
                final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
                if (clientPlayer.dimensionChangeInfo() != null) {
                    clientPlayer.sendPlayerActionPacketToServer(PlayerActionType.ChangeDimensionAck);
                    if (clientPlayer.dimensionChangeInfo().usesLoadingScreen()) {
                        PacketFactory.sendBedrockLoadingScreen(wrapper.user(), ServerboundLoadingScreenPacketType.EndLoadingScreen, clientPlayer.dimensionChangeInfo().loadingScreenId());
                    }
                    clientPlayer.sendPlayerPositionPacketToClient(Relative.NONE);
                    PacketFactory.sendJavaGameEvent(wrapper.user(), GameEventType.LEVEL_CHUNKS_LOAD_START, 0F);
                    clientPlayer.setDimensionChangeInfo(null);
                }
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CORRECT_PLAYER_MOVE_PREDICTION, ClientboundPackets26_4.PLAYER_POSITION, wrapper -> {
            final byte rawRewindType = wrapper.read(Types.BYTE); // rewind type
            final RewindType rewindType = RewindType.getByValue(rawRewindType);
            if (rewindType == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown RewindType: " + rawRewindType);
                return;
            }
            final Position3f position = wrapper.read(BedrockTypes.POSITION_3F); // position
            final Position3f velocity = wrapper.read(BedrockTypes.POSITION_3F); // corrected velocity
            final Position2f vehicleRotation = wrapper.read(BedrockTypes.POSITION_2F);
            if (wrapper.read(Types.BOOLEAN)) {
                wrapper.read(BedrockTypes.FLOAT_LE); // vehicle angular velocity
            }
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final boolean onGround = wrapper.read(Types.BOOLEAN);
            final long tick = wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG);
            switch (rewindType) {
                case Player -> {
                    if (clientPlayer.clientPredictedVehicle() != null || !clientPlayer.acceptsMovementCorrection(tick)) {
                        wrapper.cancel();
                        return;
                    }

                    final MovementPredictionTracker.Correction correction =
                        clientPlayer.replayMovementCorrection(tick, position, velocity, onGround);
                    final Position3f currentPosition = clientPlayer.position();
                    final ChunkTracker chunks = wrapper.user().get(ChunkTracker.class);
                    BlockPosition groundSupport = null;
                    int groundState = ProtocolConstants.JAVA_AIR_ID;
                    final boolean floorReplay = correction.replayed() && tick < clientPlayer.age()
                        && MovementPredictionTracker.replaysThroughFloor(currentPosition, correction.position(), position, clientPlayer.eyeOffset());
                    if ((onGround || floorReplay) && !clientPlayer.isOnGround() && !clientPlayer.hasContinuousVerticalMovement()
                        && MovementPredictionTracker.isBelowAuthoritativeGround(currentPosition, correction.position(), position)) {
                        final BlockPosition support = new BlockPosition(MathUtil.floor(correction.position().x()),
                            MathUtil.floor(position.y() - clientPlayer.eyeOffset() - 0.01F), MathUtil.floor(correction.position().z()));
                        final int supportState = chunks.getJavaBlockState(support);
                        if (BedrockProtocol.MAPPINGS.getJavaHeightMapBlockStates().get("motion_blocking").contains(supportState)
                            && !BedrockProtocol.MAPPINGS.getJavaFluidBlockStates().contains(supportState)
                            && !wrapper.user().get(BlockPlacementPredictionTracker.class).isPendingBreaking(support)) {
                            groundSupport = support;
                            groundState = supportState;
                        } else if (supportState == ProtocolConstants.JAVA_AIR_ID && onGround
                            && MovementPredictionTracker.replaysThroughFloor(currentPosition, correction.position(), position, clientPlayer.eyeOffset())
                            && !wrapper.user().get(BlockPlacementPredictionTracker.class).isPendingBreaking(support)) {
                            // Seat the player at the confirmed host height and reset fall speed while
                            // awaiting terrain. Never send the stale air state as a replacement block.
                            groundSupport = support;
                            chunks.refreshMissingFloor(support, clientPlayer.age());
                        }
                    }
                    if (groundSupport == null && !correction.changesClientMovement(currentPosition, clientPlayer.isOnGround())) {
                        wrapper.cancel();
                        return;
                    }
                    final boolean externalMotion = groundSupport == null && !onGround
                        && (correction.waterImpulse() || !clientPlayer.hasContinuousVerticalMovement())
                        && !clientPlayer.horizontalCollision() && clientPlayer.takeExternalMotionCorrection(tick);
                    if (groundSupport == null && !externalMotion && !clientPlayer.horizontalCollision()
                        && correction.isMinorHorizontalAdjustment(currentPosition, clientPlayer.isOnGround())) {
                        final Position3f offset = correction.position().subtract(currentPosition);
                        clientPlayer.setPosition(new Position3f(correction.position().x(), currentPosition.y(), correction.position().z()));
                        clientPlayer.writeHorizontalAdjustmentToClient(wrapper, offset);
                        return;
                    }
                    final Set<Relative> relatives = EnumSet.copyOf(Relative.union(Relative.ROTATION, Relative.VELOCITY));
                    if (correction.stopX()) {
                        relatives.remove(Relative.DELTA_X);
                    }
                    if (correction.stopZ()) {
                        relatives.remove(Relative.DELTA_Z);
                    }
                    // Leave untouched axes relative so a correction on one axis does not
                    // rewind movement Java has already simulated on another axis.
                    final Position3f correctedPosition = groundSupport == null ? correction.position()
                        : new Position3f(correction.position().x(), position.y(), correction.position().z());
                    if (correctedPosition.x() == currentPosition.x()) {
                        relatives.add(Relative.X);
                    }
                    if (groundSupport == null && (correction.preserveVertical() || correctedPosition.y() == currentPosition.y())) {
                        relatives.add(Relative.Y);
                    }
                    if (correctedPosition.z() == currentPosition.z()) {
                        relatives.add(Relative.Z);
                    }
                    final boolean reconcileVerticalVelocity = groundSupport != null || tick == clientPlayer.age()
                        && !clientPlayer.hasContinuousVerticalMovement()
                        && (correctedPosition.y() != currentPosition.y() || correction.onGround() != clientPlayer.isOnGround());
                    Position3f correctedVelocity = new Position3f(0F, reconcileVerticalVelocity ? velocity.y() : 0F, 0F);
                    if (reconcileVerticalVelocity) {
                        relatives.remove(Relative.DELTA_Y);
                    }
                    if (!externalMotion && groundSupport == null && !onGround && !clientPlayer.isOnGround() && !clientPlayer.isRiding()
                        && !correction.stopX() && !correction.stopZ() && !correction.preserveVertical() && clientPlayer.isGliding()) {
                        final Position3f glidingVelocity = clientPlayer.replayGlideVelocity(tick, velocity);
                        if (glidingVelocity != null) {
                            relatives.removeAll(Relative.VELOCITY);
                            correctedVelocity = glidingVelocity;
                        }
                    }
                    if (externalMotion) {
                        // The host is already airborne, even when the latest Java input still
                        // reports ground contact because the impulse arrived between ticks.
                        relatives.removeAll(Relative.VELOCITY);
                        correctedVelocity = new Position3f(correction.stopX() ? 0F : velocity.x(), velocity.y(),
                            correction.stopZ() ? 0F : velocity.z());
                    }
                    if (groundSupport != null && groundState != ProtocolConstants.JAVA_AIR_ID) {
                        // Restoring only the historical delta can leave Java under the floor and
                        // still falling. Resend the support before seating the player above it.
                        PacketFactory.sendJavaBlockUpdate(wrapper.user(), groundSupport, groundState);
                    }
                    clientPlayer.setPosition(correctedPosition);
                    clientPlayer.setOnGround(groundSupport != null || correction.onGround());
                    clientPlayer.writeMovementCorrectionPacketToClient(wrapper, relatives, correctedVelocity);
                }
                case Vehicle -> {
                    final Entity vehicle = clientPlayer.clientPredictedVehicle();
                    if (vehicle == null) {
                        wrapper.cancel();
                        return;
                    }
                    final MovementPredictionTracker.Correction correction =
                        clientPlayer.replayVehicleCorrection(vehicle, tick, position, velocity, onGround);
                    if (correction == null) {
                        wrapper.cancel();
                        return;
                    }
                    final Position2f currentRotation = new Position2f(vehicle.rotation().x(), vehicle.rotation().y());
                    final MovementPredictionTracker.VehicleMotion motion = clientPlayer.replayVehicleMotion(tick, velocity, vehicleRotation);
                    if (correction.changesClientMovement(vehicle.position(), vehicle.isOnGround())
                        || !motion.rotation().equals(currentRotation)) {
                        clientPlayer.updateVehiclePrediction(vehicle, correction.position(), motion.rotation(), correction.onGround());
                        writeJavaVehicleMove(wrapper, vehicle);
                        wrapper.send(BedrockProtocol.class);
                    }
                    wrapper.cancel();
                    PacketFactory.sendJavaEntityVelocity(wrapper.user(), vehicle.javaId(), motion.velocity());
                }
                default -> throw new IllegalStateException("Unhandled RewindType: " + rewindType);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SET_PLAYER_GAME_TYPE, null, new PacketHandlers() {
            @Override
            protected void register() {
                handler(wrapper -> {
                    wrapper.cancel();
                    wrapper.user().get(EntityTracker.class).getClientPlayer().setGameType(GameType.getByValue(wrapper.read(BedrockTypes.VAR_INT), GameType.Undefined)); // game type
                });
                handler(CLIENT_PLAYER_GAME_MODE_INFO_UPDATE);
                handler(CLIENT_PLAYER_GAME_MODE_UPDATE);
                handler(CLIENT_PLAYER_INTERACTION_RANGES);
                handler(CLIENT_PLAYER_ABILITIES_UPDATE);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SET_DEFAULT_GAME_TYPE, null, new PacketHandlers() {
            @Override
            protected void register() {
                handler(wrapper -> {
                    wrapper.cancel();
                    wrapper.user().get(GameSessionStorage.class).setLevelGameType(GameType.getByValue(wrapper.read(BedrockTypes.VAR_INT), GameType.Undefined)); // game type
                    wrapper.user().get(EntityTracker.class).getClientPlayer().updateJavaGameMode();
                });
                handler(CLIENT_PLAYER_GAME_MODE_INFO_UPDATE);
                handler(CLIENT_PLAYER_GAME_MODE_UPDATE);
                handler(CLIENT_PLAYER_INTERACTION_RANGES);
                handler(CLIENT_PLAYER_ABILITIES_UPDATE);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_PLAYER_GAME_TYPE, ClientboundPackets26_4.PLAYER_INFO_UPDATE, wrapper -> {
            final GameSessionStorage gameSession = wrapper.user().get(GameSessionStorage.class);
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final PlayerListStorage playerList = wrapper.user().get(PlayerListStorage.class);

            final GameType gameType = GameType.getByValue(wrapper.read(BedrockTypes.VAR_INT), GameType.Undefined); // game type
            final long entityUniqueId = wrapper.read(BedrockTypes.VAR_LONG); // entity unique id
            wrapper.read(BedrockTypes.UNSIGNED_VAR_LONG); // tick

            final Pair<UUID, String> playerListEntry = playerList.getPlayer(entityUniqueId);
            final boolean isClientPlayer = entityUniqueId == clientPlayer.uniqueId()
                || (playerListEntry != null && playerListEntry.key().equals(clientPlayer.javaUuid()));
            final UUID javaUuid = isClientPlayer ? clientPlayer.javaUuid()
                : playerListEntry != null ? playerListEntry.key() : null;
            if (javaUuid == null) {
                wrapper.cancel();
                return;
            }

            if (isClientPlayer) {
                clientPlayer.setGameType(gameType);
            }

            wrapper.write(Types.PROFILE_ACTIONS_ENUM1_21_4, BitSets.create(8, PlayerInfoUpdateAction.UPDATE_GAME_MODE)); // actions
            wrapper.write(Types.VAR_INT, 1); // length
            wrapper.write(Types.UUID, javaUuid); // uuid
            wrapper.write(Types.VAR_INT, isClientPlayer ? clientPlayer.javaGameMode().ordinal()
                : GameTypeRewriter.getEffectiveGameMode(gameType, gameSession.getLevelGameType()).ordinal()); // game mode

            if (isClientPlayer) {
                // Flush the player-info change before the game event. The Java client uses the latter to
                // replace an open creative inventory screen when the local player becomes survival.
                wrapper.send(BedrockProtocol.class);
                wrapper.cancel();
                CLIENT_PLAYER_GAME_MODE_UPDATE.handle(wrapper);
                clientPlayer.sendInteractionRanges();
                CLIENT_PLAYER_ABILITIES_UPDATE.handle(wrapper);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_ADVENTURE_SETTINGS, null, wrapper -> {
            wrapper.cancel();
            wrapper.read(Types.BOOLEAN); // no player vs mobs
            wrapper.read(Types.BOOLEAN); // no mobs vs player
            wrapper.user().get(GameSessionStorage.class).setImmutableWorld(wrapper.read(Types.BOOLEAN)); // immutable world
            wrapper.read(Types.BOOLEAN); // show name tags
            wrapper.read(Types.BOOLEAN); // auto jump
        });
        protocol.registerClientbound(ClientboundBedrockPackets.OPEN_SIGN, ClientboundPackets26_4.OPEN_SIGN_EDITOR, new PacketHandlers() {
            @Override
            protected void register() {
                map(BedrockTypes.BLOCK_POSITION, Types.BLOCK_POSITION1_14); // position
                map(Types.BOOLEAN, Types.VAR_INT, b -> b ? 1 : 0); // sign text slot
            }
        });

        protocol.registerServerbound(ServerboundPackets26_3.CLIENT_COMMAND, ServerboundBedrockPackets.RESPAWN, wrapper -> {
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final ClientCommandAction action = ClientCommandAction.values()[wrapper.read(Types.VAR_INT)]; // action

            switch (action) {
                case PERFORM_RESPAWN -> handleRespawnCommand(wrapper, clientPlayer);
                case REQUEST_STATS, REQUEST_GAMERULE_VALUES -> wrapper.cancel();
                default -> throw new IllegalStateException("Unhandled ClientCommandAction: " + action);
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.PLAYER_COMMAND, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            wrapper.read(Types.VAR_INT); // entity id
            final PlayerCommandAction action = PlayerCommandAction.values()[wrapper.read(Types.VAR_INT)]; // action
            wrapper.read(Types.VAR_INT); // data

            switch (action) {
                case OPEN_INVENTORY -> {
                    // Java sends this command for vehicle inventories. Bedrock resolves the mount from the rider.
                    if (clientPlayer.isRiding() && !wrapper.user().get(InventoryTracker.class).isAnyScreenOpen()) {
                        PacketFactory.sendBedrockOpenInventory(wrapper.user());
                    }
                }
                case START_RIDING_JUMP, STOP_RIDING_JUMP -> {
                    // Bedrock charges a horse's jump from the held jump input.
                }
                case STOP_SLEEPING -> clientPlayer.sendPlayerActionPacketToServer(PlayerActionType.StopSleeping);
                case START_SPRINTING, STOP_SPRINTING -> {
                    final boolean sprinting = action == PlayerCommandAction.START_SPRINTING;
                    if (clientPlayer.isSprinting() != sprinting) {
                        queueSprintChange(clientPlayer.authInputData(), sprinting);
                        clientPlayer.setSprinting(sprinting);
                    }
                }
                case START_FALL_FLYING -> {
                    clientPlayer.setGliding(true);
                    clientPlayer.addAuthInputData(PlayerAuthInputData.StartGliding);
                }
                default -> throw new IllegalStateException("Unhandled PlayerCommandAction: " + action);
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.PLAYER_ACTION, null, wrapper -> {
            wrapper.cancel();
            final GameSessionStorage gameSession = wrapper.user().get(GameSessionStorage.class);
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            final PlayerActionAction action = PlayerActionAction.values()[wrapper.read(Types.VAR_INT)]; // action
            if (InteractionPackets.handlePlayerAction(wrapper, action)) {
                return;
            }
            final BlockPosition position = wrapper.read(Types.BLOCK_POSITION1_14); // block position
            final Direction direction = Direction.values()[wrapper.read(Types.UNSIGNED_BYTE)]; // face
            final int sequence = wrapper.read(Types.VAR_INT); // sequence number

            final boolean isMining = action == PlayerActionAction.START_DESTROY_BLOCK || action == PlayerActionAction.ABORT_DESTROY_BLOCK || action == PlayerActionAction.STOP_DESTROY_BLOCK || action == PlayerActionAction.CHANGE_DESTROY_DIRECTION;
            if (isMining && (clientPlayer.isDead() || gameSession.isImmutableWorld() || !clientPlayer.abilities().getBooleanValue(AbilitiesIndex.Mine))) {
                // TODO: Prevent breaking and cancel any packets that would be sent (swing, player action)
                PacketFactory.sendJavaBlockUpdate(wrapper.user(), position, chunkTracker.getJavaBlockState(position));
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }

            if (isMining) {
                wrapper.user().get(BlockPlacementPredictionTracker.class).cancelBreakEnd();
            }

            // TODO: Block breaking: Send correct inventory transactions

            switch (action) {
                case START_DESTROY_BLOCK -> {
                    final BlockPlacementPredictionTracker predictions = wrapper.user().get(BlockPlacementPredictionTracker.class);
                    final Integer instantSequence = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.INSTANT_BREAK_SEQUENCE).getAndSet(null);
                    if (sequence > 0 && instantSequence != null && instantSequence == sequence) {
                        // Instant mining has no STOP packet, including host-confirmed Fabric breaks.
                        predictions.trackPredictedBreak(sequence, position,
                            wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.DEFERRED_BREAK_SEQUENCE).getAndSet(null));
                        clientPlayer.setBlockBreakingInfo(null);
                    } else if (clientPlayer.javaGameMode() == GameMode.CREATIVE) {
                        predictions.rememberInstantBreakSound(position, System.nanoTime());
                        clientPlayer.setBlockBreakingInfo(null);
                    } else {
                        clientPlayer.setBlockBreakingInfo(new ClientPlayerEntity.BlockBreakingInfo(position, direction));
                    }
                    // Moving the crosshair between blocks queues ABORT and START in one tick.
                    // Keep both block actions without replaying the initial hand sound.
                    if (clientPlayer.authInputBlockActions().stream().noneMatch(actionData -> actionData.action() == PlayerActionType.AbortDestroyBlock)) {
                        clientPlayer.sendSwingPacketToServer(ActorSwingSource.Mine);
                    }
                    clientPlayer.cancelNextSwingPacket();

                    clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.StartDestroyBlock, position, direction.ordinal()));
                }
                case ABORT_DESTROY_BLOCK -> {
                    clientPlayer.setBlockBreakingInfo(null);
                    clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.AbortDestroyBlock, position, 0/*TODO: Figure this value out*/));
                }
                case STOP_DESTROY_BLOCK -> {
                    clientPlayer.cancelNextSwingPacket();
                    clientPlayer.setBlockBreakingInfo(null);

                    final BlockPlacementPredictionTracker predictions = wrapper.user().get(BlockPlacementPredictionTracker.class);
                    final Integer deferred = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.DEFERRED_BREAK_SEQUENCE).getAndSet(null);
                    final Integer completed = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.COMPLETED_BREAK_SEQUENCE).getAndSet(null);
                    final boolean localCompletion = completed != null && completed == sequence && sequence > 0;
                    final boolean predictedAir;
                    if (localCompletion) {
                        predictions.trackCompletedBreak(sequence, position, System.nanoTime());
                        predictedAir = true;
                    } else {
                        predictedAir = predictions.trackPredictedBreak(sequence, position, deferred);
                    }

                    if (!gameSession.isBlockBreakingServerAuthoritative()) {
                        clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.StopDestroyBlock));
                        clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.CrackBlock, position, direction.ordinal()));
                        clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.AbortDestroyBlock, position, 0));
                    } else {
                        clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.ContinueDestroyBlock, position, direction.ordinal()));
                        clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.PredictDestroyBlock, position, direction.ordinal()));
                        // The host can still be progressing this break after Java predicts it.
                        // Aborting it in the same input frame can cancel the host's break.
                        if (!predictedAir || localCompletion) {
                            predictions.awaitBreakEnd(position, System.nanoTime());
                        }
                    }

                    if (predictedAir) {
                        PacketFactory.sendJavaBlockUpdate(wrapper.user(), position, ProtocolConstants.JAVA_AIR_ID);
                    }
                }
                case CHANGE_DESTROY_DIRECTION -> {
                    clientPlayer.setBlockBreakingInfo(new ClientPlayerEntity.BlockBreakingInfo(position, direction));
                    clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.ContinueDestroyBlock, position, direction.ordinal()));
                }
                case DROP_ALL_ITEMS, DROP_ITEM -> {
                    // TODO: Implement DROP_ALL_ITEMS, DROP_ITEM (Currently experimental)
                    PacketFactory.sendJavaContainerSetContent(wrapper.user(), wrapper.user().get(InventoryTracker.class).getInventoryContainer());
                }
                case RELEASE_USE_ITEM -> {
                    // TODO: Implement RELEASE_USE_ITEM
                    PacketFactory.sendJavaContainerSetContent(wrapper.user(), wrapper.user().get(InventoryTracker.class).getInventoryContainer());
                }
                case SWAP_ITEM_WITH_OFFHAND -> {
                    final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
                    inventoryTracker.requestOffhandSwap();
                }
                case STAB -> {
                }
                default -> throw new IllegalStateException("Unhandled PlayerActionAction: " + action);
            }

            if (sequence > 0) {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.ATTACK, ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper -> {
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);
            final InventoryContainer inventoryContainer = wrapper.user().get(InventoryTracker.class).getInventoryContainer();
            final int entityId = wrapper.read(Types.VAR_INT); // entity id
            final var frame = entityTracker.itemFrames().get(entityId);
            if (frame != null) {
                wrapper.cancel();
                final ClientPlayerEntity player = entityTracker.getClientPlayer();
                if (player.isDead() || wrapper.user().get(GameSessionStorage.class).isImmutableWorld() || !player.abilities().getBooleanValue(AbilitiesIndex.Mine)) {
                    return;
                }
                player.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.StartDestroyBlock, frame.position(), frame.direction().verticalId()));
                player.sendSwingPacketToServer(ActorSwingSource.Mine);
                player.cancelNextSwingPacket();
                return;
            }
            final Entity entity = entityTracker.getAttackTarget(entityId);
            if (entity == null) {
                wrapper.cancel();
                return;
            }

            wrapper.write(BedrockTypes.VAR_INT, 0); // legacy request id
            wrapper.write(Types.BOOLEAN, false); // has legacy data
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, ComplexInventoryTransaction_Type.ItemUseOnEntityTransaction.getValue()); // transaction type
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, 0); // actions count
            wrapper.write(BedrockTypes.UNSIGNED_VAR_LONG, entity.runtimeId()); // entity runtime id
            wrapper.write(BedrockTypes.VAR_INT, ItemUseOnActorActionType.Attack.getValue()); // action type
            wrapper.write(BedrockTypes.VAR_INT, (int) inventoryContainer.getSelectedHotbarSlot()); // hotbar slot
            wrapper.write(Types.BYTE, (byte) HandSlot.Mainhand.getValue()); // hand slot
            wrapper.write(wrapper.user().get(ItemRewriter.class).newItemType(), inventoryContainer.getSelectedHotbarItem()); // held item
            wrapper.write(BedrockTypes.POSITION_3F, entityTracker.getClientPlayer().position()); // player position
            wrapper.write(BedrockTypes.POSITION_3F, Position3f.ZERO); // click position

            entityTracker.getClientPlayer().sendSwingPacketToServer();
            entityTracker.getClientPlayer().cancelNextSwingPacket();
        });
        protocol.registerServerbound(ServerboundPackets26_3.INTERACT, ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper -> {
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);
            final InventoryContainer inventoryContainer = wrapper.user().get(InventoryTracker.class).getInventoryContainer();
            final int entityId = wrapper.read(Types.VAR_INT); // entity id
            final Entity entity = entityTracker.getEntityByJid(entityId);
            final var frame = entityTracker.itemFrames().get(entityId);
            if (entity == null && frame == null) {
                wrapper.cancel();
                return;
            }
            final InteractionHand hand = InteractionHand.values()[wrapper.read(Types.VAR_INT)]; // hand
            if (hand != InteractionHand.MAIN_HAND) {
                wrapper.cancel();
                return;
            }

            if (frame != null) {
                wrapper.cancel();
                if (entityTracker.getClientPlayer().isDead()) {
                    return;
                }
                final BlockPosition position = frame.position();
                InteractionPackets.sendUseOn(wrapper, entityTracker.getClientPlayer(), inventoryContainer, position,
                    position.getRelative(frame.direction().blockFace()), frame.direction(), new Position3f(0.5F, 0.5F, 0.5F),
                    wrapper.user().get(ChunkTracker.class).getBlockState(position), false, inventoryContainer.getSelectedHotbarItem());
                return;
            }

            // TODO: Bedrock client sends INTERACT packet when hovered entity changes. Might be used by anticheats

            wrapper.write(BedrockTypes.VAR_INT, 0); // legacy request id
            wrapper.write(Types.BOOLEAN, false); // has legacy data
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, ComplexInventoryTransaction_Type.ItemUseOnEntityTransaction.getValue()); // transaction type
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, 0); // actions count
            wrapper.write(BedrockTypes.UNSIGNED_VAR_LONG, entity.runtimeId()); // entity runtime id
            wrapper.write(BedrockTypes.VAR_INT, ItemUseOnActorActionType.Interact.getValue()); // action type
            wrapper.write(BedrockTypes.VAR_INT, (int) inventoryContainer.getSelectedHotbarSlot()); // hotbar slot
            wrapper.write(Types.BYTE, (byte) HandSlot.Mainhand.getValue()); // hand slot
            wrapper.write(wrapper.user().get(ItemRewriter.class).newItemType(), inventoryContainer.getSelectedHotbarItem()); // held item
            wrapper.write(BedrockTypes.POSITION_3F, entityTracker.getClientPlayer().position()); // player position
            final Vector3d location = wrapper.read(Types.LOW_PRECISION_VECTOR); // location
            wrapper.write(BedrockTypes.POSITION_3F, entity.position().add((float) location.x(), (float) location.y(), (float) location.z())); // click position
            wrapper.read(Types.BOOLEAN); // using secondary action
        });
        protocol.registerServerbound(ServerboundPackets26_3.MOVE_PLAYER_STATUS_ONLY, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.updatePlayerPosition(wrapper.read(Types.UNSIGNED_BYTE));
        });
        protocol.registerServerbound(ServerboundPackets26_3.MOVE_PLAYER_POS, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.updatePlayerPosition(wrapper.read(Types.DOUBLE), wrapper.read(Types.DOUBLE), wrapper.read(Types.DOUBLE), wrapper.read(Types.UNSIGNED_BYTE));
        });
        protocol.registerServerbound(ServerboundPackets26_3.MOVE_PLAYER_POS_ROT, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.updatePlayerPosition(wrapper.read(Types.DOUBLE), wrapper.read(Types.DOUBLE), wrapper.read(Types.DOUBLE), MathUtil.wrapDegrees(wrapper.read(Types.FLOAT)), wrapper.read(Types.FLOAT), wrapper.read(Types.UNSIGNED_BYTE));
        });
        protocol.registerServerbound(ServerboundPackets26_3.MOVE_PLAYER_ROT, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.updatePlayerPosition(MathUtil.wrapDegrees(wrapper.read(Types.FLOAT)), wrapper.read(Types.FLOAT), wrapper.read(Types.UNSIGNED_BYTE));
        });
        protocol.registerServerbound(ServerboundPackets26_3.ACCEPT_TELEPORTATION, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.confirmTeleport(wrapper.read(Types.VAR_INT)); // teleport id
        });
        protocol.registerServerbound(ServerboundPackets26_3.PLAYER_INPUT, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final Set<InputFlag> inputFlags = EnumUtil.getEnumSetFromBitmask(InputFlag.class, wrapper.read(Types.BYTE), InputFlag::ordinal); // input flags
            clientPlayer.setInputFlags(inputFlags);
        });
        protocol.registerServerbound(ServerboundPackets26_3.PADDLE_BOAT, null, wrapper -> {
            wrapper.cancel();
            wrapper.user().get(EntityTracker.class).getClientPlayer().setPaddling(
                wrapper.read(Types.BOOLEAN), // left paddle
                wrapper.read(Types.BOOLEAN) // right paddle
            );
        });
        protocol.registerServerbound(ServerboundPackets26_3.MOVE_VEHICLE, null, wrapper -> {
            wrapper.cancel();
            final Position3f position = new Position3f(
                wrapper.read(Types.DOUBLE).floatValue(),
                wrapper.read(Types.DOUBLE).floatValue(),
                wrapper.read(Types.DOUBLE).floatValue()
            );
            final float yaw = MathUtil.wrapDegrees(wrapper.read(Types.FLOAT));
            final float pitch = wrapper.read(Types.FLOAT);
            final boolean onGround = wrapper.read(Types.BOOLEAN);
            wrapper.user().get(EntityTracker.class).getClientPlayer().updateVehicleMovement(position, yaw, pitch, onGround);
        });
        protocol.registerServerbound(ServerboundPackets26_3.CLIENT_TICK_END, ServerboundBedrockPackets.PLAYER_AUTH_INPUT, wrapper -> {
            InventoryPackets.flushCreativeSlots(wrapper.user());
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final Position3f prevPosition = clientPlayer.prevPosition();
            final boolean prevOnGround = clientPlayer.prevOnGround();
            final Set<InputFlag> prevInputFlags = clientPlayer.prevInputFlags();
            final Set<InputFlag> earlierInputFlags = clientPlayer.earlierInputFlags();
            final boolean groundedJump = Boolean.TRUE.equals(
                wrapper.user().getChannel().attr(PlayerFluidInput.GROUNDED_JUMP).getAndSet(null));
            clientPlayer.updateRiderPosition(wrapper.user().getChannel().attr(PlayerFluidInput.RIDER_POSITION).getAndSet(null));
            clientPlayer.tick();
            if (groundedJump || prevOnGround && !clientPlayer.isOnGround() && clientPlayer.position().y() > prevPosition.y()
                && clientPlayer.inputFlags().contains(InputFlag.JUMP)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.StartJumping);
                clientPlayer.recordTakeoff();
            }

            if (clientPlayer.isGliding() && (
                clientPlayer.isOnGround()
                    || clientPlayer.effects().containsKey("minecraft:levitation")
                    || clientPlayer.hasEntityFlag(ActorFlags.WALLCLIMBING)
                    || clientPlayer.hasEntityFlag(ActorFlags.IN_ASCENDABLE_BLOCK)
                    || clientPlayer.hasEntityFlag(ActorFlags.IN_SCAFFOLDING))
            ) {
                clientPlayer.setGliding(false);
                clientPlayer.addAuthInputData(PlayerAuthInputData.StopGliding);
            }

            if (clientPlayer.isDead()) {
                // Death can arrive while the Java tick is still processing a held click.
                // No action from that tick belongs in the first input after respawn.
                clientPlayer.setBlockBreakingInfo(null);
                clientPlayer.authInputBlockActions().clear();
                clientPlayer.authInputData().clear();
            }
            if (!clientPlayer.isInitiallySpawned() || clientPlayer.isDead()) {
                wrapper.cancel();
                return;
            }

            final float[] fluidSnapshot = wrapper.user().getChannel().attr(PlayerFluidInput.KEY).getAndSet(null);
            final PlayerFluidInput fluid = fluidSnapshot != null ? PlayerFluidInput.decode(fluidSnapshot) : null;
            // Standalone consumers receive ordinary Java input packets without the Fabric motion snapshot.
            final boolean waterContact = fluid != null ? fluid.waterContact()
                : clientPlayer.isWaterAt(clientPlayer.position().y() - clientPlayer.eyeOffset());
            final boolean swimming = fluid != null ? fluid.swimming()
                : waterContact && !clientPlayer.isRiding() && clientPlayer.isSprinting()
                    && (clientPlayer.clientSwimming() || clientPlayer.isWaterAt(clientPlayer.position().y()));
            clientPlayer.updateMovementEnvironment(fluid != null && fluid.climbing(), waterContact);
            clientPlayer.setLocalSwimStroke(fluid != null && fluid.surfaceStroke(clientPlayer.inputFlags()));
            if (swimming != clientPlayer.clientSwimming()) {
                clientPlayer.setClientSwimming(swimming);
                clientPlayer.addAuthInputData(swimming ? PlayerAuthInputData.StartSwimming : PlayerAuthInputData.StopSwimming);
            }

            final Position3f positionDelta = clientPlayer.authInputPosition().subtract(prevPosition);
            if (clientPlayer.inputFlags().contains(InputFlag.SHIFT) && !prevInputFlags.contains(InputFlag.SHIFT)) {
                // Bedrock removes the rider before it reads this tick's position.
                clientPlayer.requestDismount();
            }
            clientPlayer.liftOutOfSeat();
            final Entity vehicle = clientPlayer.clientPredictedVehicle();
            final float[] vehicleVelocity = wrapper.user().getChannel().attr(PlayerFluidInput.VEHICLE_VELOCITY).getAndSet(null);
            final Position3f vehicleMovement = vehicle != null ? clientPlayer.recordVehiclePrediction(vehicle, vehicleVelocity) : null;
            // Elytra travel already includes gravity and drag. Keep the same momentum
            // for the outgoing input and for any later correction of this tick.
            final Position3f glideVelocity = clientPlayer.isGliding() && !clientPlayer.isRiding() && !clientPlayer.hasContinuousVerticalMovement()
                ? (fluid != null ? fluid.velocity() : positionDelta) : null;
            if (vehicle == null) {
                clientPlayer.recordMovementPrediction(positionDelta, glideVelocity);
            }

            // Java moves a ridden horse with the keys from the previous tick. Report the keys which
            // produced this movement, or Bedrock starts, stops and jumps the horse a tick early.
            final boolean ridingHorse = vehicle != null && !vehicle.isBoat();
            final Set<InputFlag> movementInput = ridingHorse ? prevInputFlags : clientPlayer.inputFlags();
            final Set<InputFlag> prevMovementInput = ridingHorse ? earlierInputFlags : prevInputFlags;

            clientPlayer.addAuthInputData(PlayerAuthInputData.BlockBreakingDelayEnabled);
            if (vehicle != null ? vehicle.isOnGround() : clientPlayer.isOnGround()) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.VerticalCollision);
            }
            if (clientPlayer.horizontalCollision()) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.HorizontalCollision);
            }
            if (movementInput.contains(InputFlag.FORWARD)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.Up);
            }
            if (movementInput.contains(InputFlag.BACKWARD)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.Down);
            }
            if (movementInput.contains(InputFlag.LEFT)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.Left);
            }
            if (movementInput.contains(InputFlag.RIGHT)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.Right);
            }
            clientPlayer.authInputData().addAll(verticalMovementInput(
                clientPlayer.abilities().getBooleanValue(AbilitiesIndex.Flying),
                movementInput.contains(InputFlag.JUMP),
                clientPlayer.inputFlags().contains(InputFlag.SHIFT),
                clientPlayer.isOnClimbable(),
                clientPlayer.horizontalCollision(),
                positionDelta.y()
            ));
            if (clientPlayer.inputFlags().contains(InputFlag.SPRINT)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.SprintDown);
            }
            if (clientPlayer.isSprinting()) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.Sprinting);
            }
            if (movementInput.contains(InputFlag.JUMP) && !prevMovementInput.contains(InputFlag.JUMP)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.JumpPressedRaw);
            }
            if (prevMovementInput.contains(InputFlag.JUMP) && !movementInput.contains(InputFlag.JUMP)) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.JumpReleasedRaw);
            }
            if (clientPlayer.inputFlags().contains(InputFlag.SHIFT) && !prevInputFlags.contains(InputFlag.SHIFT)) {
                clientPlayer.setSneaking(true);
                clientPlayer.addAuthInputData(PlayerAuthInputData.SneakPressedRaw, PlayerAuthInputData.StartSneaking);
            }
            if (prevInputFlags.contains(InputFlag.SHIFT) && !clientPlayer.inputFlags().contains(InputFlag.SHIFT)) {
                clientPlayer.setSneaking(false);
                clientPlayer.addAuthInputData(PlayerAuthInputData.SneakReleasedRaw, PlayerAuthInputData.StopSneaking);
            }
            if (vehicle != null) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.IsInClientPredictedVehicle);
                if (clientPlayer.isPaddlingLeft()) {
                    clientPlayer.addAuthInputData(PlayerAuthInputData.PaddlingLeft);
                }
                if (clientPlayer.isPaddlingRight()) {
                    clientPlayer.addAuthInputData(PlayerAuthInputData.PaddlingRight);
                }
            }

            final Position3f velocity;
            if (vehicleMovement != null) {
                velocity = vehicleMovement;
            } else if (clientPlayer.dimensionChangeInfo() != null) {
                velocity = positionDelta;
            } else if (glideVelocity != null) {
                velocity = glideVelocity;
            } else if (clientPlayer.abilities().getBooleanValue(AbilitiesIndex.Flying)) {
                // Flight braking changes the next tick's momentum after the player moves.
                // Standalone Java clients only provide the distance travelled.
                velocity = fluid != null ? fluid.velocity() : positionDelta;
            } else if (fluid != null && (fluid.inFluid() || fluid.climbing() || fluid.waterContact()
                || !clientPlayer.isOnClimbable() && !clientPlayer.isGliding()
                    && !clientPlayer.effects().containsKey("minecraft:levitation")
                    && !clientPlayer.effects().containsKey("minecraft:slow_falling"))) {
                // Use Java's post-collision velocity. Travel distance can include a step up
                // or partial movement before impact, neither of which is momentum.
                velocity = fluid.velocity();
            } else if (fluid == null && clientPlayer.isOnClimbable() && positionDelta.y() > 0F) {
                final boolean straightLadderAscent = !clientPlayer.isRiding()
                    && clientPlayer.isOnLadder() && clientPlayer.inputFlags().contains(InputFlag.JUMP)
                    && !clientPlayer.effects().containsKey("minecraft:levitation")
                    && positionDelta.y() >= 0.1F && positionDelta.y() <= 0.201F
                    && Math.abs(positionDelta.x()) < 0.03F && Math.abs(positionDelta.z()) < 0.03F;
                velocity = new Position3f(positionDelta.x() * 0.91F,
                    straightLadderAscent ? 0.2F : positionDelta.y(), positionDelta.z() * 0.91F);
                if (straightLadderAscent) {
                    // Vanilla Java applies gravity to the climb speed between ticks.
                    PacketFactory.sendJavaEntityVelocity(wrapper.user(), clientPlayer.javaId(), velocity);
                }
            } else if (fluid == null && waterContact) {
                final float horizontalDrag = clientPlayer.isSprinting() ? 0.9F : 0.8F;
                velocity = new Position3f(positionDelta.x() * horizontalDrag,
                    positionDelta.y() * 0.8F - (swimming ? 0F : 0.005F), positionDelta.z() * horizontalDrag);
            } else {
                float dx = positionDelta.x() * 0.98F;
                float dy = positionDelta.y();
                float dz = positionDelta.z() * 0.98F;
                final float friction = clientPlayer.isOnGround() ? ProtocolConstants.BLOCK_FRICTION : 1F;
                dx *= friction;
                dz *= friction;

                if (clientPlayer.effects().containsKey("minecraft:levitation")) {
                    dy += (0.05F * (clientPlayer.effects().get("minecraft:levitation").amplifier() + 1)) * 0.2F;
                } else {
                    dy -= ProtocolConstants.PLAYER_GRAVITY;
                }
                // Slow falling does not change the velocity when standing still

                velocity = new Position3f(dx * 0.91F, dy * 0.98F, dz * 0.91F);
            }

            wrapper.write(BedrockTypes.FLOAT_LE, clientPlayer.rotation().x()); // pitch
            wrapper.write(BedrockTypes.FLOAT_LE, clientPlayer.rotation().y()); // yaw
            wrapper.write(BedrockTypes.POSITION_3F, vehicle != null ? vehicle.position() : clientPlayer.authInputPosition()); // position
            final float sneakingSpeed = clientPlayer.syncSneakingSpeed(wrapper.user().get(InventoryTracker.class));
            final Position2f movement = MathUtil.calculateMovementDirections(clientPlayer.authInputData(), clientPlayer.isSneaking() ? sneakingSpeed : 1F);
            final float useSpeed = fluid != null ? fluid.useSpeed() : 1F;
            clientPlayer.setConsuming(useSpeed < 1F);
            wrapper.write(BedrockTypes.POSITION_2F, new Position2f(movement.x() * useSpeed, movement.y() * useSpeed)); // move vector
            wrapper.write(BedrockTypes.FLOAT_LE, clientPlayer.rotation().z()); // head yaw
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, clientPlayer.authInputData().size()); // input flags count
            for (PlayerAuthInputData inputData : clientPlayer.authInputData()) {
                wrapper.write(BedrockTypes.VAR_INT, inputData.getValue()); // input flag
            }
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, InputMode.Mouse.getValue()); // input mode
            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, ClientPlayMode.Screen.getValue()); // play mode
            wrapper.write(BedrockTypes.VAR_INT, NewInteractionModel.Touch.getValue()); // interaction mode
            wrapper.write(BedrockTypes.FLOAT_LE, clientPlayer.rotation().x()); // interact pitch
            wrapper.write(BedrockTypes.FLOAT_LE, clientPlayer.rotation().y()); // interact yaw
            wrapper.write(BedrockTypes.UNSIGNED_VAR_LONG, (long) clientPlayer.age()); // tick
            wrapper.write(BedrockTypes.POSITION_3F, velocity); // delta
            wrapper.write(Types.BOOLEAN, false); // no Item Use Transaction value
            wrapper.write(Types.BOOLEAN, false); // no Item Stack Request value
            if (clientPlayer.authInputData().contains(PlayerAuthInputData.PerformBlockActions)) {
                wrapper.write(Types.BOOLEAN, true); // Player Block Actions value present
                wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, clientPlayer.authInputBlockActions().size()); // player block actions count
                for (ClientPlayerEntity.AuthInputBlockAction blockAction : clientPlayer.authInputBlockActions()) {
                    wrapper.write(BedrockTypes.VAR_INT, blockAction.action().getValue()); // action
                    final BlockPosition position = blockAction.position() != null ? blockAction.position() : new BlockPosition(0, 0, 0);
                    wrapper.write(BedrockTypes.BLOCK_POSITION, position); // position
                    wrapper.write(BedrockTypes.VAR_INT, blockAction.position() != null ? blockAction.direction() : 0); // facing
                }
            } else {
                wrapper.write(Types.BOOLEAN, false); // no Player Block Actions value
            }
            if (vehicle != null) {
                wrapper.write(Types.BOOLEAN, true); // Vehicle Rotation value present
                wrapper.write(BedrockTypes.POSITION_2F, new Position2f(vehicle.rotation().x(), vehicle.rotation().y()));
            } else {
                wrapper.write(Types.BOOLEAN, false); // no Vehicle Rotation value
            }
            if (vehicle != null) {
                wrapper.write(Types.BOOLEAN, true); // Client Predicted Vehicle value present
                wrapper.write(BedrockTypes.VAR_LONG, vehicle.uniqueId()); // predicted vehicle unique id
            } else {
                wrapper.write(Types.BOOLEAN, false); // no Client Predicted Vehicle value
            }
            wrapper.write(BedrockTypes.POSITION_2F, new Position2f(0F, 0F)); // analog move vector
            wrapper.write(BedrockTypes.POSITION_3F, MathUtil.calculateCameraOrientation(clientPlayer.rotation().y(), clientPlayer.rotation().x())); // camera orientation
            wrapper.write(BedrockTypes.POSITION_2F, MathUtil.calculateMovementDirections(clientPlayer.authInputData(), false)); // raw move vector

            clientPlayer.authInputData().clear();
            clientPlayer.authInputBlockActions().clear();
        });
        protocol.registerServerbound(ServerboundPackets26_3.PLAYER_ABILITIES, null, wrapper -> {
            wrapper.cancel();
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final byte flags = wrapper.read(Types.BYTE); // flags
            final boolean flying = (flags & AbilitiesFlag.FLYING.getBit()) != 0;
            if (flying != clientPlayer.abilities().getBooleanValue(AbilitiesIndex.Flying)) {
                clientPlayer.abilities().getOrCreateCacheLayer().setAbility(AbilitiesIndex.Flying, flying);
                clientPlayer.addAuthInputData(flying ? PlayerAuthInputData.StartFlying : PlayerAuthInputData.StopFlying);
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.CHANGE_GAME_MODE, ServerboundBedrockPackets.SET_PLAYER_GAME_TYPE, new PacketHandlers() {
            @Override
            protected void register() {
                handler(wrapper -> {
                    final GameMode gameMode = GameMode.values()[wrapper.read(Types.VAR_INT)]; // game mode
                    final GameType gameType = switch (gameMode) {
                        case SURVIVAL -> GameType.Survival;
                        case CREATIVE -> GameType.Creative;
                        case ADVENTURE -> GameType.Adventure;
                        case SPECTATOR -> GameType.Spectator;
                        default -> throw new IllegalStateException("Unhandled GameMode: " + gameMode);
                    };
                    wrapper.write(BedrockTypes.VAR_INT, gameType.getValue()); // game type
                    wrapper.user().get(EntityTracker.class).getClientPlayer().setGameType(gameType);
                });
                handler(CLIENT_PLAYER_GAME_MODE_INFO_UPDATE);
                handler(CLIENT_PLAYER_GAME_MODE_UPDATE);
                handler(CLIENT_PLAYER_ABILITIES_UPDATE);
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.PUNCH, ServerboundBedrockPackets.ANIMATE, wrapper -> {
            final GameSessionStorage gameSession = wrapper.user().get(GameSessionStorage.class);
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            if (clientPlayer.checkCancelSwingPacket() || clientPlayer.isDead()) {
                wrapper.cancel();
                return;
            }

            final ClientPlayerEntity.BlockBreakingInfo blockBreakingInfo = clientPlayer.blockBreakingInfo();
            final BlockPlacementPredictionTracker predictionTracker = wrapper.user().get(BlockPlacementPredictionTracker.class);
            final SwingHandling swingHandling = swingHandling(
                blockBreakingInfo != null,
                predictionTracker != null && predictionTracker.hasPendingBreaking(),
                gameSession.isBlockBreakingServerAuthoritative(),
                Boolean.TRUE.equals(wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.HELD_MINING_SWING).get())
            );
            if (swingHandling.forwardAnimation()) {
                PlayerActionPacketFactory.writeSwing(wrapper, clientPlayer.runtimeId(), ActorSwingSource.Attack);
            } else if (clientPlayer.repeatMiningSwing()) {
                PlayerActionPacketFactory.writeSwing(wrapper, clientPlayer.runtimeId(), ActorSwingSource.Mine);
            } else {
                // A pending break or a held click without a target is not an attack.
                wrapper.cancel();
            }

            if (blockBreakingInfo != null && gameSession.isBlockBreakingServerAuthoritative()
                && clientPlayer.authInputBlockActions().isEmpty()) {
                // A held Java mining swing continues the active target until release or STOP.
                clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(
                    PlayerActionType.ContinueDestroyBlock, blockBreakingInfo.position(), blockBreakingInfo.direction().ordinal()
                ));
            }
            if (swingHandling.sendCrackBlock()) {
                clientPlayer.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(
                    PlayerActionType.CrackBlock, blockBreakingInfo.position(), blockBreakingInfo.direction().ordinal()
                ));
            } else if (swingHandling.sendMissedSwing()) {
                clientPlayer.addAuthInputData(PlayerAuthInputData.MissedSwing);
            }
        });
    }

    static void writeJavaVehicleMove(final PacketWrapper wrapper, final Entity vehicle) {
        wrapper.setPacketType(ClientboundPackets26_4.MOVE_VEHICLE);
        wrapper.write(Types.DOUBLE, (double) vehicle.position().x());
        wrapper.write(Types.DOUBLE, (double) vehicle.position().y() - vehicle.eyeOffset());
        wrapper.write(Types.DOUBLE, (double) vehicle.position().z());
        wrapper.write(Types.FLOAT, vehicle.javaYaw(vehicle.rotation().y()));
        wrapper.write(Types.FLOAT, vehicle.rotation().x());
    }

    public static SwingHandling swingHandling(final boolean blockBreaking,
                                               final boolean pendingBreaking,
                                               final boolean serverAuthoritativeBreaking) {
        return swingHandling(blockBreaking, pendingBreaking, serverAuthoritativeBreaking, false);
    }

    public static SwingHandling swingHandling(final boolean blockBreaking, final boolean pendingBreaking,
                                               final boolean serverAuthoritativeBreaking, final boolean heldMiningSwing) {
        return blockBreaking || pendingBreaking || heldMiningSwing
            ? new SwingHandling(false, blockBreaking && !serverAuthoritativeBreaking, false)
            : new SwingHandling(true, false, true);
    }

    // Multiple Java commands can precede one Bedrock tick. A reversal returns to the
    // previously sent state, so neither edge belongs in this tick's input.
    public static void queueSprintChange(final Set<PlayerAuthInputData> input, final boolean sprinting) {
        if (!input.remove(sprinting ? PlayerAuthInputData.StopSprinting : PlayerAuthInputData.StartSprinting)) {
            input.add(sprinting ? PlayerAuthInputData.StartSprinting : PlayerAuthInputData.StopSprinting);
        }
    }

    /** Maps Java's vertical keys to the continuous Bedrock input flags for this tick. */
    public static Set<PlayerAuthInputData> verticalMovementInput(final boolean flying, final boolean jumping,
                                                                final boolean shifting, final boolean climbing,
                                                                final boolean horizontalCollision, final float verticalDelta) {
        final Set<PlayerAuthInputData> input =
            EnumSet.noneOf(PlayerAuthInputData.class);
        if (jumping) {
            input.add(PlayerAuthInputData.JumpDown);
            input.add(PlayerAuthInputData.Jumping);
            input.add(PlayerAuthInputData.WantUp);
            input.add(PlayerAuthInputData.JumpCurrentRaw);
            if (flying) {
                input.add(PlayerAuthInputData.Ascend);
            }
        }
        if (shifting) {
            input.add(PlayerAuthInputData.SneakDown);
            input.add(PlayerAuthInputData.Sneaking);
            input.add(PlayerAuthInputData.WantDown);
            input.add(PlayerAuthInputData.SneakCurrentRaw);
            // While flying, Descend mirrors Java's held sneak input.
            if (flying) {
                input.add(PlayerAuthInputData.Descend);
            }
        }
        // Coasting upwards after releasing the ladder is momentum, not a new climb.
        // A held jump is already represented above, even without wall contact.
        if (climbing && horizontalCollision && verticalDelta > 0.0001F) {
            input.add(PlayerAuthInputData.Jumping);
            input.add(PlayerAuthInputData.WantUp);
        } else if (climbing && verticalDelta < -0.0001F) {
            input.add(PlayerAuthInputData.WantDown);
        }
        return input;
    }

    private ClientPlayerPackets() {
    }

    public record SwingHandling(boolean forwardAnimation, boolean sendCrackBlock, boolean sendMissedSwing) {
    }

}
