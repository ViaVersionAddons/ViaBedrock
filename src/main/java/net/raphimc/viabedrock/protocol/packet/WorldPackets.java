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

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.*;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.chunks.ChunkSection;
import com.viaversion.viaversion.api.minecraft.chunks.PaletteType;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandlers;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.libs.fastutil.ints.IntObjectPair;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import com.viaversion.viaversion.util.MathUtil;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.chunk.BedrockChunk;
import net.raphimc.viabedrock.api.chunk.BlockEntityWithBlockState;
import net.raphimc.viabedrock.api.chunk.datapalette.BedrockBiomeArray;
import net.raphimc.viabedrock.api.chunk.datapalette.BedrockDataPalette;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSection;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSectionImpl;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.Dimension;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.PlayerActionType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ServerboundLoadingScreenPacketType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.SpawnPositionType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.SubChunkPacketPayload_SubChunkRequestResult;
import net.raphimc.viabedrock.protocol.data.enums.java.Relative;
import net.raphimc.viabedrock.protocol.data.enums.java.RespawnKeepFlag;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.model.BlockChangeEntry;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.rewriter.BlockEntityRewriter;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.blockentity.SignBlockEntityRewriter;
import net.raphimc.viabedrock.protocol.storage.*;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class WorldPackets {

    private static final int SPONGE_REFRESH_RADIUS = 6;

    private static final PacketHandler UPDATE_BLOCK_HANDLER = wrapper -> {
        final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
        final BlockStateRewriter blockStateRewriter = wrapper.user().get(BlockStateRewriter.class);
        final BlockPosition position = wrapper.get(Types.BLOCK_POSITION1_14, 0);
        final int blockState = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // block state
        wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // flags
        final int layer = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // layer
        if (layer < 0 || layer > 1) {
            wrapper.cancel();
            return;
        }

        final BlockPlacementPredictionTracker predictionTracker = wrapper.user().get(BlockPlacementPredictionTracker.class);
        final boolean authoritativeAir = blockState == chunkTracker.bedrockAirId();
        final boolean suppressBreakingReassertion = layer == 0
            && predictionTracker.shouldSuppressBreakingReassertion(position, authoritativeAir);
        final int previousBlockState = chunkTracker.getBlockState(layer, position);
        final IntObjectPair<BlockEntity> remappedBlock = chunkTracker.handleBlockChange(position, layer, blockState);
        scheduleSpongeRefresh(chunkTracker, blockStateRewriter, position, layer, previousBlockState, blockState);
        if (remappedBlock == null) {
            wrapper.cancel();
            return;
        }

        wrapper.write(Types.VAR_INT, remappedBlock.keyInt()); // block state

        if (layer == 0 && authoritativeAir) {
            finishConfirmedBreak(wrapper.user(), position);
        }
        final boolean predictionConfirmed = layer == 0
            && predictionTracker.resolveBlockUpdate(position, authoritativeAir);

        if (suppressBreakingReassertion) {
            // Retain the authoritative solid state for timeout rollback, but do not show it to
            // Java while Bedrock is still processing a locally completed break prediction.
            wrapper.cancel();
            return;
        }
        if (blockStateRewriter.verticalPlant(previousBlockState) != blockStateRewriter.verticalPlant(blockState)) {
            chunkTracker.refreshPlantNeighbors(position);
        }
        chunkTracker.updateCustomBlockDisplay(position);

        final Set<BlockPosition> doorNeighbors;
        if (layer == 0 && (blockStateRewriter.doorNeighborOffset(previousBlockState) != 0
            || blockStateRewriter.doorNeighborOffset(blockState) != 0)) {
            doorNeighbors = new HashSet<>();
            chunkTracker.collectDoorNeighbors(doorNeighbors, position, previousBlockState, blockState);
        } else {
            doorNeighbors = Set.of();
        }
        if (remappedBlock.value() != null || predictionConfirmed || !doorNeighbors.isEmpty()) {
            wrapper.send(BedrockProtocol.class);
            wrapper.cancel();
            if (remappedBlock.value() != null) {
                PacketFactory.sendJavaBlockEntityData(wrapper.user(), position, remappedBlock.value());
            }
            for (BlockPosition neighbor : doorNeighbors) {
                PacketFactory.sendJavaBlockUpdate(wrapper.user(), neighbor, chunkTracker.getJavaBlockState(neighbor));
            }
            if (predictionConfirmed) {
                PacketFactory.flushJavaBlockChangedAck(wrapper.user());
            }
        }
    };

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientbound(ClientboundBedrockPackets.SET_SPAWN_POSITION, ClientboundPackets26_4.SET_DEFAULT_SPAWN_POSITION, wrapper -> {
            final int rawType = wrapper.read(BedrockTypes.VAR_INT); // type
            final SpawnPositionType type = SpawnPositionType.getByValue(rawType);
            if (type == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown SpawnPositionType: " + rawType);
                wrapper.cancel();
                return;
            }
            final BlockPosition compassPosition = wrapper.read(BedrockTypes.BLOCK_POSITION); // compass position
            final Dimension dimension = Dimension.getByValue(wrapper.read(BedrockTypes.VAR_INT)); // dimension
            if (dimension == null) {
                wrapper.cancel();
                return;
            }
            wrapper.read(BedrockTypes.BLOCK_POSITION); // spawn position

            switch (type) {
                case WorldSpawn -> {
                    wrapper.write(Types.GLOBAL_POSITION, new GlobalBlockPosition(dimension.getKey(), compassPosition.x(), compassPosition.y(), compassPosition.z()));
                    wrapper.write(Types.FLOAT, 0F); // yaw
                    wrapper.write(Types.FLOAT, 0F); // pitch
                }
                case PlayerRespawn -> wrapper.cancel();
                default -> throw new IllegalStateException("Unhandled SpawnPositionType: " + type);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CHANGE_DIMENSION, ClientboundPackets26_4.RESPAWN, wrapper -> {
            final GameSessionStorage gameSession = wrapper.user().get(GameSessionStorage.class);
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);

            final Dimension dimension = Dimension.values()[wrapper.read(BedrockTypes.VAR_INT)]; // dimension
            final Position3f position = wrapper.read(BedrockTypes.POSITION_3F); // position
            final boolean respawn = wrapper.read(Types.BOOLEAN); // respawn
            final Long loadingScreenId;
            if (wrapper.read(Types.BOOLEAN)) { // has loading screen id
                loadingScreenId = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // loading screen id
            } else {
                loadingScreenId = null;
            }

            if (dimension == wrapper.user().get(ChunkTracker.class).getDimension()) {
                // Bedrock client gets stuck in loading terrain until a proper CHANGE_DIMENSION packet is received
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received CHANGE_DIMENSION packet for the same dimension");
            }

            wrapper.user().get(BlockPlacementPredictionTracker.class).clearPredictionsForDimensionChange();
            wrapper.user().put(new ChunkTracker(wrapper.user(), dimension));
            final EntityTracker oldEntityTracker = wrapper.user().get(EntityTracker.class);
            final ClientPlayerEntity clientPlayer = oldEntityTracker.getClientPlayer();
            final EntityTracker newEntityTracker = oldEntityTracker.forNextDimension();
            newEntityTracker.addEntity(clientPlayer);
            wrapper.user().put(newEntityTracker);

            // Bedrock can leave the respawn flag unset on a cross-dimension death.
            // Snapshot the decision here so an intervening health update cannot split the pair.
            final ClientPlayerEntity.DimensionChangeInfo change = new ClientPlayerEntity.DimensionChangeInfo(loadingScreenId, respawn || clientPlayer.isDead());
            if (change.usesLoadingScreen()) {
                PacketFactory.sendBedrockLoadingScreen(wrapper.user(), ServerboundLoadingScreenPacketType.StartLoadingScreen, loadingScreenId);
            }
            clientPlayer.setPosition(new Position3f(position.x(), position.y() + clientPlayer.eyeOffset(), position.z()));
            clientPlayer.setDimensionChangeInfo(change);
            inventoryTracker.cancelOpeningClicks();
            if (inventoryTracker.isContainerOpen()) {
                inventoryTracker.setCurrentContainerClosed(true);
            }
            if (inventoryTracker.getCurrentForm() != null) {
                inventoryTracker.closeCurrentForm();
            }

            PacketFactory.writeJavaSpawnInfo(wrapper, dimension, clientPlayer.javaGameMode(), gameSession.isFlatGenerator());
            // Java copies zero health from the dead entity when ENTITY_DATA is retained.
            final int keepData = change.respawning() ? 0 : RespawnKeepFlag.ENTITY_DATA.getBit();
            wrapper.write(Types.BYTE, (byte) (RespawnKeepFlag.ATTRIBUTE_MODIFIERS.getBit() | keepData));
            wrapper.send(BedrockProtocol.class);
            if (change.respawning()) {
                // Clearing the dead player's metadata also resets Java's skin layer mask.
                // Restore only model customization, never the old zero health.
                clientPlayer.sendInitialEntityData();
            }
            // Re-evaluate even stationary markers. Bedrock may only send a visibility
            // delta for an existing handle, or no update at all on return.
            newEntityTracker.locatorBar().refreshAll(newEntityTracker);
            clientPlayer.markJavaDimensionRespawnSent();
            clientPlayer.sendInteractionRanges();
            wrapper.cancel();
            clientPlayer.sendPlayerPositionPacketToClient(Relative.NONE);
            // Restore portal health, but don't reopen the death screen before ReadyToSpawn.
            if (!clientPlayer.isDead()) {
                clientPlayer.sendAttribute("minecraft:health");
            }
            clientPlayer.sendEffects(); // Java client always resets effects on respawn. Resend them
            clientPlayer.setAbilities(clientPlayer.abilities()); // Java client always resets abilities on respawn. Resend them

            final PacketWrapper initializeBorder = PacketWrapper.create(ClientboundPackets26_4.INITIALIZE_BORDER, wrapper.user());
            initializeBorder.write(Types.DOUBLE, 0D); // center x
            initializeBorder.write(Types.DOUBLE, 0D); // center z
            initializeBorder.write(Types.DOUBLE, 0D); // old size
            initializeBorder.write(Types.DOUBLE, 60_000_000D); // new size
            initializeBorder.write(Types.VAR_LONG, 0L); // lerp time
            initializeBorder.write(Types.VAR_INT, 60_000_000); // new absolute max size
            initializeBorder.write(Types.VAR_INT, 0); // warning blocks
            initializeBorder.write(Types.VAR_INT, 0); // warning time
            initializeBorder.send(BedrockProtocol.class);

            PacketFactory.sendJavaContainerSetContent(wrapper.user(), inventoryTracker.getInventoryContainer()); // Java client always resets inventory on respawn. Resend it
            inventoryTracker.getInventoryContainer().sendSelectedHotbarSlotToClient(); // Java client always resets selected hotbar slot on respawn. Resend it
        });
        protocol.registerClientbound(ClientboundBedrockPackets.LEVEL_CHUNK, null, wrapper -> {
            wrapper.cancel();
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            final GameSessionStorage gameSession = wrapper.user().get(GameSessionStorage.class);

            final int chunkX = wrapper.read(BedrockTypes.VAR_INT); // chunk x
            final int chunkZ = wrapper.read(BedrockTypes.VAR_INT); // chunk z
            final Dimension dimension = Dimension.getByValue(wrapper.read(BedrockTypes.VAR_INT)); // dimension
            if (dimension != chunkTracker.getDimension()) {
                return;
            }
            final int sectionCount = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // sub chunk count
            final boolean requestSubChunks = wrapper.read(Types.BOOLEAN); // has client request limit

            final int startY = chunkTracker.getMinY() >> 4;
            final int endY = chunkTracker.getMaxY() >> 4;
            int requestSectionCount = 0;
            if (requestSubChunks) {
                final int subChunkLimit = wrapper.read(BedrockTypes.VAR_INT); // client request limit
                requestSectionCount = subChunkLimit < 0 ? endY - startY : Math.min(subChunkLimit, endY - startY - 1) + 1;
            }

            final BedrockChunk previousChunk = chunkTracker.getChunk(chunkX, chunkZ);
            if (previousChunk != null) {
                chunkTracker.unloadChunk(new ChunkPosition(chunkX, chunkZ));
                if (requestSubChunks && previousChunk.isRequestSubChunks()) {
                    requestSectionCount = endY - startY;
                }
            }

            // Request-mode LevelChunk packets normally embed zero sections. Keep the requested
            // range mergeable so block updates can be queued until each SubChunk response arrives.
            final BedrockChunk chunk = chunkTracker.createChunk(chunkX, chunkZ, Math.max(requestSectionCount, sectionCount));
            if (chunk == null) {
                return;
            }
            chunk.setRequestSubChunks(requestSubChunks);

            final int fRequestSectionCount = requestSectionCount;
            final Consumer<byte[]> dataConsumer = combinedData -> {
                try {
                    if (fRequestSectionCount > sectionCount) {
                        chunkTracker.requestSubChunks(chunkX, chunkZ, startY + sectionCount, MathUtil.clamp(startY + fRequestSectionCount, startY + 1, endY));
                    }
                    final ByteBuf dataBuf = Unpooled.wrappedBuffer(combinedData);

                    final BedrockChunkSection[] sections = chunk.getSections();
                    final List<BlockEntity> blockEntities = chunk.blockEntities();
                    try {
                        for (int i = 0; i < sectionCount; i++) {
                            sections[i].mergeWith(chunkTracker.handleBlockPalette(BedrockTypes.CHUNK_SECTION.read(dataBuf))); // chunk section
                            sections[i].applyPendingBlockUpdates(chunkTracker.bedrockAirId());
                        }
                        if (gameSession.getBedrockVanillaVersion().isLowerThan("1.18.0")) {
                            // A legacy template still uses a flat 16x16 biome table. On
                            // 26.70 its entries are little-endian shorts, even on old worlds.
                            final int wire = protocol.wireProtocolVersion(wrapper.user().get(HandshakeStorage.class).protocolVersion());
                            final BedrockBiomeArray biomeData = BedrockBiomeArray.read(dataBuf, wire >= 2259);
                            for (ChunkSection section : sections) {
                                section.addPalette(PaletteType.BIOMES, biomeData.copy());
                            }
                        } else {
                            // Biomes cover the dimension height, independently of the block section count.
                            for (int i = 0; i < sections.length; i++) {
                                BedrockDataPalette biomePalette = BedrockTypes.RUNTIME_DATA_PALETTE.read(dataBuf); // biome palette
                                if (biomePalette == null) {
                                    if (i == 0) {
                                        throw new RuntimeException("First biome palette can not point to previous biome palette");
                                    }
                                    biomePalette = ((BedrockDataPalette) sections[i - 1].palette(PaletteType.BIOMES)).copy();
                                }
                                sections[i].addPalette(PaletteType.BIOMES, biomePalette);
                            }
                        }

                        // Border blocks: an unsigned column count, then one packed X/Z byte per column.
                        dataBuf.skipBytes(dataBuf.readUnsignedByte()); // border block columns
                        while (dataBuf.isReadable()) {
                            final Tag tag = BedrockTypes.NETWORK_TAG.read(dataBuf); // block entity tag
                            if (tag instanceof CompoundTag) { // Ignore non-compound tags
                                blockEntities.add(new BedrockBlockEntity((CompoundTag) tag));
                            }
                        }
                    } catch (final IndexOutOfBoundsException ignored) {
                        // Bedrock client stops reading at whatever point and loads whatever it has read successfully
                    } catch (final Throwable e) {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Error reading chunk data", e);
                    }

                    chunkTracker.sendChunkInNextTick(chunkX, chunkZ);
                } catch (final Throwable e) {
                    throw new RuntimeException("Error handling chunk data", e);
                }
            };

            final boolean cachingEnabled = wrapper.read(Types.BOOLEAN); // caching enabled
            final Long[] blobs = wrapper.read(BedrockTypes.LONG_ARRAY); // blob ids (always present in 1.26.40)
            final byte[] data = wrapper.read(BedrockTypes.BYTE_ARRAY); // data
            wrapper.read(Types.BOOLEAN); // biome update
            if (cachingEnabled) {
                final int expectedLength = requestSubChunks ? 1 : sectionCount + 1;
                if (blobs.length != expectedLength) {
                    throw new IllegalStateException("Invalid blob count: " + blobs.length + " (expected " + expectedLength + ")");
                }
                wrapper.user().get(BlobCache.class).getBlob(blobs).thenAccept(blob -> {
                    final byte[] combinedData = new byte[data.length + blob.length];
                    System.arraycopy(blob, 0, combinedData, 0, blob.length);
                    System.arraycopy(data, 0, combinedData, blob.length, data.length);
                    dataConsumer.accept(combinedData);
                });
            } else {
                if (blobs.length != 0) {
                    throw new IllegalStateException("Received blob ids while chunk caching is disabled");
                }
                dataConsumer.accept(data);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SUB_CHUNK, null, wrapper -> {
            wrapper.cancel();
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);

            final boolean cachingEnabled = wrapper.read(Types.BOOLEAN); // caching enabled
            final Dimension dimension = Dimension.getByValue(wrapper.read(BedrockTypes.VAR_INT)); // dimension
            if (dimension != chunkTracker.getDimension()) {
                return;
            }
            final BlockPosition center = new BlockPosition(
                wrapper.read(BedrockTypes.INT_LE),
                wrapper.read(BedrockTypes.INT_LE),
                wrapper.read(BedrockTypes.INT_LE)
            ); // center position
            final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // count

            for (int i = 0; i < count; i++) {
                final var entry = wrapper.read(BedrockTypes.SUB_CHUNK_ENTRY);
                final BlockPosition offset = entry.offset();
                final SubChunkPacketPayload_SubChunkRequestResult result = entry.result();
                final byte[] data = entry.data();

                final BlockPosition absolute = new BlockPosition(center.x() + offset.x(), center.y() + offset.y(), center.z() + offset.z());
                final Consumer<byte[]> dataConsumer = combinedData -> {
                    try {
                        if (result == SubChunkPacketPayload_SubChunkRequestResult.SuccessAllAir) {
                            if (chunkTracker.mergeSubChunk(absolute.x(), absolute.y(), absolute.z(), new BedrockChunkSectionImpl(), new ArrayList<>())) {
                                chunkTracker.sendChunkInNextTick(absolute.x(), absolute.z());
                            }
                        } else if (result == SubChunkPacketPayload_SubChunkRequestResult.Success) {
                            final ByteBuf dataBuf = Unpooled.wrappedBuffer(combinedData);

                            BedrockChunkSection section = new BedrockChunkSectionImpl();
                            final List<BedrockBlockEntity> blockEntities = new ArrayList<>();
                            try {
                                section = BedrockTypes.CHUNK_SECTION.read(dataBuf); // chunk section
                                while (dataBuf.isReadable()) {
                                    final Tag tag = BedrockTypes.NETWORK_TAG.read(dataBuf); // block entity tag
                                    if (tag instanceof CompoundTag) { // Ignore non-compound tags
                                        blockEntities.add(new BedrockBlockEntity((CompoundTag) tag));
                                    }
                                }
                            } catch (final IndexOutOfBoundsException ignored) {
                                // Bedrock client stops reading at whatever point and loads whatever it has read successfully
                            } catch (final Throwable e) {
                                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Error reading sub chunk data", e);
                            }
                            if (chunkTracker.mergeSubChunk(absolute.x(), absolute.y(), absolute.z(), section, blockEntities)) {
                                chunkTracker.sendChunkInNextTick(absolute.x(), absolute.z());
                            }
                        } else {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received sub chunk with result " + result);
                            chunkTracker.requestSubChunk(absolute.x(), absolute.y(), absolute.z());
                        }
                    } catch (final Throwable e) {
                        throw new RuntimeException("Error handling sub chunk data", e);
                    }
                };

                if (cachingEnabled && entry.blobId() != null) {
                    final long hash = entry.blobId();
                    wrapper.user().get(BlobCache.class).getBlob(hash).thenAccept(blob -> {
                        if (data.length == 0) {
                            dataConsumer.accept(blob);
                        } else if (blob.length == 0) {
                            dataConsumer.accept(data);
                        } else {
                            final byte[] combinedData = new byte[data.length + blob.length];
                            System.arraycopy(blob, 0, combinedData, 0, blob.length);
                            System.arraycopy(data, 0, combinedData, blob.length, data.length);
                            dataConsumer.accept(combinedData);
                        }
                    });
                } else {
                    dataConsumer.accept(data);
                }
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_BLOCK, ClientboundPackets26_4.BLOCK_UPDATE, new PacketHandlers() {
            @Override
            protected void register() {
                map(BedrockTypes.BLOCK_POSITION, Types.BLOCK_POSITION1_14); // position
                handler(UPDATE_BLOCK_HANDLER);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_BLOCK_SYNCED, ClientboundPackets26_4.BLOCK_UPDATE, new PacketHandlers() {
            @Override
            protected void register() {
                map(BedrockTypes.BLOCK_POSITION, Types.BLOCK_POSITION1_14); // position
                handler(UPDATE_BLOCK_HANDLER);
                read(BedrockTypes.UNSIGNED_VAR_LONG); // entity runtime id
                read(BedrockTypes.UNSIGNED_VAR_LONG); // block sync type
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_SUB_CHUNK_BLOCKS, null, wrapper -> {
            wrapper.cancel(); // Need multiple packets because offsets can go over chunk boundaries
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            wrapper.read(BedrockTypes.BLOCK_POSITION); // position | Seems to be unused by the Bedrock client
            final BlockChangeEntry[][] blockUpdatesArray = new BlockChangeEntry[2][];
            blockUpdatesArray[0] = wrapper.read(BedrockTypes.BLOCK_CHANGE_ENTRY_ARRAY); // standard blocks
            blockUpdatesArray[1] = wrapper.read(BedrockTypes.BLOCK_CHANGE_ENTRY_ARRAY); // extra blocks

            final Map<BlockPosition, Integer> changedStates = new LinkedHashMap<>();
            final Map<BlockPosition, BlockEntity> blockEntities = new HashMap<>();
            final Set<BlockPosition> plantChanges = new HashSet<>();
            final Set<BlockPosition> doorUpdates = new HashSet<>();
            final BlockStateRewriter blockStateRewriter = wrapper.user().get(BlockStateRewriter.class);
            boolean predictionConfirmed = false;
            for (int layer = 0; layer < blockUpdatesArray.length; layer++) {
                for (BlockChangeEntry entry : blockUpdatesArray[layer]) {
                    final BlockPlacementPredictionTracker predictionTracker = wrapper.user().get(BlockPlacementPredictionTracker.class);
                    final boolean authoritativeAir = entry.blockState() == chunkTracker.bedrockAirId();
                    final boolean suppressBreakingReassertion = layer == 0
                        && predictionTracker.shouldSuppressBreakingReassertion(entry.position(), authoritativeAir);
                    final int previousBlockState = chunkTracker.getBlockState(layer, entry.position());
                    final IntObjectPair<BlockEntity> remappedBlock = chunkTracker.handleBlockChange(entry.position(), layer, entry.blockState());
                    scheduleSpongeRefresh(chunkTracker, wrapper.user().get(BlockStateRewriter.class), entry.position(), layer,
                        previousBlockState, entry.blockState());
                    if (remappedBlock == null) {
                        continue;
                    }
                    if (layer == 0) {
                        if (authoritativeAir) {
                            finishConfirmedBreak(wrapper.user(), entry.position());
                        }
                        predictionConfirmed |= predictionTracker.resolveBlockUpdate(entry.position(), authoritativeAir);
                    }
                    if (suppressBreakingReassertion) {
                        // Keep it in ChunkTracker for a possible timeout rollback, without
                        // momentarily restoring the block in Java before Bedrock confirms air.
                        continue;
                    }
                    if (blockStateRewriter.verticalPlant(previousBlockState) != blockStateRewriter.verticalPlant(entry.blockState())) {
                        plantChanges.add(entry.position());
                    }
                    chunkTracker.updateCustomBlockDisplay(entry.position());
                    if (remappedBlock.value() != null) {
                        blockEntities.put(entry.position(), remappedBlock.value());
                    }

                    if (layer == 0 && (blockStateRewriter.doorNeighborOffset(previousBlockState) != 0
                        || blockStateRewriter.doorNeighborOffset(entry.blockState()) != 0)) {
                        chunkTracker.collectDoorNeighbors(doorUpdates, entry.position(), previousBlockState, entry.blockState());
                        doorUpdates.add(entry.position());
                    }

                    changedStates.put(entry.position(), remappedBlock.keyInt());
                }
            }

            final BlockPlacementPredictionTracker predictionTracker = wrapper.user().get(BlockPlacementPredictionTracker.class);
            for (BlockPosition position : doorUpdates) {
                if (!predictionTracker.isPendingBreaking(position) && blockStateRewriter.doorNeighborOffset(chunkTracker.getBlockState(position)) != 0) {
                    changedStates.put(position, chunkTracker.getJavaBlockState(position));
                }
            }
            final Map<BlockPosition, List<BlockChangeRecord>> blockChanges = new HashMap<>();
            changedStates.forEach((position, state) -> {
                final BlockPosition section = new BlockPosition(position.x() >> 4, position.y() >> 4, position.z() >> 4);
                blockChanges.computeIfAbsent(section, k -> new ArrayList<>()).add(
                    new BlockChangeRecord1_16_2(position.x() & 15, position.y() & 15, position.z() & 15, state));
            });
            for (Map.Entry<BlockPosition, List<BlockChangeRecord>> entry : blockChanges.entrySet()) {
                final BlockPosition chunkPosition = entry.getKey();
                final List<BlockChangeRecord> changes = entry.getValue();
                final long chunkKey = packSectionPosition(chunkPosition);

                final PacketWrapper multiBlockChange = wrapper.create(ClientboundPackets26_4.SECTION_BLOCKS_UPDATE);
                multiBlockChange.write(Types.LONG, chunkKey); // chunk position
                multiBlockChange.write(Types.VAR_LONG_BLOCK_CHANGE_ARRAY, changes.toArray(new BlockChangeRecord[0])); // block change records
                multiBlockChange.send(BedrockProtocol.class);
            }
            plantChanges.forEach(chunkTracker::refreshPlantNeighbors);
            for (Map.Entry<BlockPosition, BlockEntity> entry : blockEntities.entrySet()) {
                PacketFactory.sendJavaBlockEntityData(wrapper.user(), entry.getKey(), entry.getValue());
            }
            if (predictionConfirmed) {
                PacketFactory.flushJavaBlockChangedAck(wrapper.user());
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.BLOCK_ENTITY_DATA, ClientboundPackets26_4.BLOCK_ENTITY_DATA, new PacketHandlers() {
            @Override
            protected void register() {
                map(BedrockTypes.BLOCK_POSITION, Types.BLOCK_POSITION1_14); // position
                handler(wrapper -> {
                    final Tag tag = wrapper.read(BedrockTypes.NETWORK_TAG); // block entity tag
                    if (!(tag instanceof CompoundTag)) {
                        wrapper.cancel();
                        return;
                    }

                    final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
                    final BedrockBlockEntity bedrockBlockEntity = new BedrockBlockEntity(wrapper.get(Types.BLOCK_POSITION1_14, 0), (CompoundTag) tag);
                    chunkTracker.addBlockEntity(bedrockBlockEntity);

                    final int state = chunkTracker.getBlockState(bedrockBlockEntity.position());
                    final BlockStateRewriter blocks = wrapper.user().get(BlockStateRewriter.class);
                    if (CustomBlockTags.ITEM_FRAME.equals(blocks.tag(state))) {
                        wrapper.user().get(EntityTracker.class).itemFrames().update(bedrockBlockEntity.position(), blocks.blockState(state), bedrockBlockEntity);
                        wrapper.cancel();
                        return;
                    }

                    final BlockEntity javaBlockEntity = BlockEntityRewriter.toJava(wrapper.user(), state, bedrockBlockEntity);
                    if (javaBlockEntity instanceof BlockEntityWithBlockState blockEntityWithBlockState) {
                        PacketFactory.sendJavaBlockUpdate(wrapper.user(), bedrockBlockEntity.position(), blockEntityWithBlockState.blockState());
                    }

                    if (javaBlockEntity != null && javaBlockEntity.tag() != null) {
                        wrapper.write(Types.VAR_INT, javaBlockEntity.typeId()); // type
                        wrapper.write(Types.COMPOUND_TAG, javaBlockEntity.tag()); // block entity tag
                    } else {
                        wrapper.cancel();
                    }
                });
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.NETWORK_CHUNK_PUBLISHER_UPDATE, ClientboundPackets26_4.SET_CHUNK_CACHE_RADIUS, wrapper -> {
            final BlockPosition position = wrapper.read(BedrockTypes.BLOCK_POSITION); // center position
            final int radius = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT) >> 4; // radius
            wrapper.write(Types.VAR_INT, radius); // radius

            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            chunkTracker.setRadius(radius);
            chunkTracker.setCenter(position.x() >> 4, position.z() >> 4);

            final PacketWrapper updateViewPosition = wrapper.create(ClientboundPackets26_4.SET_CHUNK_CACHE_CENTER);
            updateViewPosition.write(Types.VAR_INT, position.x() >> 4); // chunk x
            updateViewPosition.write(Types.VAR_INT, position.z() >> 4); // chunk z
            updateViewPosition.send(BedrockProtocol.class);

            final int count = wrapper.read(BedrockTypes.INT_LE); // server built chunks count
            for (int i = 0; i < count; i++) {
                wrapper.read(BedrockTypes.VAR_INT); // chunk x
                wrapper.read(BedrockTypes.VAR_INT); // chunk z
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CHUNK_RADIUS_UPDATED, ClientboundPackets26_4.SET_CHUNK_CACHE_RADIUS, new PacketHandlers() {
            @Override
            public void register() {
                map(BedrockTypes.VAR_INT, Types.VAR_INT); // radius
                handler(wrapper -> wrapper.user().get(ChunkTracker.class).setRadius(wrapper.get(Types.VAR_INT, 0)));
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SYNC_WORLD_CLOCKS, ClientboundPackets26_4.SET_TIME, wrapper -> {
            final WorldClockStorage.ClockState state = wrapper.user().get(WorldClockStorage.class).readUpdate(wrapper);
            if (state == null) {
                wrapper.cancel();
                return;
            }
            PacketFactory.writeJavaTime(wrapper, state.time(), !state.paused()
                && wrapper.user().get(GameRulesStorage.class).<Boolean>getGameRule("doDayLightCycle"));
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SET_TIME, ClientboundPackets26_4.SET_TIME, wrapper -> {
            final long bedrockTime = wrapper.read(BedrockTypes.VAR_INT); // time
            PacketFactory.writeJavaTime(wrapper, bedrockTime);
        });

        protocol.registerServerbound(ServerboundPackets26_3.SIGN_UPDATE, ServerboundBedrockPackets.BLOCK_ENTITY_DATA, wrapper -> {
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            final BlockStateRewriter blockStateRewriter = wrapper.user().get(BlockStateRewriter.class);
            final BlockPosition position = wrapper.read(Types.BLOCK_POSITION1_14); // position
            final List<String> lines = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                lines.add(wrapper.read(Types.STRING)); // line
            }
            final boolean front = wrapper.read(Types.VAR_INT) == 1; // front

            final String tag = blockStateRewriter.tag(chunkTracker.getBlockState(position));
            final BedrockBlockEntity signBlockEntity = (CustomBlockTags.HANGING_SIGN.equals(tag) || CustomBlockTags.SIGN.equals(tag)) ? chunkTracker.getBlockEntity(position) : null;
            final CompoundTag signTag = signBlockEntity != null ? signBlockEntity.tag() : new CompoundTag();
            SignBlockEntityRewriter.upgradeData(signTag);
            SignBlockEntityRewriter.sanitizeData(signTag);
            if (CustomBlockTags.SIGN.equals(tag)) {
                signTag.putString("id", "Sign");
            } else if (CustomBlockTags.HANGING_SIGN.equals(tag)) {
                signTag.putString("id", "HangingSign");
            }
            signTag.putInt("x", position.x());
            signTag.putInt("y", position.y());
            signTag.putInt("z", position.z());

            while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) { // Remove trailing empty lines
                lines.remove(lines.size() - 1);
            }
            final String text = lines.stream().reduce((a, b) -> a + '\n' + b).orElse("");
            signTag.getCompoundTag(front ? "FrontText" : "BackText").putString("Text", text);

            wrapper.write(BedrockTypes.BLOCK_POSITION, position); // position
            wrapper.write(BedrockTypes.NETWORK_TAG, signTag.copy()); // block entity tag
        });
    }

    // A host can keep mining the same position after PredictDestroyBlock.
    // End that action only once the host confirms air, before a replacement
    // can inherit the old break. A newer mining action invalidates the wait.
    private static void finishConfirmedBreak(final UserConnection user, final BlockPosition position) {
        if (user.get(BlockPlacementPredictionTracker.class).consumeBreakEnd(position, System.nanoTime())) {
            final ClientPlayerEntity player = user.get(EntityTracker.class).getClientPlayer();
            player.addAuthInputBlockAction(new ClientPlayerEntity.AuthInputBlockAction(PlayerActionType.AbortDestroyBlock, position, 0));
        }
    }

    private static void scheduleSpongeRefresh(final ChunkTracker chunkTracker, final BlockStateRewriter blockStateRewriter,
                                              final BlockPosition position, final int layer,
                                              final int previousBlockState, final int blockState) {
        if (layer == 0 && !isSponge(blockStateRewriter, previousBlockState) && isSponge(blockStateRewriter, blockState)) {
            // Native Bedrock predicts absorption locally, so fetch the host's resulting sections.
            chunkTracker.requestSubChunkRefreshAround(position, SPONGE_REFRESH_RADIUS);
        }
    }

    private static boolean isSponge(final BlockStateRewriter blockStateRewriter, final int blockState) {
        final BlockState state = blockStateRewriter.blockState(blockState);
        return state != null && (state.identifier().equals("sponge") || state.identifier().equals("wet_sponge"));
    }

    static long packSectionPosition(final BlockPosition section) {
        return (section.x() & 0x3FFFFFL) << 42 | (section.z() & 0x3FFFFFL) << 20 | (section.y() & 0xFFFFFL);
    }

    private WorldPackets() {
    }

}
