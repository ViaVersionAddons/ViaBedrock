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
package net.raphimc.viabedrock.api.model.container.player;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.model.recipe.ShapedRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public class HudContainer extends InventoryRedirectContainer {

    private static final int LEGACY_SIZE = 54;
    public static final int CRAFTING_GRID_START_SLOT = 28;
    private static final int GRID_END_SLOT = 31;
    private static final int OUTPUT_SLOT = 50;

    public HudContainer(final UserConnection user) {
        super(user, (byte) ContainerID.CONTAINER_ID_PLAYER_ONLY_UI.getValue(), ContainerType.HUD, 57);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        if (slot == 0) {
            return new FullContainerName(ContainerEnumName.CursorContainer, null);
        } else if (slot >= CRAFTING_GRID_START_SLOT && slot <= GRID_END_SLOT) {
            return new FullContainerName(ContainerEnumName.CraftingInputContainer, null);
        } else if (slot == OUTPUT_SLOT) {
            return new FullContainerName(ContainerEnumName.CreatedOutputContainer, null);
        } else {
            return new FullContainerName(ContainerEnumName.CursorContainer, null); // TODO: This should not happen
        }
    }

    @Override
    public boolean setItem(final int bedrockSlot, final BedrockItem item) {
        if (super.setItem(bedrockSlot, item)) {
            return bedrockSlot == 0 || (bedrockSlot >= CRAFTING_GRID_START_SLOT && bedrockSlot <= GRID_END_SLOT) || bedrockSlot == OUTPUT_SLOT;
        } else {
            return false;
        }
    }

    @Override
    public boolean setItems(final BedrockItem[] items) {
        if (items.length == LEGACY_SIZE) {
            final BedrockItem[] expanded = BedrockItem.emptyArray(this.size());
            System.arraycopy(items, 0, expanded, 0, items.length);
            return super.setItems(expanded);
        }
        return super.setItems(items);
    }

    @Override
    public int javaSlot(final int slot) {
        if (slot >= CRAFTING_GRID_START_SLOT && slot <= GRID_END_SLOT) {
            return slot - (CRAFTING_GRID_START_SLOT - 1);
        } else if (slot == OUTPUT_SLOT) {
            return 0;
        } else {
            return super.javaSlot(slot);
        }
    }

    @Override
    public int bedrockSlot(final int slot) {
        if (slot >= 1 && slot <= 4) {
            return CRAFTING_GRID_START_SLOT + slot - 1;
        } else if (slot == 0) {
            return OUTPUT_SLOT;
        } else {
            return super.bedrockSlot(slot);
        }
    }

    @Override
    public boolean handleClick(final int revision, final short javaSlot, final byte button, final ContainerInput action) {
        if (javaSlot < 0 || javaSlot > 4) {
            return super.handleClick(revision, javaSlot, button, action);
        }

        boolean result = false;
        if (javaSlot != 0) {
            // Handle click first so we update the crafting grid before checking for a recipe
            result = super.handleClick(revision, javaSlot, button, action);
        }

        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
        final CraftingDataTracker tracker = user.get(CraftingDataTracker.class);
        final CraftingDataStorage craftingDataStorage = tracker.getRecipeData(this, "crafting_table");
        BedrockItem resultItem = BedrockItem.empty();
        if (craftingDataStorage != null) {
            // Valid recipe found, show output
            switch (craftingDataStorage.type()) {
                case SHAPELESS -> resultItem = ((ShapelessRecipe) craftingDataStorage.recipe()).getResults().get(0);
                case SHAPED -> resultItem = ((ShapedRecipe) craftingDataStorage.recipe()).getResults().get(0);
                default -> ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown recipe type for crafting: " + craftingDataStorage.type());
            }
        }

        this.setItem(OUTPUT_SLOT, resultItem);
        final PacketWrapper containerSlot = PacketWrapper.create(ClientboundPackets26_4.CONTAINER_SET_SLOT, user);
        containerSlot.write(Types.VAR_INT, (int) this.javaContainerId());
        containerSlot.write(Types.VAR_INT, revision);
        containerSlot.write(Types.SHORT, (short) 0); // Output slot
        containerSlot.write(VersionedTypes.V26_4.item, itemRewriter.javaItem(resultItem));
        containerSlot.send(BedrockProtocol.class);

        if (craftingDataStorage == null) {
            // No valid recipe found
            return result;
        }

        if (javaSlot != 0) {
            // Handle click first so we update the crafting grid before checking for a recipe
            return result;
        }

        final InventoryTracker inventoryTracker = user.get(InventoryTracker.class);
        final InventoryRequestTracker inventoryRequestTracker = user.get(InventoryRequestTracker.class);

        final List<Container> prevContainers = new ArrayList<>();
        prevContainers.add(this.copy());
        prevContainers.add(inventoryTracker.getInventoryContainer().copy());
        final Container prevCursorContainer = inventoryTracker.getHudContainer().copy();

        final int craftableAmount = 1;

        final int bedrockSlot = this.bedrockSlot(javaSlot);
        // TODO: shift click = max to inventory

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.CraftRecipeAction(craftingDataStorage.networkId(), craftableAmount));

        for (int i = 1; i <= 4; i++) {
            final int inputSlot = this.bedrockSlot(i);
            final BedrockItem item = this.getItem(inputSlot);
            if (!item.isEmpty() && item.amount() > 0) {
                final int toConsume = Math.min(item.amount(), craftableAmount);
                actions.add(new ItemStackRequestAction.ConsumeAction(
                    toConsume,
                    new ItemStackRequestSlotInfo(
                        this.getFullContainerName(inputSlot),
                        (byte) inputSlot,
                        this.getItem(inputSlot).netId()
                    )
                ));
            }
        }

        final int nextRequestId = inventoryRequestTracker.nextRequestId();
        actions.add(
            new ItemStackRequestAction.TakeAction(
                craftableAmount * resultItem.amount(), // Total amount to take
                new ItemStackRequestSlotInfo(
                    this.getFullContainerName(bedrockSlot),
                    (byte) bedrockSlot,
                    nextRequestId // TODO
                ),
                new ItemStackRequestSlotInfo(
                    new FullContainerName(ContainerEnumName.CursorContainer, null),
                    (byte) 0,
                    0 // The stackNetworkId is not known yet
                )
            )
        );

        final ItemStackRequestInfo request = new ItemStackRequestInfo(
            nextRequestId,
            actions,
            List.of(),
            TextProcessingEventOrigin.unknown
        );

        inventoryRequestTracker.addRequest(new InventoryRequestStorage(request, revision, prevCursorContainer, prevContainers)); // Store the request to track it later
        PacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[]{request});

        inventoryTracker.getHudContainer().setItem(0, resultItem); // Update cursor to the crafted item
        for (int i = 1; i <= 4; i++) {
            final int inputSlot = this.bedrockSlot(i);
            BedrockItem item = this.getItem(inputSlot);
            if (!item.isEmpty() && item.amount() > 0) {
                final int toConsume = Math.min(item.amount(), craftableAmount);
                item = item.copy();
                item.setAmount(item.amount() - toConsume);
                if (item.amount() > 0) {
                    this.setItem(inputSlot, item);
                } else {
                    this.setItem(inputSlot, BedrockItem.empty());
                }
            } else {
                this.setItem(inputSlot, BedrockItem.empty());
            }
        }
        this.setItem(OUTPUT_SLOT, BedrockItem.empty());
        PacketFactory.sendJavaContainerSetContent(user, this);

        //TODO: Re-Update the output slot based on remaining items in the crafting grid
        return true;
    }

}
