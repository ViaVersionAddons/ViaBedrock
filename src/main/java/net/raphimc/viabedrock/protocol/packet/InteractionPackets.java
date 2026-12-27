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

import com.viaversion.viaversion.api.minecraft.BlockFace;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.Direction;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ComplexInventoryTransaction_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.GameMode;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.InteractionHand;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.PlayerActionAction;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.EntityLink;
import net.raphimc.viabedrock.protocol.model.FluidItemHit;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.model.inventory.BedrockInventoryTransaction;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.model.inventory.InventorySource;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryTransactionData;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.InventoryTransactionRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.BlockPlacementPredictionTracker;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.List;
import java.util.logging.Level;

public final class InteractionPackets {

    public static boolean handlePlayerAction(final PacketWrapper wrapper, final PlayerActionAction action) {
        final InventoryTransactionRewriter transactionRewriter = wrapper.user().get(InventoryTransactionRewriter.class);
        final InventoryContainer inventory = wrapper.user().get(InventoryTracker.class).getInventoryContainer();

        if (action == PlayerActionAction.RELEASE_USE_ITEM) {
            final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(
                0,
                null,
                null,
                ComplexInventoryTransaction_Type.ItemReleaseTransaction,
                new InventoryTransactionData.ReleaseItemTransactionData(
                    ItemReleaseActionType.Release,
                    inventory.getSelectedHotbarSlot(),
                    inventory.getSelectedHotbarItem(),
                    wrapper.user().get(EntityTracker.class).getClientPlayer().position(),
                    HandSlot.Mainhand
                )
            );
            final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper.user());
            transactionPacket.write(transactionRewriter.getInventoryTransactionType(), transaction);
            transactionPacket.sendToServer(BedrockProtocol.class);
            return true;
        }

        if (action == PlayerActionAction.CANCEL_USE_ITEM) {
            // Bedrock has no transaction for this, and a release would fire bows and tridents
            return true;
        }

        if (action != PlayerActionAction.DROP_ITEM && action != PlayerActionAction.DROP_ALL_ITEMS) {
            return false;
        }

        final BedrockItem currentItem = inventory.getSelectedHotbarItem();
        if (currentItem.isEmpty()) {
            return true;
        }

