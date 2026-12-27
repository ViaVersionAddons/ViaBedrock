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
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.chunks.PaletteType;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.mcstructs.text.components.TranslationComponent;
import com.viaversion.viaversion.protocol.packet.PacketWrapperImpl;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.chunk.section.BedrockChunkSection;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemVersion;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.ItemEntry;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.tool.ToolPlatform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

final class InventoryPacketsTest {

    private static final BlockPosition FIRST = new BlockPosition(15, 64, 0);
    private static final BlockPosition NEXT = new BlockPosition(16, 64, 0);
    private static PacketHandler open;
    private static PacketHandler content;

    private final ChunkTracker chunks = mock(ChunkTracker.class);

    @BeforeAll
    static void loadProtocol() {
        ToolPlatform.init();
        BedrockProtocol.MAPPINGS.load();
        final BedrockProtocol protocol = mock(BedrockProtocol.class);
        InventoryPackets.register(protocol);
        final ArgumentCaptor<PacketHandler> handler = ArgumentCaptor.forClass(PacketHandler.class);
        verify(protocol).registerClientbound(eq(ClientboundBedrockPackets.CONTAINER_OPEN), eq(ClientboundPackets26_4.OPEN_SCREEN), handler.capture());
        open = handler.getValue();
        verify(protocol).registerClientbound(eq(ClientboundBedrockPackets.INVENTORY_CONTENT), eq(ClientboundPackets26_4.CONTAINER_SET_CONTENT), handler.capture());
        content = handler.getValue();
    }

    @AfterAll
    static void shutdown() {
        ToolPlatform.shutdown();
    }

    private void chest(final BlockPosition position, final BlockPosition pair, final String block, final String facing) {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("x", position.x());
        tag.putInt("y", position.y());
        tag.putInt("z", position.z());
        if (pair != null) {
            tag.putInt("pairx", pair.x());
            tag.putInt("pairz", pair.z());
        }
        final int state = BedrockProtocol.MAPPINGS.getJavaBlockStates().get(BlockState.fromString("minecraft:" + block + "[type=single,facing=" + facing + ",waterlogged=false]"));
        final BedrockChunkSection section = mock(BedrockChunkSection.class);
        when(section.palettesCount(PaletteType.BLOCKS)).thenReturn(1);
        when(this.chunks.getChunkSection(position)).thenReturn(section);
        when(this.chunks.getBlockEntity(position)).thenReturn(new BedrockBlockEntity(tag));
        when(this.chunks.getJavaBlockState(position)).thenReturn(state);
    }

    private Container assertOpen(final BlockPosition position, final ContainerType type, final String tag, final int slots) throws Exception {
        final UserConnection user = mock(UserConnection.class);
        final InventoryTracker inventory = new InventoryTracker(user);
        final BlockStateRewriter blocks = mock(BlockStateRewriter.class);
        when(user.get(InventoryTracker.class)).thenReturn(inventory);
        when(user.get(BlockStateRewriter.class)).thenReturn(blocks);
        when(user.get(ChunkTracker.class)).thenReturn(this.chunks);
        when(blocks.tag(this.chunks.getBlockState(position))).thenReturn(tag);
        final BedrockBlockEntity blockEntity = this.chunks.getBlockEntity(position);
        final boolean named = blockEntity != null && blockEntity.tag().contains("CustomName");
        if (named) {
            when(user.get(ResourcePackStorage.class)).thenReturn(new ResourcePackStorage(List.of()));
        }

        final ByteBuf packet = Unpooled.buffer();
        try {
            packet.writeByte(7).writeByte(type.getValue());
            BedrockTypes.BLOCK_POSITION.write(packet, position);
            BedrockTypes.VAR_LONG.write(packet, 0L);
            final PacketWrapperImpl wrapper = new PacketWrapperImpl(ClientboundBedrockPackets.CONTAINER_OPEN, packet, user);
            open.handle(wrapper);
            final Container container = inventory.getCurrentContainer();
            assertEquals(slots, container.size());
            assertEquals(slots == 54 ? 5 : 2, wrapper.get(Types.VAR_INT, 1));
            if (slots == 54 && !named) {
                assertEquals("container.chestDouble", ((TranslationComponent) container.title()).getKey());
            }

            final ItemRewriter items = new ItemRewriter(user, new ItemEntry[]{new ItemEntry("minecraft:stick", 9, false, ItemVersion.None, new CompoundTag())});
            when(user.get(ItemRewriter.class)).thenReturn(items);
            final BedrockItem[] contents = BedrockItem.emptyArray(slots);
            contents[slots - 1] = new BedrockItem(9, (short) 0, (byte) 7);
            packet.clear();
            BedrockTypes.UNSIGNED_VAR_INT.write(packet, 7);
            items.newItemArrayType().write(packet, contents);
            BedrockTypes.FULL_CONTAINER_NAME.write(packet, FullContainerName.EMPTY);
            items.newItemType().write(packet, BedrockItem.empty());
            final PacketWrapperImpl update = new PacketWrapperImpl(ClientboundBedrockPackets.INVENTORY_CONTENT, packet, user);
            content.handle(update);
            assertFalse(update.isCancelled());
            final Item[] translated = update.get(VersionedTypes.V26_4.itemArray, 0);
            assertEquals(slots, translated.length);
            assertEquals(BedrockProtocol.MAPPINGS.getJavaItems().get("minecraft:stick"), translated[slots - 1].identifier());
            assertEquals(7, translated[slots - 1].amount());
            return container;
        } finally {
            packet.release();
        }
    }

