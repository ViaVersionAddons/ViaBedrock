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

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.ChunkPosition;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity;
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntityImpl;
import com.viaversion.viaversion.api.minecraft.chunks.*;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Type;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.chunk.ChunkType26_4;
import com.viaversion.viaversion.libs.fastutil.ints.IntObjectImmutablePair;
import com.viaversion.viaversion.libs.fastutil.ints.IntObjectPair;
import com.viaversion.viaversion.libs.fastutil.ints.IntSet;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.longs.Long2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.longs.LongOpenHashSet;
import com.viaversion.viaversion.libs.fastutil.longs.LongSet;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import com.viaversion.viaversion.util.CompactArrayUtil;
import com.viaversion.viaversion.util.MathUtil;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.chunk.BedrockChunk;
import net.raphimc.viabedrock.api.chunk.BlockEntityWithBlockState;
import net.raphimc.viabedrock.api.chunk.datapalette.BedrockBlockArray;
import net.raphimc.viabedrock.api.chunk.datapalette.BedrockDataPalette;
import net.raphimc.viabedrock.api.chunk.light.ChunkLight;
import net.raphimc.viabedrock.api.chunk.light.LightEngine;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSection;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSectionImpl;
import net.raphimc.viabedrock.api.model.BedrockBlockState;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.Dimension;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.HeightmapType;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.data.generated.java.RegistryKeys;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.rewriter.BlockEntityRewriter;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.blockentity.ChestBlockEntityRewriter;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage.CustomBlockModel;
import net.raphimc.viabedrock.protocol.util.BoundedDiagnosticLimiter;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.logging.Level;

// TODO: Feature: Block connections
// TODO: Feature: Incremental light updates instead of whole section recomputations
public class ChunkTracker extends StoredObject {

    private static final int MAX_INVALID_LAYER_WARNING_PAIRS = 8;
    private static final int MAX_SUB_CHUNK_REQUEST_OFFSETS_PER_PACKET = 256;
    private static final long SUB_CHUNK_REQUEST_BUDGET_NANOS = 2_500_000L;

    private final Dimension dimension;
    private final int minY;
    private final int worldHeight;
    private final boolean skyLight;
    private final Type<Chunk> chunkType;
    private final CustomBlockDisplays customBlockDisplays;
    private final Map<Integer, Optional<CustomBlockModel>> resourcePackBlockModels = new HashMap<>();

    private final Long2ObjectMap<BedrockChunk> chunks = new Long2ObjectOpenHashMap<>();
    private final Set<Long> dirtyChunks = new LinkedHashSet<>();

    private final Long2ObjectMap<byte[][]> lightStateCache = new Long2ObjectOpenHashMap<>(); // chunk key -> packed light values per section
    private final Long2ObjectMap<ChunkLight> chunkLight = new Long2ObjectOpenHashMap<>(); // Only chunks sent to the client have cached light
    private final LongSet lightDirtyChunks = new LongOpenHashSet();
    private final LongSet pendingLightComputations = new LongOpenHashSet();
    private final Map<Long, Long> lightVersions = new HashMap<>();

    private static final int LIGHT_WORKERS = Math.min(2, Runtime.getRuntime().availableProcessors());
    private static final Semaphore LIGHT_SLOTS = new Semaphore(LIGHT_WORKERS);
    private static final ExecutorService LIGHT_EXECUTOR = Executors.newFixedThreadPool(LIGHT_WORKERS, target -> {
        final Thread thread = new Thread(target, "ViaBedrock Light Worker");
        thread.setDaemon(true);
        return thread;
    });

    private final PriorityQueue<SubChunkPosition> subChunkRequests = new PriorityQueue<>(this::compareSubChunkRequests);
    private final Set<SubChunkPosition> queuedSubChunkRequests = new HashSet<>();
    private final Set<SubChunkPosition> pendingSubChunks = new HashSet<>();
    private final Set<SubChunkPosition> refreshSubChunks = new HashSet<>();
    private final BoundedDiagnosticLimiter invalidLayerWarningLimiter = new BoundedDiagnosticLimiter(MAX_INVALID_LAYER_WARNING_PAIRS);

    private long nextFloorRefreshTick;
    private int centerX = 0;
    private int centerZ = 0;
    private int radius;

    public ChunkTracker(final UserConnection user, final Dimension dimension) {
        super(user);
        this.dimension = dimension;

        final GameSessionStorage gameSession = user.get(GameSessionStorage.class);
        final CompoundTag registries = gameSession.getJavaRegistries();
        final String dimensionKey = this.dimension.getKey();
        final CompoundTag dimensionRegistry = registries.getCompoundTag(RegistryKeys.DIMENSION_TYPE);
        final CompoundTag biomeRegistry = registries.getCompoundTag(RegistryKeys.WORLDGEN_BIOME);
        final CompoundTag dimensionTag = dimensionRegistry.getCompoundTag(dimensionKey);
        this.minY = dimensionTag.getNumberTag("min_y").asInt();
        this.customBlockDisplays = new CustomBlockDisplays(user, new CustomBlockLight(this.chunkLight, this.minY));
        this.worldHeight = dimensionTag.getNumberTag("height").asInt();
        this.skyLight = dimensionTag.getNumberTag("has_skylight") != null && dimensionTag.getNumberTag("has_skylight").asByte() != 0;
        this.chunkType = new ChunkType26_4(this.worldHeight >> 4, MathUtil.ceilLog2(BedrockProtocol.MAPPINGS.getJavaBlockStates().size()), MathUtil.ceilLog2(biomeRegistry.size()));

        final ChunkTracker oldChunkTracker = user.get(ChunkTracker.class);
        this.radius = oldChunkTracker != null ? oldChunkTracker.radius : user.get(ClientSettingsStorage.class).viewDistance();
    }

    public void setCenter(final int x, final int z) {
        if (this.centerX != x || this.centerZ != z) {
            this.centerX = x;
            this.centerZ = z;
            // Queue priorities depend on the center, so rebuild the heap after it moves.
            final List<SubChunkPosition> requests = new ArrayList<>(this.subChunkRequests);
            this.subChunkRequests.clear();
            this.subChunkRequests.addAll(requests);
        }
        this.removeOutOfLoadDistanceChunks();
    }

    public void setRadius(final int radius) {
        this.radius = radius;
        this.removeOutOfLoadDistanceChunks();
    }

    public BedrockChunk createChunk(final int chunkX, final int chunkZ, final int nonNullSectionCount) {
        if (!this.isInLoadDistance(chunkX, chunkZ)) {
            return null;
        }
        if (!this.isInRenderDistance(chunkX, chunkZ)) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received chunk outside of render distance, but within load distance: " + chunkX + ", " + chunkZ);
            final EntityTracker entityTracker = this.user().get(EntityTracker.class);
            final PacketWrapper setChunkCacheCenter = PacketWrapper.create(ClientboundPackets26_4.SET_CHUNK_CACHE_CENTER, this.user());
            setChunkCacheCenter.write(Types.VAR_INT, (int) Math.floor(entityTracker.getClientPlayer().position().x()) >> 4); // chunk x
            setChunkCacheCenter.write(Types.VAR_INT, (int) Math.floor(entityTracker.getClientPlayer().position().z()) >> 4); // chunk z
            setChunkCacheCenter.send(BedrockProtocol.class);
        }

        final BedrockChunk chunk = new BedrockChunk(chunkX, chunkZ, new BedrockChunkSection[this.worldHeight >> 4]);
        for (int i = 0; i < nonNullSectionCount && i < chunk.getSections().length; i++) {
            chunk.getSections()[i] = new BedrockChunkSectionImpl();
        }
        for (int i = 0; i < chunk.getSections().length; i++) {
            if (chunk.getSections()[i] == null) {
                chunk.getSections()[i] = new BedrockChunkSectionImpl(true);
            }
        }
        this.chunks.put(ChunkPosition.chunkKey(chunk.getX(), chunk.getZ()), chunk);