        final int slot = inventory.getSelectedHotbarSlot();
        final List<InventoryActionData> actions = hotbarDrop(slot, currentItem, action == PlayerActionAction.DROP_ALL_ITEMS);
        final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(
            0, null, actions, ComplexInventoryTransaction_Type.NormalTransaction,
            new InventoryTransactionData.NormalTransactionData()
        );
        final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper.user());
        transactionPacket.write(transactionRewriter.getInventoryTransactionType(), transaction);
        transactionPacket.sendToServer(BedrockProtocol.class);
        // Accepted drops may have no slot echo. Base the next Q on the remainder
        // without sending an equipment change. Server slot updates still take priority.
        inventory.setPredictedItem(slot, actions.get(0).toItem());
        return true;
    }

    static List<InventoryActionData> hotbarDrop(final int slot, final BedrockItem held, final boolean wholeStack) {
        final BedrockItem dropped = held.copy();
        final BedrockItem remaining;
        if (wholeStack || held.amount() == 1) {
            remaining = BedrockItem.empty();
        } else {
            dropped.setAmount(1);
            remaining = held.copy();
            remaining.setAmount(held.amount() - 1);
        }

        // Geyser reads the source slot from the first action and the world drop from the second.
        return List.of(
            new InventoryActionData(
                new InventorySource(InventorySourceType.Container_Inventory, ContainerID.CONTAINER_ID_INVENTORY.getValue(), InventorySourceFlags.No_Flag),
                slot, held, remaining
            ),
            new InventoryActionData(
                new InventorySource(InventorySourceType.World_Interaction, ContainerID.CONTAINER_ID_NONE.getValue(), InventorySourceFlags.No_Flag),
                0, BedrockItem.empty(), dropped
            )
        );
    }

    public static void register(final BedrockProtocol protocol) {
        // TODO: Track when the player start using item and send the StartUsingItem input data to the server.
        protocol.registerServerbound(ServerboundPackets26_3.USE_ITEM, ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper -> {
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);
            final InventoryContainer inventoryContainer = wrapper.user().get(InventoryTracker.class).getInventoryContainer();
            final InventoryTransactionRewriter inventoryTransactionRewriter = wrapper.user().get(InventoryTransactionRewriter.class);

            final int hand = wrapper.read(Types.VAR_INT); // hand
            final int sequence = wrapper.read(Types.VAR_INT); // sequence
            wrapper.read(Types.FLOAT); // yaw
            wrapper.read(Types.FLOAT); // pitch

            if (entityTracker.getClientPlayer().isDead()) {
                wrapper.cancel();
                wrapper.user().getChannel().attr(FluidItemHit.HIT).set(null);
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }
            // Bedrock only supports main-hand use here.
            if (hand != InteractionHand.MAIN_HAND.ordinal()) {
                wrapper.cancel();
                return;
            }

            final FluidItemHit placement = FluidItemHit.forSequence(wrapper.user().getChannel().attr(FluidItemHit.HIT).getAndSet(null), sequence);
            final ItemRewriter items = wrapper.user().get(ItemRewriter.class);
            final BedrockItem held = inventoryContainer.getSelectedHotbarItem();
            if (placement != null && (placement.pickup()
                ? "minecraft:bucket".equals(items.getItems().inverse().get(held.identifier()))
                : items.isBoatItem(held))) {
                wrapper.cancel();
                final BlockPosition position = placement.position();
                final Direction direction = placement.direction();
                final ChunkTracker chunks = wrapper.user().get(ChunkTracker.class);
                final int baseState = chunks.getBlockState(position);
                final int overlayState = chunks.getBlockState(1, position);
                final BlockStateRewriter blockStates = wrapper.user().get(BlockStateRewriter.class);
                final boolean overlayWater = baseState == chunks.bedrockAirId()
                    && CustomBlockTags.WATER.equals(blockStates.tag(overlayState));
                final int clickedState = overlayWater ? overlayState : baseState;
                final boolean water = CustomBlockTags.WATER.equals(blockStates.tag(clickedState));
                final BlockPosition result = placement.pickup() || water ? position : position.getRelative(direction.blockFace());
                if (placement.pickup()) {
                    // Keep Java's predicted pickup until the host confirms the source change or the normal rollback expires.
                    wrapper.user().get(BlockPlacementPredictionTracker.class).trackFluidChange(sequence, position, System.nanoTime());
                }
                sendUseOn(wrapper, entityTracker.getClientPlayer(), inventoryContainer, position, result, direction,
                    placement.click(), clickedState, !placement.pickup(), held);
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }

            // Java predicts a pour in USE_ITEM after clicking a supporting block in USE_ITEM_ON.
            // Acknowledge the second sequence too, or predicted lava can hide the host's obsidian.
            final int[] pour = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.BUCKET_POUR).getAndSet(null);
            if (pour != null && pour.length == 4 && pour[0] == sequence) {
                final BlockPosition target = new BlockPosition(pour[1], pour[2], pour[3]);
                wrapper.user().get(BlockPlacementPredictionTracker.class).trackFluidChange(sequence, target, System.nanoTime());
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
            }

            final BedrockInventoryTransaction inventoryTransaction = new BedrockInventoryTransaction(
                0, // legacy request id
                null,
                null,
                ComplexInventoryTransaction_Type.ItemUseTransaction,
                new InventoryTransactionData.UseItemTransactionData(
                    ItemUseActionType.Use,
                    ItemUseTriggerType.Unknown,
                    new BlockPosition(0, 0, 0), // block position
                    255, // block face
                    inventoryContainer.getSelectedHotbarSlot(),
                    HandSlot.Mainhand,
                    inventoryContainer.getSelectedHotbarItem(),
                    entityTracker.getClientPlayer().position(),
                    Position3f.ZERO, // click position
                    0, // block runtime id
                    ItemUsePredictedResult.Failure,
                    ItemUseClientCooldownState.Off
                )
            );
            wrapper.write(inventoryTransactionRewriter.getInventoryTransactionType(), inventoryTransaction);
        });

        protocol.registerServerbound(ServerboundPackets26_3.USE_ITEM_ON, null, wrapper -> {
            wrapper.cancel();

            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            final InteractionHand hand = InteractionHand.values()[wrapper.read(Types.VAR_INT)]; // hand

            final BlockPosition position = wrapper.read(Types.BLOCK_POSITION1_14); // block position
            final int faceInt = wrapper.read(Types.UNSIGNED_BYTE); // face
            final Direction direction = Direction.getFromVerticalId(faceInt);
            if (direction == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown block face id: " + faceInt);
                return;
            }
            final BlockFace face = direction.blockFace();
            final Position3f clickPosition = new Position3f(
                wrapper.read(Types.FLOAT), // x
                wrapper.read(Types.FLOAT), // y
                wrapper.read(Types.FLOAT)  // z
            );
            final boolean insideBlock = wrapper.read(Types.BOOLEAN); // inside block
            wrapper.read(Types.BOOLEAN); // world border, this doesn't exist on Bedrock.

            final int sequence = wrapper.read(Types.VAR_INT);

            // A held placement can already be queued when a death arrives. Acknowledge
            // the Java sequence without starting a new Bedrock transaction while dead.
            final Integer buildSequence = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.BUILD_SWING_SEQUENCE).getAndSet(null);
            final Integer skipSequence = wrapper.user().getChannel().attr(FluidItemHit.SKIP_USE_ON).getAndSet(null);
            if (clientPlayer.isDead() || hand != InteractionHand.MAIN_HAND || skipSequence != null && skipSequence == sequence) {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }
            final InventoryContainer inventory = inventoryTracker.getInventoryContainer();
            final BedrockItem heldItem = inventory.getSelectedHotbarItem();
            final BlockPlacementPredictionTracker predictions = wrapper.user().get(BlockPlacementPredictionTracker.class);
            final long now = System.nanoTime();
            final int clickedState = predictions.predictedBlockState(
                position, chunkTracker.getBlockState(position), chunkTracker.bedrockAirId(), now);
            // Only the integrated client can prove that this use changed no blocks.
            // A proxy or a missing/stale hint must retain the usual prediction barrier.
            final Integer unchanged = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.UNCHANGED_USE_SEQUENCE).getAndSet(null);
            final int[] hint = wrapper.user().getChannel().attr(BlockPlacementPredictionTracker.PLACED_STATE).getAndSet(null);
            final BlockPosition target = BlockPlacementPredictionTracker.placementTarget(hint, sequence, position,
                insideBlock ? position : position.getRelative(face));
            BedrockItem transactionItem = heldItem;
            if (unchanged == null || unchanged != sequence) {
                final int doorOffset = wrapper.user().get(BlockStateRewriter.class).doorNeighborOffset(clickedState);
                if (doorOffset != 0) {
                    predictions.rememberDoor(position, doorOffset, now);
                }
                final int javaState = BlockPlacementPredictionTracker.placedJavaState(hint, sequence, target);
                // A changed block elsewhere (e.g. an interaction) is not a new support at the target.
                final int placedState = hint != null && javaState <= ProtocolConstants.JAVA_AIR_ID ? 0
                    : wrapper.user().get(ItemRewriter.class).placementBlockState(heldItem, direction, javaState);
                if (placedState != 0 && clientPlayer.javaGameMode() == GameMode.SURVIVAL) {
                    // Java still sends USE_ITEM_ON when its own feet blocked placement.
                    // A delayed Bedrock rejection can then undo the next valid floor.
                    // Leave explicit client hints and any potentially usable block alone.
                    if (hint == null && unchanged == null && buildSequence == null && !insideBlock
                        && direction == Direction.UP && !clientPlayer.isRiding() && !clientPlayer.isGliding()
                        && !clientPlayer.hasContinuousVerticalMovement()
                        && occupiesTowerTarget(target, clientPlayer.position(), clientPlayer.eyeOffset(), clientPlayer.rotation().x())
                        && chunkTracker.getBlockState(target) == chunkTracker.bedrockAirId()) {
                        final BlockStateRewriter states = wrapper.user().get(BlockStateRewriter.class);
                        if (plainTowerBlock(states.blockState(clickedState)) && plainTowerBlock(states.blockState(placedState))) {
                            PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                            return;
                        }
                    }
                    transactionItem = predictions.trackBridgePlacement(sequence, position, target, placedState, now,
                        inventory.getSelectedHotbarSlot(), heldItem);
                } else {
                    predictions.trackPlacement(sequence, position, target, placedState, now);
                }
            }
            PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);

            sendUseOn(wrapper, clientPlayer, inventory, position, target, direction, clickPosition, clickedState, false, transactionItem);
            // Java plays its placement swing locally without sending a PUNCH.
            if (buildSequence != null && buildSequence == sequence) {
                clientPlayer.sendSwingPacketToServer(ActorSwingSource.Build);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SET_ENTITY_LINK, ClientboundPackets26_4.SET_PASSENGERS, wrapper -> {
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);

            final EntityLink linkType = wrapper.read(BedrockTypes.ENTITY_LINK);
            final Entity vehicle = entityTracker.getEntityByUid(linkType.fromEntityUniqueId());
            if (vehicle == null) {
                wrapper.cancel();
                return;
            }

            final ClientPlayerEntity clientPlayer = entityTracker.getClientPlayer();
            final boolean wasRiding = clientPlayer.mountEntityRuntimeId() == vehicle.runtimeId();
            if (linkType.type() == ActorLinkType.None) {
                entityTracker.unlinkPassenger(vehicle, linkType.toEntityUniqueId());
            } else {
                final Entity passenger = entityTracker.getEntityByUid(linkType.toEntityUniqueId());
                if (passenger == null || passenger == vehicle) {
                    wrapper.cancel();
                    return;
                }
                final Entity previous = entityTracker.linkPassenger(vehicle, passenger, linkType.type() == ActorLinkType.Riding);
                if (previous != null) {
                    PlayerActionPacketFactory.sendJavaSetPassengers(wrapper.user(), previous);
                }
            }
            PlayerActionPacketFactory.writeJavaSetPassengers(wrapper, vehicle);
            if (wasRiding && !clientPlayer.isRiding()) {
                // Java has to remove the rider before it accepts a new position.
                wrapper.send(BedrockProtocol.class);
                wrapper.cancel();
                clientPlayer.leaveVehicle(vehicle);
            }
        });

    }

    static boolean occupiesTowerTarget(final BlockPosition target, final Position3f eyes, final float eyeOffset, final float pitch) {
        final float height = eyes.y() - eyeOffset - target.y();
        // Keep the clearance boundary conservative despite Bedrock float rounding.
        return pitch >= 89F && height >= -0.0001F && height < 0.9999F
            && Math.floor(eyes.x()) == target.x() && Math.floor(eyes.z()) == target.z();
    }

    static boolean plainTowerBlock(final BlockState state) {
        if (state == null || !"minecraft".equals(state.namespace())) {
            return false;
        }
        return switch (state.identifier()) {
            case "stone", "cobblestone", "dirt", "netherrack", "deepslate", "cobbled_deepslate",
                 "andesite", "diorite", "granite", "blackstone", "end_stone", "tuff", "gravel", "sand" -> true;
            default -> false;
        };
    }

    static void sendUseOn(final PacketWrapper wrapper, final ClientPlayerEntity clientPlayer,
                                  final InventoryContainer inventory, final BlockPosition position,
                                  final BlockPosition resultPosition, final Direction direction,
                                  final Position3f clickPosition, final int clickedState, final boolean boatPlacement,
                                  final BedrockItem heldItem) {
        // The bedrock client will send a start item use on action to the server first.
        PlayerActionPacketFactory.sendBedrockPlayerAction(
            wrapper.user(),
            clientPlayer.runtimeId(),
            PlayerActionType.StartItemUseOn,
            position,
            resultPosition,
            direction.verticalId()
        );

        final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper.user());

        BedrockItem predictedToItem = heldItem.copy();
        final boolean insertingEye = "minecraft:ender_eye".equals(wrapper.user().get(ItemRewriter.class).getItems().inverse().get(heldItem.identifier()))
            && BlockStateRewriter.isEmptyPortalFrame(wrapper.user().get(BlockStateRewriter.class).blockState(clickedState));
        if (insertingEye) {
            wrapper.user().get(BlockPlacementPredictionTracker.class).rememberPortalEye(position, System.nanoTime());
        }
        if ((boatPlacement || insertingEye || predictedToItem.blockRuntimeId() != 0) && clientPlayer.javaGameMode() != GameMode.CREATIVE) {
            predictedToItem.setAmount(predictedToItem.amount() - 1);
        }
        if (predictedToItem.amount() <= 0) {
            predictedToItem = BedrockItem.empty();
        }

        final BedrockInventoryTransaction inventoryTransaction = new BedrockInventoryTransaction(
            0, // legacy request id
            null,
            List.of(
                new InventoryActionData(
                    new InventorySource(InventorySourceType.Container_Inventory, ContainerID.CONTAINER_ID_INVENTORY.getValue(), InventorySourceFlags.No_Flag),
                    inventory.getSelectedHotbarSlot(),
                    heldItem,
                    predictedToItem
                )
            ),
            ComplexInventoryTransaction_Type.ItemUseTransaction,
            new InventoryTransactionData.UseItemTransactionData(
                ItemUseActionType.Place,
                ItemUseTriggerType.Player_Input,
                position,
                direction.verticalId(),
                inventory.getSelectedHotbarSlot(),
                HandSlot.Mainhand,
                heldItem,
                clientPlayer.position(),
                clickPosition,
                clickedState,
                ItemUsePredictedResult.Success,
                ItemUseClientCooldownState.Off
            )
        );
        transactionPacket.write(wrapper.user().get(InventoryTransactionRewriter.class).getInventoryTransactionType(), inventoryTransaction);

        transactionPacket.sendToServer(BedrockProtocol.class);

        // Bedrock sends a stop item use on after the transaction packet
        PlayerActionPacketFactory.sendBedrockPlayerAction(
            wrapper.user(),
            clientPlayer.runtimeId(),
            PlayerActionType.StopItemUseOn,
            position,
            new BlockPosition(0, 0, 0),
            0
        );
    }

    private InteractionPackets() {
    }

}