    @ParameterizedTest
    @CsvSource({"chest,chest,north", "trapped_chest,trapped_chest,south", "copper_chest,chest,east", "chest,chest,west"})
    void opensBothHalvesAcrossChunkBoundary(final String block, final String tag, final String facing) throws Exception {
        final BlockPosition neighbor = facing.equals("north") || facing.equals("south") ? NEXT : new BlockPosition(15, 64, -1);
        this.chest(FIRST, neighbor, block, facing);
        this.chest(neighbor, FIRST, block, facing);
        this.assertOpen(FIRST, ContainerType.CONTAINER, tag, 54);
        this.assertOpen(neighbor, ContainerType.CONTAINER, tag, 54);
    }

    @Test
    void ignoresStaleCoordinatesWhenTheNeighborPointsElsewhere() throws Exception {
        this.chest(FIRST, NEXT, "chest", "north");
        this.chest(NEXT, new BlockPosition(17, 64, 0), "chest", "north");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
    }

    @Test
    void honorsValidCoordinatesBeforeTheNeighborLoads() throws Exception {
        this.chest(FIRST, NEXT, "trapped_chest", "south");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "trapped_chest", 54);
    }

    @Test
    void rejectsUnpairedOrIncompatibleNeighbors() throws Exception {
        this.chest(FIRST, NEXT, "chest", "north");
        this.chest(NEXT, null, "chest", "north");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
        this.chest(NEXT, FIRST, "trapped_chest", "north");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
        this.chest(NEXT, FIRST, "chest", "south");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
    }

    @Test
    void ignoresPairsAlongTheFacingAxisOrOutsideTheAdjacentBlock() throws Exception {
        this.chest(FIRST, NEXT, "chest", "east");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
        this.chest(FIRST, new BlockPosition(17, 64, 0), "chest", "north");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
    }

    @Test
    void keepsTheNameOnTheOpenedHalf() throws Exception {
        this.chest(FIRST, NEXT, "chest", "north");
        this.chest(NEXT, FIRST, "chest", "north");
        this.chunks.getBlockEntity(NEXT).tag().putString("CustomName", "Tools");
        final Container named = this.assertOpen(NEXT, ContainerType.CONTAINER, "chest", 54);
        assertEquals("Tools", named.title().asUnformattedString());
    }

    @Test
    void leavesOrdinaryContainersAtThreeRows() throws Exception {
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
        this.chest(FIRST, NEXT, "chest", "north");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "barrel", 27);
        this.chunks.getBlockEntity(FIRST).tag().remove("pairz");
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
    }

    @Test
    void distinguishesEmptySectionsFromPendingUpdates() throws Exception {
        this.chest(FIRST, NEXT, "chest", "north");
        final BedrockChunkSection section = mock(BedrockChunkSection.class);
        when(this.chunks.getChunkSection(NEXT)).thenReturn(section);
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 27);
        when(section.hasPendingBlockUpdates()).thenReturn(true);
        this.assertOpen(FIRST, ContainerType.CONTAINER, "chest", 54);
    }

    @Test
    void preservesMinecartInventory() throws Exception {
        this.chest(FIRST, NEXT, "chest", "north");
        this.assertOpen(FIRST, ContainerType.MINECART_CHEST, "chest", 27);
    }

}