        return chunk;
    }

    public void unloadChunk(final ChunkPosition chunkPos) {
        final long chunkKey = chunkPos.chunkKey();
        this.customBlockDisplays.replaceChunk(chunkKey, Map.of());
        this.chunks.remove(chunkKey);
        this.dirtyChunks.remove(chunkKey);
        this.lightStateCache.remove(chunkKey);
        this.chunkLight.remove(chunkKey);
        this.customBlockDisplays.refreshNeighbors(chunkPos.chunkX(), chunkPos.chunkZ());
        this.lightDirtyChunks.remove(chunkKey);
        this.lightVersions.remove(chunkKey);
        this.invalidateNearbyLight(chunkPos.chunkX(), chunkPos.chunkZ());
        this.subChunkRequests.removeIf(position -> {
            if (position.chunkX != chunkPos.chunkX() || position.chunkZ != chunkPos.chunkZ()) {
                return false;
            }
            this.queuedSubChunkRequests.remove(position);
            return true;
        });
        this.pendingSubChunks.removeIf(position -> position.chunkX == chunkPos.chunkX() && position.chunkZ == chunkPos.chunkZ());
        this.refreshSubChunks.removeIf(position -> position.chunkX == chunkPos.chunkX() && position.chunkZ == chunkPos.chunkZ());
        this.user().get(EntityTracker.class).itemFrames().unload(chunkPos);

        final PacketWrapper unloadChunk = PacketWrapper.create(ClientboundPackets26_4.FORGET_LEVEL_CHUNK, this.user());
        unloadChunk.write(Types.CHUNK_POSITION, chunkPos); // chunk position
        unloadChunk.send(BedrockProtocol.class);
    }

    public BedrockChunk getChunk(final int chunkX, final int chunkZ) {
        if (!this.isInLoadDistance(chunkX, chunkZ)) {
            return null;
        }
        return this.chunks.get(ChunkPosition.chunkKey(chunkX, chunkZ));
    }

    public BedrockChunkSection getChunkSection(final int chunkX, final int subChunkY, final int chunkZ) {
        final BedrockChunk chunk = this.getChunk(chunkX, chunkZ);
        if (chunk == null) {
            return null;
        }

        final int sectionIndex = subChunkY + Math.abs(this.minY >> 4);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
            return null;
        }

        return chunk.getSections()[sectionIndex];
    }

    public BedrockChunkSection getChunkSection(final BlockPosition blockPosition) {
        return this.getChunkSection(blockPosition.x() >> 4, blockPosition.y() >> 4, blockPosition.z() >> 4);
    }

    public int getBlockState(final BlockPosition blockPosition) {
        return this.getBlockState(0, blockPosition);
    }

    public int getBlockState(final int layer, final BlockPosition blockPosition) {
        final BedrockChunkSection chunkSection = this.getChunkSection(blockPosition);
        if (chunkSection == null) {
            return this.bedrockAirId();
        }
        if (chunkSection.palettesCount(PaletteType.BLOCKS) <= layer) {
            return this.bedrockAirId();
        }
        return chunkSection.palettes(PaletteType.BLOCKS).get(layer).idAt(blockPosition.x() & 15, blockPosition.y() & 15, blockPosition.z() & 15);
    }

    public int getJavaBlockState(final BlockPosition blockPosition) {
        final BedrockChunkSection chunkSection = this.getChunkSection(blockPosition);
        if (!hasBlockPalette(chunkSection)) {
            return ProtocolConstants.JAVA_AIR_ID;
        }

        final int sectionX = blockPosition.x() & 15;
        final int sectionY = blockPosition.y() & 15;
        final int sectionZ = blockPosition.z() & 15;

        final int javaState = this.getJavaBlockState(chunkSection, sectionX, sectionY, sectionZ);
        final CustomBlockModel display = this.customBlockModel(blockPosition);
        if (display != null) {
            return display.carrier();
        }
        final int visible = visibleLayerBlockState(this.getBlockState(0, blockPosition),
            this.getBlockState(1, blockPosition), this.bedrockAirId());
        final BlockStateRewriter rewriter = this.user().get(BlockStateRewriter.class);
        // Prediction resyncs and unchanged block updates bypass block entity translation.
        // The palette only has a single chest, so resolve the pair for every position lookup.
        final String tag = rewriter.tag(visible);
        if (CustomBlockTags.CHEST.equals(tag) || CustomBlockTags.TRAPPED_CHEST.equals(tag)) {
            return ChestBlockEntityRewriter.pairedState(javaState, this.getBlockEntity(blockPosition));
        }
        final int doorOffset = rewriter.doorNeighborOffset(visible);
        return doorOffset != 0 ? this.connectDoor(rewriter, blockPosition, visible, doorOffset, javaState)
            : this.connectPlant(blockPosition, rewriter.verticalPlant(visible), javaState);
    }

    private CustomBlockModel customBlockModel(final BlockPosition position) {
        final int stateId = visibleLayerBlockState(this.getBlockState(0, position), this.getBlockState(1, position), this.bedrockAirId());
        return this.customBlockModel(this.user().get(BlockStateRewriter.class), stateId);
    }

    private CustomBlockModel customBlockModel(final BlockStateRewriter rewriter, final int stateId) {
        if (rewriter.isGeyserBlockStateAlias(stateId)) {
            return null;
        }

        final ResourcePackStorage packs = this.user().get(ResourcePackStorage.class);
        if (packs == null || !packs.isLoadedOnJavaClient()) {
            return null;
        }
        final CustomBlockModel networkModel = packs.customBlockModel(stateId);
        if (networkModel != null) {
            return networkModel;
        }
        return this.resourcePackBlockModels.computeIfAbsent(stateId, id -> {
            final BlockState state = rewriter.blockState(id);
            if (state == null || state.namespacedIdentifier().startsWith("minecraft:")) {
                return Optional.empty();
            }
            final String identifier = state.namespacedIdentifier();
            if (!this.customBlockDisplays.canRender(identifier)) {
                return Optional.empty();
            }
            final Object terrain = packs.getConverterData().get("cb_terrain_" + identifier);
            if (terrain instanceof Integer stateIdForCube) {
                return Optional.of(new CustomBlockModel(identifier, "world", 1F, stateIdForCube, 0, false, true));
            }
            final int carrier = BedrockProtocol.MAPPINGS.getJavaBlockStates().getOrDefault(
                BlockState.fromString("minecraft:barrier[waterlogged=false]"), ProtocolConstants.JAVA_AIR_ID);
            return Optional.of(new CustomBlockModel(identifier, "world", 1F, carrier, 0, false, false));
        }).orElse(null);
    }

    public void updateCustomBlockDisplay(final BlockPosition position) {
        final CustomBlockModel model = this.customBlockModel(position);
        this.customBlockDisplays.update(position, model != null && !model.terrain() ? model : null);
    }

    private int connectPlant(final BlockPosition position, final BlockStateRewriter.VerticalPlant plant, final int tip) {
        if (plant == null) {
            return tip;
        }
        final BlockPosition next = new BlockPosition(position.x(), position.y() + plant.direction(), position.z());
        return this.plantAt(next) == plant ? plant.stem() : tip;
    }

    private BlockStateRewriter.VerticalPlant plantAt(final BlockPosition position) {
        final int visible = visibleLayerBlockState(this.getBlockState(0, position), this.getBlockState(1, position), this.bedrockAirId());
        return this.user().get(BlockStateRewriter.class).verticalPlant(visible);
    }

    private int connectDoor(final BlockStateRewriter rewriter, final BlockPosition position, final int id,
                            final int offset, final int javaState) {
        final BlockPosition neighbor = new BlockPosition(position.x(), position.y() + offset, position.z());
        if (neighbor.y() < this.minY || neighbor.y() >= this.minY + this.worldHeight) {
            return javaState;
        }
        return rewriter.pairedDoorJavaId(id, visibleLayerBlockState(this.getBlockState(0, neighbor),
            this.getBlockState(1, neighbor), this.bedrockAirId()), javaState);
    }

    public void collectDoorNeighbors(final Set<BlockPosition> neighbors, final BlockPosition position,
                                     final int previousState, final int currentState) {
        final BlockStateRewriter rewriter = this.user().get(BlockStateRewriter.class);
        for (int offset : new int[]{rewriter.doorNeighborOffset(previousState), rewriter.doorNeighborOffset(currentState)}) {
            if (offset == 0) {
                continue;
            }
            final BlockPosition neighbor = new BlockPosition(position.x(), position.y() + offset, position.z());
            if (neighbor.y() >= this.minY && neighbor.y() < this.minY + this.worldHeight
                && rewriter.doorNeighborOffset(this.getBlockState(neighbor)) == -offset
                && !this.user().get(BlockPlacementPredictionTracker.class).isPendingBreaking(neighbor)) {
                neighbors.add(neighbor);
            }
        }
    }

    public void refreshPlantNeighbors(final BlockPosition changed) {
        this.refreshPlantNeighbor(changed, 1);
        this.refreshPlantNeighbor(changed, -1);
    }

    private void refreshPlantNeighbor(final BlockPosition changed, final int direction) {
        final BlockPosition neighbor = new BlockPosition(changed.x(), changed.y() - direction, changed.z());
        final BlockStateRewriter.VerticalPlant plant = this.plantAt(neighbor);
        if (plant != null && plant.direction() == direction && !this.user().get(BlockPlacementPredictionTracker.class).isPendingBreaking(neighbor)) {
            PacketFactory.sendJavaBlockUpdate(this.user(), neighbor, this.getJavaBlockState(neighbor));
        }
    }

    public static boolean hasBlockPalette(final BedrockChunkSection section) {
        return section != null && section.palettesCount(PaletteType.BLOCKS) > 0;
    }

    public int getJavaBlockState(final BedrockChunkSection section, final int sectionX, final int sectionY, final int sectionZ) {
        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);
        final List<DataPalette> blockPalettes = section.palettes(PaletteType.BLOCKS);

        final int blockState0 = blockPalettes.get(0).idAt(sectionX, sectionY, sectionZ);
        final int blockState1 = blockPalettes.size() > 1
            ? blockPalettes.get(1).idAt(sectionX, sectionY, sectionZ)
            : this.bedrockAirId();
        final int visibleBlockState = visibleLayerBlockState(blockState0, blockState1, this.bedrockAirId());
        int remappedBlockState = blockStateRewriter.javaId(visibleBlockState);
        if (remappedBlockState == -1) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing block state: " + visibleBlockState);
            remappedBlockState = ProtocolConstants.JAVA_AIR_ID;
        }

        if (blockState0 != this.bedrockAirId() && blockState1 != this.bedrockAirId()) {
            if (CustomBlockTags.WATER.equals(blockStateRewriter.tag(blockState1))) { // Waterlogging
                final int waterloggedBlockState = blockStateRewriter.waterlog(remappedBlockState);
                if (waterloggedBlockState != -1) {
                    remappedBlockState = waterloggedBlockState;
                } else {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing waterlogged block state: " + blockState0);
                }
            } else {
                this.warnInvalidLayerBlockState(blockState0, blockState1);
            }
        }

        return remappedBlockState;
    }

    public BedrockBlockEntity getBlockEntity(final BlockPosition blockPosition) {
        final BedrockChunk chunk = this.getChunk(blockPosition.x() >> 4, blockPosition.z() >> 4);
        if (chunk == null) {
            return null;
        }
        return chunk.getBlockEntityAt(blockPosition);
    }

    public void addBlockEntity(final BedrockBlockEntity bedrockBlockEntity) {
        final BedrockChunk chunk = this.getChunk(bedrockBlockEntity.position().x() >> 4, bedrockBlockEntity.position().z() >> 4);
        if (chunk == null) {
            return;
        }

        chunk.removeBlockEntityAt(bedrockBlockEntity.position());
        chunk.blockEntities().add(bedrockBlockEntity);
    }

    public boolean isChunkLoaded(final ChunkPosition chunkPos) {
        if (!this.isInLoadDistance(chunkPos.chunkX(), chunkPos.chunkZ())) {
            return false;
        }
        return this.chunks.containsKey(chunkPos.chunkKey());
    }

    public boolean isInUnloadedChunkSection(final Position3f playerPosition) {
        final ChunkPosition chunkPos = new ChunkPosition((int) Math.floor(playerPosition.x()) >> 4, (int) Math.floor(playerPosition.z()) >> 4);
        // The header and even the feet section can arrive well before Java has collision data.
        // Initial light is stored only after LEVEL_CHUNK_WITH_LIGHT is sent and removed on unload.
        // A queued refresh leaves the previous collision data available until it is replaced.
        return !this.isChunkLoaded(chunkPos) || !this.chunkLight.containsKey(chunkPos.chunkKey());
    }

    public boolean isInLoadDistance(final int chunkX, final int chunkZ) {
        if (!this.isInRenderDistance(chunkX, chunkZ)) { // Bedrock accepts chunks outside the chunk render range and uses the player position as a center to determine if a chunk is allowed to be loaded
            final EntityTracker entityTracker = this.user().get(EntityTracker.class);
            if (entityTracker == null) {
                return false;
            }
            final int centerX = (int) Math.floor(entityTracker.getClientPlayer().position().x()) >> 4;
            final int centerZ = (int) Math.floor(entityTracker.getClientPlayer().position().z()) >> 4;
            return Math.abs(chunkX - centerX) <= this.radius && Math.abs(chunkZ - centerZ) <= this.radius;
        }

        return true;
    }

    public boolean isInRenderDistance(final int chunkX, final int chunkZ) {
        return Math.abs(chunkX - this.centerX) <= this.radius && Math.abs(chunkZ - this.centerZ) <= this.radius;
    }

    public void removeOutOfLoadDistanceChunks() {
        final Set<ChunkPosition> chunksToRemove = new HashSet<>();
        for (long chunkKey : this.chunks.keySet()) {
            final ChunkPosition chunkPos = new ChunkPosition(chunkKey);
            if (this.isInLoadDistance(chunkPos.chunkX(), chunkPos.chunkZ())) {
                continue;
            }

            chunksToRemove.add(chunkPos);
        }
        for (ChunkPosition chunkPos : chunksToRemove) {
            this.unloadChunk(chunkPos);
        }
    }

    public void requestSubChunks(final int chunkX, final int chunkZ, final int from, final int to) {
        for (int i = from; i < to; i++) {
            this.requestSubChunk(chunkX, i, chunkZ);
        }
    }

    public void requestSubChunk(final int chunkX, final int subChunkY, final int chunkZ) {
        if (!this.isInLoadDistance(chunkX, chunkZ)) {
            return;
        }
        final SubChunkPosition position = new SubChunkPosition(chunkX, subChunkY, chunkZ);
        if (this.queuedSubChunkRequests.add(position)) {
            this.subChunkRequests.add(position);
        }
    }

    public void refreshMissingFloor(final BlockPosition support, final long tick) {
        if (tick < this.nextFloorRefreshTick) {
            return;
        }
        final BedrockChunk chunk = this.getChunk(support.x() >> 4, support.z() >> 4);
        if (chunk == null || !chunk.isRequestSubChunks() || !this.chunkLight.containsKey(ChunkPosition.chunkKey(chunk.getX(), chunk.getZ()))) {
            return;
        }
        // A missing floor can generate a correction every few ticks. Request only the affected
        // section and keep its existing collision data until the host supplies the replacement.
        this.requestSubChunkRefreshAround(support, 0);
        this.nextFloorRefreshTick = tick + 20;
    }

    public void requestSubChunkRefreshAround(final BlockPosition position, final int radius) {
        final int minSectionX = (position.x() - radius) >> 4;
        final int maxSectionX = (position.x() + radius) >> 4;
        final int minSectionY = (position.y() - radius) >> 4;
        final int maxSectionY = (position.y() + radius) >> 4;
        final int minSectionZ = (position.z() - radius) >> 4;
        final int maxSectionZ = (position.z() + radius) >> 4;

        for (int chunkX = minSectionX; chunkX <= maxSectionX; chunkX++) {
            for (int subChunkY = minSectionY; subChunkY <= maxSectionY; subChunkY++) {
                for (int chunkZ = minSectionZ; chunkZ <= maxSectionZ; chunkZ++) {
                    if (this.getChunkSection(chunkX, subChunkY, chunkZ) == null) {
                        continue;
                    }
                    final SubChunkPosition refresh = new SubChunkPosition(chunkX, subChunkY, chunkZ);
                    this.refreshSubChunks.add(refresh);
                    if (!this.pendingSubChunks.contains(refresh)) {
                        this.requestSubChunk(chunkX, subChunkY, chunkZ);
                    }
                }
            }
        }
    }

    public boolean mergeSubChunk(final int chunkX, final int subChunkY, final int chunkZ, final BedrockChunkSection other, final List<BedrockBlockEntity> blockEntities) {
        if (!this.isInLoadDistance(chunkX, chunkZ)) {
            return false;
        }

        final SubChunkPosition position = new SubChunkPosition(chunkX, subChunkY, chunkZ);
        if (!this.pendingSubChunks.contains(position)) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received sub chunk that was not requested: " + position);
            return false;
        }
        this.pendingSubChunks.remove(position);

        final BedrockChunk chunk = this.getChunk(chunkX, chunkZ);
        if (chunk == null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received sub chunk for unloaded chunk: " + position);
            return false;
        }

        final int sectionIndex = subChunkY + Math.abs(this.minY >> 4);
        final boolean refresh = this.refreshSubChunks.remove(position);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
            return false;
        }
        final BedrockChunkSection section = chunk.getSections()[sectionIndex];
        // A repeated level chunk may already have supplied this section. Late
        // requests must not merge it twice or undo newer block updates.
        if (!refresh && !section.hasPendingBlockUpdates()) {
            return false;
        }
        this.invalidateLightStates(chunkX, subChunkY, chunkZ);
        if (refresh) {
            final BedrockChunkSection replacement = this.handleBlockPalette(other);
            replacement.applyPendingBlockUpdates(this.bedrockAirId());
            chunk.getSections()[sectionIndex] = replacement;
            chunk.blockEntities().removeIf(blockEntity -> ((BedrockBlockEntity) blockEntity).position().y() >> 4 == subChunkY);
            chunk.blockEntities().addAll(blockEntities);
            this.sendChunkInNextTick(chunkX, chunkZ);
            return true;
        }

        section.mergeWith(this.handleBlockPalette(other));
        section.applyPendingBlockUpdates(this.bedrockAirId());
        blockEntities.forEach(blockEntity -> chunk.removeBlockEntityAt(blockEntity.position()));
        chunk.blockEntities().addAll(blockEntities);
        return true;
    }

    public IntObjectPair<BlockEntity> handleBlockChange(final BlockPosition blockPosition, final int layer, final int blockState) {
        final BedrockChunkSection section = this.getChunkSection(blockPosition);
        if (section == null) {
            return null;
        }

        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);
        final EntityTracker entityTracker = this.user().get(EntityTracker.class);
        final int sectionX = blockPosition.x() & 15;
        final int sectionY = blockPosition.y() & 15;
        final int sectionZ = blockPosition.z() & 15;

        if (section.hasPendingBlockUpdates()) {
            section.addPendingBlockUpdate(sectionX, sectionY, sectionZ, layer, blockState);
            return null;
        }

        while (section.palettesCount(PaletteType.BLOCKS) <= layer) {
            final BedrockDataPalette palette = new BedrockDataPalette();
            palette.addId(this.bedrockAirId());
            section.addPalette(PaletteType.BLOCKS, palette);
        }
        final DataPalette palette = section.palettes(PaletteType.BLOCKS).get(layer);
        final int prevBlockState = palette.idAt(sectionX, sectionY, sectionZ);
        final String prevTag = blockStateRewriter.tag(prevBlockState);
        palette.setIdAt(sectionX, sectionY, sectionZ, blockState);
        final String tag = blockStateRewriter.tag(blockState);

        if (layer == 0 && !Objects.equals(prevTag, tag)) {
            this.getChunk(blockPosition.x() >> 4, blockPosition.z() >> 4).removeBlockEntityAt(blockPosition);
            entityTracker.itemFrames().remove(blockPosition);
        }

        int remappedBlockState = this.getJavaBlockState(blockPosition);
        if (prevBlockState != blockState || CustomBlockTags.BED.equals(tag)) {
            this.invalidateLightStates(blockPosition.x() >> 4, blockPosition.y() >> 4, blockPosition.z() >> 4);
            final int chunkX = blockPosition.x() >> 4;
            final int chunkZ = blockPosition.z() >> 4;
            final long chunkKey = ChunkPosition.chunkKey(chunkX, chunkZ);
            if (this.chunkLight.containsKey(chunkKey)) {
                this.lightVersions.merge(chunkKey, 1L, Long::sum);
                this.lightDirtyChunks.add(chunkKey);
            }
            this.invalidateNearbyLight(chunkX, chunkZ, sectionX, sectionZ);

            if (layer == 0 && BlockEntityRewriter.isBlockEntity(tag)) {
                final BedrockBlockEntity bedrockBlockEntity = this.getBlockEntity(blockPosition);
                BlockEntity javaBlockEntity = null;
                if (bedrockBlockEntity != null) {
                    javaBlockEntity = BlockEntityRewriter.toJava(this.user(), blockState, bedrockBlockEntity);
                    if (javaBlockEntity instanceof BlockEntityWithBlockState blockEntityWithBlockState) {
                        remappedBlockState = blockEntityWithBlockState.blockState();
                    }
                } else if (BedrockProtocol.MAPPINGS.getJavaBlockEntities().containsKey(tag)) {
                    final int javaType = BedrockProtocol.MAPPINGS.getJavaBlockEntities().get(tag);
                    javaBlockEntity = new BlockEntityImpl(BlockEntity.pack(sectionX, sectionZ), (short) blockPosition.y(), javaType, new CompoundTag());
                }

                if (javaBlockEntity != null && javaBlockEntity.tag() != null) {
                    return new IntObjectImmutablePair<>(remappedBlockState, javaBlockEntity);
                }
            } else if (layer == 0 && CustomBlockTags.ITEM_FRAME.equals(tag)) {
                entityTracker.itemFrames().update(blockPosition, blockStateRewriter.blockState(blockState), this.getBlockEntity(blockPosition));
            }
        }

        return new IntObjectImmutablePair<>(remappedBlockState, null);
    }

    public BedrockChunkSection handleBlockPalette(final BedrockChunkSection section) {
        this.replaceLegacyBlocks(section);
        this.resolvePersistentIds(section);
        return section;
    }

    public void sendChunkInNextTick(final int chunkX, final int chunkZ) {
        final BedrockChunk chunk = this.getChunk(chunkX, chunkZ);
        if (chunk == null || !isChunkFullyLoaded(chunk)) {
            return;
        }
        this.dirtyChunks.add(ChunkPosition.chunkKey(chunkX, chunkZ));
    }

    public void sendChunk(final int chunkX, final int chunkZ) {
        final BedrockChunk chunk = this.getChunk(chunkX, chunkZ);
        if (chunk == null || !isChunkFullyLoaded(chunk)) {
            return;
        }

        final BlockPlacementPredictionTracker predictions = this.user().get(BlockPlacementPredictionTracker.class);
        final Set<BlockPosition> pendingBreaks = predictions.pendingBreaksInChunk(chunkX, chunkZ);
        final Map<BlockPosition, CustomBlockModel> blockModels = new HashMap<>();
        final Map<BlockPosition, BlockState> frames = new HashMap<>();
        final Chunk remappedChunk = this.remapChunk(chunk, blockModels, frames, pendingBreaks);
        final ChunkLight light = this.computeChunkLight(chunkX, chunkZ);

        final PacketWrapper levelChunkWithLight = PacketWrapper.create(ClientboundPackets26_4.LEVEL_CHUNK_WITH_LIGHT, this.user());
        levelChunkWithLight.write(this.chunkType, remappedChunk); // chunk
        this.writeLightData(levelChunkWithLight, buildFullLightPacketData(light));
        final long chunkKey = ChunkPosition.chunkKey(chunkX, chunkZ);
        this.customBlockDisplays.prepareChunk(chunkKey, blockModels);
        levelChunkWithLight.send(BedrockProtocol.class);
        this.user().get(EntityTracker.class).itemFrames().replaceChunk(chunk, frames);
        boolean confirmedBreak = false;
        for (BlockPosition position : pendingBreaks) {
            if (this.getBlockState(position) == this.bedrockAirId()) {
                confirmedBreak |= predictions.confirm(position, true);
            }
        }
        if (confirmedBreak) {
            PacketFactory.flushJavaBlockChangedAck(this.user());
        }
        this.chunkLight.put(chunkKey, light);
        this.customBlockDisplays.replaceChunk(chunkKey, blockModels);
        this.customBlockDisplays.refreshLight(chunkX, chunkZ);
        this.lightVersions.merge(chunkKey, 1L, Long::sum);
        // Initial lighting uses this chunk alone. Refresh its borders with any loaded neighbors.
        this.lightDirtyChunks.add(chunkKey);
        this.invalidateNearbyLight(chunkX, chunkZ);
    }

    private static LightPacketData buildFullLightPacketData(final ChunkLight light) {
        final int maskSize = light.skyLightLength();
        final BitSet skyLightMask = new BitSet(maskSize);
        final BitSet blockLightMask = new BitSet(maskSize);
        final BitSet emptySkyLightMask = new BitSet(maskSize);
        final BitSet emptyBlockLightMask = new BitSet(maskSize);
        final List<byte[]> skyLightArrays = new ArrayList<>();
        final List<byte[]> blockLightArrays = new ArrayList<>();
        for (int i = 0; i < maskSize; i++) {
            final byte[] skyLight = light.skyLight(i);
            final byte[] blockLight = light.blockLight(i);
            if (skyLight != null) {
                skyLightMask.set(i);
                skyLightArrays.add(skyLight);
            } else {
                emptySkyLightMask.set(i);
            }
            if (blockLight != null) {
                blockLightMask.set(i);
                blockLightArrays.add(blockLight);
            } else {
                emptyBlockLightMask.set(i);
            }
        }
        return new LightPacketData(skyLightMask, blockLightMask, emptySkyLightMask, emptyBlockLightMask, skyLightArrays, blockLightArrays);
    }

    private static LightPacketData buildDiffLightPacketData(final ChunkLight light, final ChunkLight previousLight) {
        final int maskSize = light.skyLightLength();
        final BitSet skyLightMask = new BitSet(maskSize);
        final BitSet blockLightMask = new BitSet(maskSize);
        final BitSet emptySkyLightMask = new BitSet(maskSize);
        final BitSet emptyBlockLightMask = new BitSet(maskSize);
        final List<byte[]> skyLightArrays = new ArrayList<>();
        final List<byte[]> blockLightArrays = new ArrayList<>();
        for (int i = 0; i < maskSize; i++) {
            final byte[] skyLight = light.skyLight(i);
            final byte[] blockLight = light.blockLight(i);
            if (!Arrays.equals(skyLight, previousLight.skyLight(i))) {
                if (skyLight != null) {
                    skyLightMask.set(i);
                    skyLightArrays.add(skyLight);
                } else {
                    emptySkyLightMask.set(i);
                }
            }
            if (!Arrays.equals(blockLight, previousLight.blockLight(i))) {
                if (blockLight != null) {
                    blockLightMask.set(i);
                    blockLightArrays.add(blockLight);
                } else {
                    emptyBlockLightMask.set(i);
                }
            }
        }
        return new LightPacketData(skyLightMask, blockLightMask, emptySkyLightMask, emptyBlockLightMask, skyLightArrays, blockLightArrays);
    }

    /**
     * Writes sky and block light masks and arrays in the format shared by
     * LEVEL_CHUNK_WITH_LIGHT and LIGHT_UPDATE.
     */
    private void writeLightData(final PacketWrapper wrapper, final LightPacketData lightData) {
        wrapper.write(Types.BIT_SET, lightData.skyLightMask()); // sky light mask
        wrapper.write(Types.BIT_SET, lightData.blockLightMask()); // block light mask
        wrapper.write(Types.BIT_SET, lightData.emptySkyLightMask()); // empty sky light mask
        wrapper.write(Types.BIT_SET, lightData.emptyBlockLightMask()); // empty block light mask
        wrapper.write(Types.VAR_INT, lightData.skyLightArrays().size()); // sky light length
        for (byte[] skyLight : lightData.skyLightArrays()) {
            wrapper.write(Types.BYTE_ARRAY_PRIMITIVE, skyLight); // sky light
        }
        wrapper.write(Types.VAR_INT, lightData.blockLightArrays().size()); // block light length
        for (byte[] blockLight : lightData.blockLightArrays()) {
            wrapper.write(Types.BYTE_ARRAY_PRIMITIVE, blockLight); // block light
        }
    }

    private void invalidateNearbyLight(final int chunkX, final int chunkZ) {
        this.invalidateNearbyLight(chunkX, chunkZ, -1, -1);
    }

    // Only vertical sky light can travel without attenuation. Every horizontal step
    // costs at least one level, so a change cannot reach a chunk 15 steps away.
    public static boolean lightCanReachChunk(final int x, final int z, final int dx, final int dz) {
        final int distanceX = dx < 0 ? x + 1 : dx > 0 ? 16 - x : 0;
        final int distanceZ = dz < 0 ? z + 1 : dz > 0 ? 16 - z : 0;
        return distanceX + distanceZ < 15;
    }

    private void invalidateNearbyLight(final int chunkX, final int chunkZ, final int x, final int z) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                if (x >= 0 && !lightCanReachChunk(x, z, dx, dz)) {
                    continue;
                }
                final long neighborKey = ChunkPosition.chunkKey(chunkX + dx, chunkZ + dz);
                if (!this.chunkLight.containsKey(neighborKey)) {
                    continue;
                }
                this.lightVersions.merge(neighborKey, 1L, Long::sum);
                this.lightDirtyChunks.add(neighborKey);
            }
        }
    }

    private static boolean isChunkFullyLoaded(final BedrockChunk chunk) {
        // Sections requested from Bedrock keep pending updates until their subchunk response arrives.
        for (final BedrockChunkSection section : chunk.getSections()) {
            if (section.hasPendingBlockUpdates()) {
                return false;
            }
        }
        return true;
    }

    private ChunkLight computeChunkLight(final int chunkX, final int chunkZ) {
        final byte[][] states = this.snapshotChunkStates(this.chunks.get(ChunkPosition.chunkKey(chunkX, chunkZ)));
        return LightEngine.computeIsolatedLight(states, this.worldHeight >> 4, this.skyLight);
    }

    /**
     * Copies the section references on the event loop. Each built section array is immutable, so
     * workers can read this snapshot while later subchunk merges replace cached sections.
     */
    private byte[][][] snapshotRegionStates(final int chunkX, final int chunkZ) {
        final byte[][][] regionStates = new byte[9][][];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                final BedrockChunk neighbor = this.chunks.get(ChunkPosition.chunkKey(chunkX + dx, chunkZ + dz));
                if (neighbor == null) {
                    continue;
                }

                final int chunkIndex = (dz + 1) * 3 + (dx + 1);
                regionStates[chunkIndex] = this.snapshotChunkStates(neighbor);
            }
        }
        return regionStates;
    }

    private byte[][] snapshotChunkStates(final BedrockChunk chunk) {
        final long key = ChunkPosition.chunkKey(chunk.getX(), chunk.getZ());
        final byte[][] states = this.lightStateCache.computeIfAbsent(key, ignored -> new byte[this.worldHeight >> 4][]);
        for (int sectionIndex = 0; sectionIndex < states.length; sectionIndex++) {
            if (states[sectionIndex] == null) {
                states[sectionIndex] = this.buildLightStates(chunk.getSections()[sectionIndex]);
            }
        }
        return states.clone();
    }

    private void submitLightUpdate(final long chunkKey) {
        final ChunkPosition position = new ChunkPosition(chunkKey);
        final BedrockChunk chunk = this.chunks.get(chunkKey);
        final long version = this.lightVersions.getOrDefault(chunkKey, 0L);
        final byte[][][] regionStates = this.snapshotRegionStates(position.chunkX(), position.chunkZ());
        this.pendingLightComputations.add(chunkKey);
        LIGHT_EXECUTOR.execute(() -> {
            ChunkLight light = null;
            Throwable failure = null;
            try {
                light = LightEngine.computeCenterLight(regionStates, this.worldHeight >> 4, this.skyLight);
            } catch (final Throwable e) {
                failure = e;
            } finally {
                LIGHT_SLOTS.release();
            }

            final ChunkLight result = light;
            final Throwable error = failure;
            this.user().getChannel().eventLoop().execute(() -> {
                this.pendingLightComputations.remove(chunkKey);
                if (!this.user().getChannel().isActive() || !this.isCurrentDimension()) {
                    return;
                }
                if (error != null) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Could not update chunk light", error);
                    return;
                }
                if (this.chunks.get(chunkKey) != chunk || !this.chunkLight.containsKey(chunkKey)) {
                    return;
                }
                if (this.lightVersions.getOrDefault(chunkKey, 0L) != version) {
                    this.lightDirtyChunks.add(chunkKey);
                    return;
                }

                final ChunkLight previousLight = this.chunkLight.put(chunkKey, result);
                final LightPacketData lightData = buildDiffLightPacketData(result, previousLight);
                if (lightData.skyLightArrays().isEmpty() && lightData.blockLightArrays().isEmpty()
                    && lightData.emptySkyLightMask().isEmpty() && lightData.emptyBlockLightMask().isEmpty()) {
                    return;
                }

                final PacketWrapper lightUpdate = PacketWrapper.create(ClientboundPackets26_4.LIGHT_UPDATE, this.user());
                lightUpdate.write(Types.VAR_INT, position.chunkX());
                lightUpdate.write(Types.VAR_INT, position.chunkZ());
                this.writeLightData(lightUpdate, lightData);
                lightUpdate.send(BedrockProtocol.class);
                this.customBlockDisplays.refreshLight(position.chunkX(), position.chunkZ());
            });
        });
    }

    /**
     * Converts the Bedrock block states into packed emission and opacity, indexed with
     * {@code y * 256 | z * 16 | x}. A single entry represents a uniform section.
     */
    private byte[] buildLightStates(final BedrockChunkSection section) {
        final byte[] emission = BedrockProtocol.MAPPINGS.getJavaBlockLightEmission();
        final byte[] opacity = BedrockProtocol.MAPPINGS.getJavaBlockOpacity();
        final List<DataPalette> blockPalettes = section.palettes(PaletteType.BLOCKS);
        if (blockPalettes.isEmpty()) {
            return new byte[]{LightEngine.packLight(ProtocolConstants.JAVA_AIR_ID, emission, opacity)};
        }

        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);
        final DataPalette layer0 = blockPalettes.get(0);
        final byte[] entryLightStates = new byte[layer0.size()];
        boolean uniform = true;
        for (int i = 0; i < entryLightStates.length; i++) {
            entryLightStates[i] = LightEngine.packLight(blockStateRewriter.lightState(layer0.idByIndex(i)), emission, opacity);
            uniform &= entryLightStates[i] == entryLightStates[0];
        }
        if (entryLightStates.length == 1) {
            return entryLightStates;
        }

        if (uniform) {
            return new byte[]{entryLightStates[0]};
        }

        final byte[] states = new byte[ChunkSection.SIZE];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    states[(y << 8) | (z << 4) | x] = entryLightStates[layer0.paletteIndexAt(layer0.index(x, y, z))];
                }
            }
        }
        return states;
    }

    private void invalidateLightStates(final int chunkX, final int subChunkY, final int chunkZ) {
        final byte[][] chunkStates = this.lightStateCache.get(ChunkPosition.chunkKey(chunkX, chunkZ));
        if (chunkStates == null) {
            return;
        }

        final int sectionIndex = subChunkY + Math.abs(this.minY >> 4);
        if (sectionIndex >= 0 && sectionIndex < chunkStates.length) {
            chunkStates[sectionIndex] = null;
        }
    }

    public Dimension getDimension() {
        return this.dimension;
    }

    public int getMinY() {
        return this.minY;
    }

    public int getMaxY() {
        return this.worldHeight - Math.abs(this.minY);
    }

    public int getWorldHeight() {
        return this.worldHeight;
    }

    public int bedrockAirId() {
        return this.user().get(BlockStateRewriter.class).bedrockId(BedrockBlockState.AIR);
    }

    public boolean isEmpty() {
        boolean empty = true;
        empty &= this.chunks.isEmpty();
        empty &= this.subChunkRequests.isEmpty() && this.pendingSubChunks.isEmpty();
        return empty;
    }

    private boolean isCurrentDimension() {
        return this.user().get(ChunkTracker.class) == this;
    }

    public void tick() {
        // A dimension change can replace this tracker while its tick waits in the connection queue.
        if (!this.isCurrentDimension()) {
            return;
        }

        // Keep request preparation and Java chunk sends within the same per-tick time budget.
        final long deadline = System.nanoTime() + 15_000_000L;
        // Realms can send chunk headers before it confirms the initial spawn.
        if (!this.subChunkRequests.isEmpty()) {
            this.subChunkRequests.removeIf(s -> !this.isInLoadDistance(s.chunkX, s.chunkZ));
            this.queuedSubChunkRequests.removeIf(s -> !this.isInLoadDistance(s.chunkX, s.chunkZ));
            this.refreshSubChunks.removeIf(s -> !this.isInLoadDistance(s.chunkX, s.chunkZ));
            final long requestDeadline = Math.min(deadline, System.nanoTime() + SUB_CHUNK_REQUEST_BUDGET_NANOS);
            if (!this.subChunkRequests.isEmpty()) {
                final BlockPosition basePosition = new BlockPosition(this.centerX, 0, this.centerZ);
                while (!this.subChunkRequests.isEmpty() && System.nanoTime() < requestDeadline) {
                    final List<SubChunkPosition> requests = new ArrayList<>(Math.min(MAX_SUB_CHUNK_REQUEST_OFFSETS_PER_PACKET, this.subChunkRequests.size()));
                    do {
                        final SubChunkPosition position = this.subChunkRequests.remove();
                        this.queuedSubChunkRequests.remove(position);
                        requests.add(position);
                    } while (requests.size() < MAX_SUB_CHUNK_REQUEST_OFFSETS_PER_PACKET && !this.subChunkRequests.isEmpty() && System.nanoTime() < requestDeadline);
                    this.pendingSubChunks.addAll(requests);

                    final PacketWrapper subChunkRequest = PacketWrapper.create(ServerboundBedrockPackets.SUB_CHUNK_REQUEST, this.user());
                    subChunkRequest.write(BedrockTypes.VAR_INT, this.dimension.ordinal()); // dimension id
                    subChunkRequest.write(BedrockTypes.UNSIGNED_VAR_INT, requests.size()); // sub chunk offset count
                    for (SubChunkPosition position : requests) {
                        final BlockPosition offset = new BlockPosition(position.chunkX - basePosition.x(), position.subChunkY, position.chunkZ - basePosition.z());
                        subChunkRequest.write(BedrockTypes.SUB_CHUNK_OFFSET, offset); // offset
                    }
                    subChunkRequest.write(BedrockTypes.INT_LE, basePosition.x());
                    subChunkRequest.write(BedrockTypes.INT_LE, basePosition.y());
                    subChunkRequest.write(BedrockTypes.INT_LE, basePosition.z());
                    subChunkRequest.sendToServer(BedrockProtocol.class);
                }
            }
        }

        // Leave remaining chunk data queued when the tick budget is exhausted.
        // Send ready chunks outward from the current center, even when replies arrive out of order.
        final List<Long> readyChunks = new ArrayList<>(this.dirtyChunks);
        readyChunks.sort(Comparator.comparingLong(chunkKey -> {
            final ChunkPosition position = new ChunkPosition(chunkKey);
            return this.distanceToCenterSquared(position.chunkX(), position.chunkZ());
        }));
        for (long chunkKey : readyChunks) {
            if (System.nanoTime() >= deadline) {
                break;
            }
            this.dirtyChunks.remove(chunkKey);
            final ChunkPosition chunkPos = new ChunkPosition(chunkKey);
            this.sendChunk(chunkPos.chunkX(), chunkPos.chunkZ());
        }

        while (!this.lightDirtyChunks.isEmpty() && System.nanoTime() < deadline && LIGHT_SLOTS.tryAcquire()) {
            final long chunkKey = this.lightDirtyChunks.iterator().nextLong();
            this.lightDirtyChunks.remove(chunkKey);
            if (!this.chunkLight.containsKey(chunkKey) || this.pendingLightComputations.contains(chunkKey)) {
                LIGHT_SLOTS.release();
                continue;
            }
            try {
                this.submitLightUpdate(chunkKey);
            } catch (final RuntimeException e) {
                this.pendingLightComputations.remove(chunkKey);
                LIGHT_SLOTS.release();
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Could not submit chunk light update", e);
            }
        }
    }

    private long distanceToCenterSquared(final int chunkX, final int chunkZ) {
        final long dx = (long) chunkX - this.centerX;
        final long dz = (long) chunkZ - this.centerZ;
        return dx * dx + dz * dz;
    }

    private int compareSubChunkRequests(final SubChunkPosition first, final SubChunkPosition second) {
        int result = Long.compare(this.distanceToCenterSquared(first.chunkX, first.chunkZ), this.distanceToCenterSquared(second.chunkX, second.chunkZ));
        if (result != 0) {
            return result;
        }
        result = Integer.compare(first.chunkX, second.chunkX);
        if (result != 0) {
            return result;
        }
        result = Integer.compare(first.chunkZ, second.chunkZ);
        if (result != 0) {
            return result;
        }
        return Integer.compare(first.subChunkY, second.subChunkY);
    }

    static void countSectionBlocks(final ChunkSection section, final DataPalette palette, final IntSet fluids) {
        // Count palette indices after waterlogging and custom block substitutions. Only look
        // up fluid membership once per palette entry, including entries with duplicate IDs.
        final int[] counts = new int[palette.size()];
        if (counts.length == 1) {
            counts[0] = ChunkSection.SIZE;
        } else {
            for (int i = 0; i < ChunkSection.SIZE; i++) {
                counts[palette.paletteIndexAt(i)]++;
            }
        }
        int nonAir = 0;
        int fluid = 0;
        for (int i = 0; i < counts.length; i++) {
            final int state = palette.idByIndex(i);
            if (state != ProtocolConstants.JAVA_AIR_ID) {
                nonAir += counts[i];
            }
            if (fluids.contains(state)) {
                fluid += counts[i];
            }
        }
        section.setNonAirBlocksCount(nonAir);
        section.setFluidCount(fluid);
    }

    private Chunk remapChunk(final BedrockChunk chunk, final Map<BlockPosition, CustomBlockModel> blockModels,
                             final Map<BlockPosition, BlockState> frames, final Set<BlockPosition> pendingBreaks) {
        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);
        final int airId = this.bedrockAirId();

        final Chunk remappedChunk = new Chunk1_21_5(chunk.getX(), chunk.getZ(), new ChunkSection[chunk.getSections().length], new Heightmap[2], new ArrayList<>());

        final BedrockChunkSection[] bedrockSections = chunk.getSections();
        final ChunkSection[] remappedSections = remappedChunk.getSections();
        for (int idx = 0; idx < bedrockSections.length; idx++) {
            final BedrockChunkSection bedrockSection = bedrockSections[idx];
            final List<DataPalette> blockPalettes = bedrockSection.palettes(PaletteType.BLOCKS);
            final ChunkSection remappedSection = remappedSections[idx] = new ChunkSectionImpl(false);
            final DataPalette remappedBlockPalette = remappedSection.palette(PaletteType.BLOCKS);

            if (!blockPalettes.isEmpty()) {
                final DataPalette layer0 = blockPalettes.get(0);
                if (layer0.size() == 1) {
                    remappedBlockPalette.addId(layer0.idByIndex(0));
                } else {
                    transferPaletteData(layer0, remappedBlockPalette);
                }

                boolean hasBlockEntities = false;
                for (int i = 0; i < remappedBlockPalette.size(); i++) {
                    final String tag = blockStateRewriter.tag(remappedBlockPalette.idByIndex(i));
                    if (tag != null && (BlockEntityRewriter.isBlockEntity(tag) || tag.equals(CustomBlockTags.ITEM_FRAME))) {
                        hasBlockEntities = true;
                        break;
                    }
                }
                remappedBlockPalette.replaceIds(bedrockBlockState -> {
                    final int javaBlockState = blockStateRewriter.javaId(bedrockBlockState);
                    if (javaBlockState != -1) {
                        return javaBlockState;
                    } else {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing block state: " + bedrockBlockState);
                        return ProtocolConstants.JAVA_AIR_ID;
                    }
                });

                if (hasBlockEntities) {
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                // Java air and both frame types can share a remapped palette entry.
                                final int state = layer0.idAt(x, y, z);
                                final String tag = blockStateRewriter.tag(state);
                                if (tag != null) {
                                    if (BlockEntityRewriter.isBlockEntity(tag)) {
                                        final int absY = this.minY + (idx << 4) + y;
                                        final BlockPosition position = new BlockPosition((chunk.getX() << 4) + x, absY, (chunk.getZ() << 4) + z);
                                        final BedrockBlockEntity bedrockBlockEntity = chunk.getBlockEntityAt(position);
                                        if (bedrockBlockEntity != null) {
                                            final BlockEntity javaBlockEntity = BlockEntityRewriter.toJava(this.user(), state, bedrockBlockEntity);
                                            if (javaBlockEntity instanceof BlockEntityWithBlockState blockEntityWithBlockState) {
                                                remappedBlockPalette.setIdAt(x, y, z, blockEntityWithBlockState.blockState());
                                            }
                                            if (javaBlockEntity != null && javaBlockEntity.tag() != null) {
                                                remappedChunk.blockEntities().add(javaBlockEntity);
                                            }
                                        } else if (BedrockProtocol.MAPPINGS.getJavaBlockEntities().containsKey(tag)) {
                                            final int javaType = BedrockProtocol.MAPPINGS.getJavaBlockEntities().get(tag);
                                            final BlockEntity javaBlockEntity = new BlockEntityImpl(BlockEntity.pack(x, z), (short) absY, javaType, new CompoundTag());
                                            remappedChunk.blockEntities().add(javaBlockEntity);
                                        }
                                    } else if (tag.equals(CustomBlockTags.ITEM_FRAME)) {
                                        final BlockPosition position = new BlockPosition((chunk.getX() << 4) + x, this.minY + (idx << 4) + y, (chunk.getZ() << 4) + z);
                                        frames.put(position, blockStateRewriter.blockState(state));
                                    }
                                }
                            }
                        }
                    }
                }

                if (blockPalettes.size() > 1) {
                    final DataPalette layer1 = blockPalettes.get(1);
                    if (layer1.size() != 1 || layer1.idByIndex(0) != airId) {
                        for (int x = 0; x < 16; x++) {
                            for (int z = 0; z < 16; z++) {
                                for (int y = 0; y < 16; y++) {
                                    final int blockState1 = layer1.idAt(x, y, z);
                                    if (blockState1 == airId) {
                                        continue;
                                    }
                                    final int blockState0 = layer0.idAt(x, y, z);
                                    if (blockState0 == airId) {
                                        final int javaBlockState = blockStateRewriter.javaId(blockState1);
                                        if (javaBlockState != -1) {
                                            remappedBlockPalette.setIdAt(x, y, z, javaBlockState);
                                        } else {
                                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing block state: " + blockState1);
                                        }
                                        continue;
                                    }

                                    if (CustomBlockTags.WATER.equals(blockStateRewriter.tag(blockState1))) { // Waterlogging
                                        final int waterloggedBlockState = blockStateRewriter.waterlog(remappedBlockPalette.idAt(x, y, z));
                                        if (waterloggedBlockState != -1) {
                                            remappedBlockPalette.setIdAt(x, y, z, waterloggedBlockState);
                                        } else {
                                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing waterlogged block state: " + blockState0);
                                        }
                                    } else {
                                        this.warnInvalidLayerBlockState(blockState0, blockState1);
                                    }
                                }
                            }
                        }
                    }
                }

                if (blockPalettes.stream().anyMatch(palette -> {
                    for (int index = 0; index < palette.size(); index++) {
                        final int id = palette.idByIndex(index);
                        if (blockStateRewriter.doorNeighborOffset(id) != 0 || blockStateRewriter.verticalPlant(id) != null
                            || this.customBlockModel(blockStateRewriter, id) != null) {
                            return true;
                        }
                    }
                    return false;
                })) {
                    final DataPalette layer1 = blockPalettes.size() > 1 ? blockPalettes.get(1) : null;
                    final int baseY = this.minY + (idx << 4);
                    final int baseX = chunk.getX() << 4;
                    final int baseZ = chunk.getZ() << 4;
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                final int visible = visibleLayerBlockState(layer0, layer1, x, y, z, airId);
                                final BlockStateRewriter.VerticalPlant plant = blockStateRewriter.verticalPlant(visible);
                                if (plant != null) {
                                    final int nextY = y + plant.direction();
                                    final BlockStateRewriter.VerticalPlant next = nextY >= 0 && nextY < 16
                                        ? blockStateRewriter.verticalPlant(visibleLayerBlockState(layer0, layer1, x, nextY, z, airId))
                                        : this.plantAt(new BlockPosition(baseX + x, baseY + nextY, baseZ + z));
                                    if (next == plant) {
                                        remappedBlockPalette.setIdAt(x, y, z, plant.stem());
                                    }
                                } else if (visible != airId) {
                                    final int doorOffset = blockStateRewriter.doorNeighborOffset(visible);
                                    if (doorOffset != 0) {
                                        final BlockPosition position = new BlockPosition(baseX + x, baseY + y, baseZ + z);
                                        remappedBlockPalette.setIdAt(x, y, z, this.connectDoor(blockStateRewriter,
                                            position, visible, doorOffset, remappedBlockPalette.idAt(x, y, z)));
                                        continue;
                                    }
                                    final CustomBlockModel model = this.customBlockModel(blockStateRewriter, visible);
                                    if (model != null) {
                                        if (!model.terrain()) {
                                            blockModels.put(new BlockPosition(baseX + x, baseY + y, baseZ + z), model);
                                        }
                                        remappedBlockPalette.setIdAt(x, y, z, model.carrier());
                                    }
                                }
                            }
                        }
                    }
                }
                countSectionBlocks(remappedSection, remappedBlockPalette, BedrockProtocol.MAPPINGS.getJavaFluidBlockStates());
            } else {
                remappedBlockPalette.addId(ProtocolConstants.JAVA_AIR_ID);
            }

            final DataPalette biomePalette = bedrockSection.palette(PaletteType.BIOMES);
            final DataPalette remappedBiomePalette = new DataPaletteImpl(ChunkSection.BIOME_SIZE);
            remappedSection.addPalette(PaletteType.BIOMES, remappedBiomePalette);

            if (biomePalette != null) {
                if (biomePalette.size() == 1) {
                    remappedBiomePalette.addId(biomePalette.idByIndex(0));
                } else {
                    for (int x = 0; x < 4; x++) {
                        for (int z = 0; z < 4; z++) {
                            for (int y = 0; y < 4; y++) {
                                final BiomeAggregator subBiomes = new BiomeAggregator(4);
                                for (int subX = 0; subX < 4; subX++) {
                                    for (int subZ = 0; subZ < 4; subZ++) {
                                        for (int subY = 0; subY < 4; subY++) {
                                            subBiomes.record(biomePalette.idAt((x << 2) + subX, (y << 2) + subY, (z << 2) + subZ));
                                        }
                                    }
                                }
                                remappedBiomePalette.setIdAt(x, y, z, subBiomes.getMaxBiome());
                            }
                        }
                    }
                }

                remappedBiomePalette.replaceIds(bedrockBiome -> {
                    final String bedrockBiomeName = BedrockProtocol.MAPPINGS.getBedrockBiomes().inverse().get(bedrockBiome);
                    if (bedrockBiomeName != null) {
                        return BedrockProtocol.MAPPINGS.getJavaBiomes().get(bedrockBiomeName);
                    } else {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing biome: " + bedrockBiome);
                        return BedrockProtocol.MAPPINGS.getJavaBiomes().get("the_void");
                    }
                });
            } else {
                remappedBiomePalette.addId(BedrockProtocol.MAPPINGS.getJavaBiomes().get("the_void"));
            }
        }

        // A full chunk resend can otherwise restore a solid block while its break is still
        // pending. Only change the outgoing Java snapshot, so the timeout can restore the host state.
        for (BlockPosition position : pendingBreaks) {
            if (this.getBlockState(position) == airId) {
                continue;
            }
            final int sectionIndex = (position.y() - this.minY) >> 4;
            if (sectionIndex < 0 || sectionIndex >= remappedSections.length) {
                continue;
            }
            final ChunkSection section = remappedSections[sectionIndex];
            final DataPalette palette = section.palette(PaletteType.BLOCKS);
            final int x = position.x() & 15;
            final int y = position.y() & 15;
            final int z = position.z() & 15;
            final int state = palette.idAt(x, y, z);
            if (state == ProtocolConstants.JAVA_AIR_ID) {
                continue;
            }
            palette.setIdAt(x, y, z, ProtocolConstants.JAVA_AIR_ID);
            section.setNonAirBlocksCount(section.getNonAirBlocksCount() - 1);
            if (BedrockProtocol.MAPPINGS.getJavaFluidBlockStates().contains(state)) {
                section.setFluidCount(section.getFluidCount() - 1);
            }
            blockModels.remove(position);
            remappedChunk.blockEntities().removeIf(entity ->
                entity.sectionX() == x && entity.sectionZ() == z && entity.y() == position.y());
        }

        // Protocol heightmaps are relative to the bottom of the dimension. Empty columns encode 0.
        final IntSet motionBlockingBlockStates = BedrockProtocol.MAPPINGS.getJavaHeightMapBlockStates().get("motion_blocking");
        final int[] worldSurface = new int[16 * 16];
        final int[] motionBlocking = new int[16 * 16];
        Arrays.fill(worldSurface, Integer.MIN_VALUE);
        Arrays.fill(motionBlocking, Integer.MIN_VALUE);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                final int index = (z << 4) + x;
                FIND_Y:
                for (int idx = remappedSections.length - 1; idx >= 0; idx--) {
                    final DataPalette blockPalette = remappedSections[idx].palette(PaletteType.BLOCKS);
                    if (blockPalette.size() == 1 && blockPalette.idByIndex(0) == ProtocolConstants.JAVA_AIR_ID) {
                        continue;
                    }

                    for (int y = 15; y >= 0; y--) {
                        final int blockState = blockPalette.idAt(x, y, z);
                        if (blockState != ProtocolConstants.JAVA_AIR_ID) {
                            final int value = (idx << 4) + y + 1;

                            if (worldSurface[index] == Integer.MIN_VALUE) {
                                worldSurface[index] = value;
                            }
                            if (motionBlocking[index] == Integer.MIN_VALUE && motionBlockingBlockStates.contains(blockState)) {
                                motionBlocking[index] = value;
                                break FIND_Y;
                            }
                        }
                    }
                }

                if (worldSurface[index] == Integer.MIN_VALUE) {
                    worldSurface[index] = 0;
                }
                if (motionBlocking[index] == Integer.MIN_VALUE) {
                    motionBlocking[index] = 0;
                }
            }
        }

        final int bitsPerEntry = MathUtil.ceilLog2(this.worldHeight + 1);
        remappedChunk.heightmaps()[0] = new Heightmap(HeightmapType.WORLD_SURFACE.ordinal(), CompactArrayUtil.createCompactArrayWithPadding(bitsPerEntry, worldSurface.length, i -> worldSurface[i]));
        remappedChunk.heightmaps()[1] = new Heightmap(HeightmapType.MOTION_BLOCKING.ordinal(), CompactArrayUtil.createCompactArrayWithPadding(bitsPerEntry, motionBlocking.length, i -> motionBlocking[i]));

        return remappedChunk;
    }

    private static int visibleLayerBlockState(final DataPalette primary, final DataPalette secondary,
                                              final int x, final int y, final int z, final int airId) {
        final int state = primary.idAt(x, y, z);
        return state == airId && secondary != null ? secondary.idAt(x, y, z) : state;
    }

    public static int visibleLayerBlockState(final int blockState0, final int blockState1, final int airId) {
        return blockState0 == airId && blockState1 != airId ? blockState1 : blockState0;
    }

    private void warnInvalidLayerBlockState(final int blockState0, final int blockState1) {
        final long pairKey = ((long) blockState0 << 32) | (blockState1 & 0xFFFFFFFFL);
        if (!this.invalidLayerWarningLimiter.shouldLog(pairKey)) {
            return;
        }

        ViaBedrock.getPlatform().getLogger().log(Level.WARNING,
            "Invalid layer 2 block state. L1: " + blockState0 + ", L2: " + blockState1);
        if (this.invalidLayerWarningLimiter.isFull()) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING,
                "Further unique invalid layer 2 block-state warnings will be suppressed for this connection");
        }
    }

    private void resolvePersistentIds(final BedrockChunkSection bedrockSection) {
        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);

        final List<DataPalette> palettes = bedrockSection.palettes(PaletteType.BLOCKS);
        for (DataPalette palette : palettes) {
            if (palette instanceof BedrockDataPalette bedrockPalette) {
                if (bedrockPalette.usesPersistentIds()) {
                    bedrockPalette.resolvePersistentIds(bedrockBlockStateTag -> {
                        if (!(bedrockBlockStateTag instanceof CompoundTag)) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Invalid block state tag: Palette=" + bedrockPalette + " Tag=" + bedrockBlockStateTag);
                            return blockStateRewriter.bedrockId(BedrockBlockState.INFO_UPDATE);
                        }
                        final int bedrockBlockState = blockStateRewriter.bedrockId((CompoundTag) bedrockBlockStateTag);
                        if (bedrockBlockState != -1) {
                            return bedrockBlockState;
                        } else {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing block state: " + bedrockBlockStateTag);
                            return blockStateRewriter.bedrockId(BedrockBlockState.INFO_UPDATE);
                        }
                    });
                }
            }
        }
    }

    private void replaceLegacyBlocks(final BedrockChunkSection bedrockSection) {
        final BlockStateRewriter blockStateRewriter = this.user().get(BlockStateRewriter.class);

        final List<DataPalette> palettes = bedrockSection.palettes(PaletteType.BLOCKS);
        for (DataPalette palette : palettes) {
            if (palette instanceof BedrockBlockArray) {
                final BedrockDataPalette newPalette = new BedrockDataPalette();
                transferPaletteData(palette, newPalette);
                newPalette.replaceIds(legacyBlockState -> {
                    final int bedrockBlockState = blockStateRewriter.bedrockId(legacyBlockState);
                    if (bedrockBlockState != -1) {
                        return bedrockBlockState;
                    } else {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing legacy block state: " + legacyBlockState);
                        return this.bedrockAirId();
                    }
                });
                palettes.set(palettes.indexOf(palette), newPalette);
            }
        }
    }

    /**
     * Transfers the palette data between two different palette types.
     *
     * @param source The source palette
     * @param target The target palette
     */
    static void transferPaletteData(final DataPalette source, final DataPalette target) {
        // Legacy block arrays expose raw IDs only. For indexed sections, resolve each source
        // entry once through the target so duplicate IDs coalesce and unused entries stay out.
        final int[] indices = source instanceof BedrockDataPalette ? new int[source.size()] : null;
        if (indices != null) {
            Arrays.fill(indices, -1);
        }
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    if (indices == null) {
                        target.setIdAt(x, y, z, source.idAt(x, y, z));
                        continue;
                    }
                    final int sourceIndex = source.paletteIndexAt(source.index(x, y, z));
                    final int coordinate = target.index(x, y, z);
                    if (indices[sourceIndex] == -1) {
                        target.setIdAt(coordinate, source.idByIndex(sourceIndex));
                        indices[sourceIndex] = target.paletteIndexAt(coordinate);
                    } else {
                        target.setPaletteIndexAt(coordinate, indices[sourceIndex]);
                    }
                }
            }
        }
    }

    private record SubChunkPosition(int chunkX, int subChunkY, int chunkZ) {
    }

    private record LightPacketData(BitSet skyLightMask, BitSet blockLightMask, BitSet emptySkyLightMask, BitSet emptyBlockLightMask, List<byte[]> skyLightArrays, List<byte[]> blockLightArrays) {
    }

    private static final class BiomeAggregator {

        private int[] biome;
        private int[] count;
        private int size;

        private BiomeAggregator(final int capacity) {
            this.biome = new int[capacity];
            this.count = new int[capacity];
        }

        private void record(final int biome) {
            for (int i = 0; i < this.size; i++) {
                if (this.biome[i] == biome) {
                    this.count[i]++;
                    return;
                }
            }
            this.init(biome);
        }

        private int getMaxBiome() {
            int maxBiome = Integer.MIN_VALUE;
            int maxCount = Integer.MIN_VALUE;
            for (int i = 0; i < this.size; i++) {
                if (this.count[i] > maxCount) {
                    maxCount = this.count[i];
                    maxBiome = this.biome[i];
                }
            }
            return maxBiome;
        }

        private void init(final int biome) {
            if (this.size == this.biome.length) {
                final int[] newBiome = new int[this.size == 0 ? 2 : this.size * 2];
                final int[] newCount = new int[this.size == 0 ? 2 : this.size * 2];
                System.arraycopy(this.biome, 0, newBiome, 0, this.size);
                System.arraycopy(this.count, 0, newCount, 0, this.size);
                this.biome = newBiome;
                this.count = newCount;
            }
            this.biome[this.size] = biome;
            this.count[this.size] = 1;
            this.size++;
        }

    }

}
