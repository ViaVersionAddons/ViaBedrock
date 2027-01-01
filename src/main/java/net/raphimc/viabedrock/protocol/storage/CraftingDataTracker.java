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

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.player.HudContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.model.recipe.ShapedRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.SmithingRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

import java.util.ArrayList;
import java.util.List;

public class CraftingDataTracker extends StoredObject {

    private List<CraftingDataStorage> craftingDataList = new ArrayList<>();

    public CraftingDataTracker(final UserConnection user) {
        super(user);
    }

    public List<CraftingDataStorage> getCraftingDataList() {
        return this.craftingDataList;
    }

    public void updateCraftingDataList(final List<CraftingDataStorage> craftingDataList) {
        this.craftingDataList = craftingDataList;
    }

    public CraftingDataStorage getRecipeData(final Container container, final String tag) {
        final boolean inventoryCrafting = container instanceof InventoryContainer || container.type() == ContainerType.HUD;
        final int gridSize = inventoryCrafting ? 2 : 3;
        final BedrockItem[] inputs = new BedrockItem[gridSize * gridSize];
        for (int slot = 0; slot < inputs.length; slot++) {
            inputs[slot] = this.getInputItem(container, slot, inventoryCrafting);
        }

        for (CraftingDataStorage craftingData : this.getCraftingDataList()) {
            if (craftingData.recipe() == null || !craftingData.recipe().getRecipeTag().equals(tag)) {
                continue;
            }

            switch (craftingData.type()) {
                case SHAPELESS -> {
                    if (this.matchShapelessRecipe(inputs, (ShapelessRecipe) craftingData.recipe())) {
                        return craftingData;
                    }
                }
                case SHAPED -> {
                    if (this.matchShapedRecipe(inputs, (ShapedRecipe) craftingData.recipe(), gridSize)) {
                        return craftingData;
                    }
                }
                case USER_DATA_SHAPELESS -> {
                    // TODO: Not supported yet
                }
                case SMITHING_TRIM, SMITHING_TRANSFORM -> {
                    // TODO: Hard coded slots for Smithing Container
                    final SmithingRecipe smithingRecipe = (SmithingRecipe) craftingData.recipe();
                    if (smithingRecipe.getTemplate().matchesItem(this.user(), container.getItem(53))
                        && smithingRecipe.getBaseIngredient().matchesItem(this.user(), container.getItem(51))
                        && smithingRecipe.getAdditionIngredient().matchesItem(this.user(), container.getItem(52))) {
                        return craftingData;
                    }
                }
                default -> ViaBedrock.getPlatform().getLogger().warning(
                    "Unknown recipe type: " + craftingData.type() + " in recipe " + craftingData.recipe().getUniqueId()
                );
            }
        }
        return null;
    }

    private BedrockItem getInputItem(final Container container, final int slot, final boolean inventoryCrafting) {
        if (inventoryCrafting) {
            final Container hudContainer = container instanceof InventoryContainer
                ? this.user().get(InventoryTracker.class).getHudContainer()
                : container;
            // The 2x2 player crafting grid occupies Bedrock HUD slots 28-31.
            return hudContainer.getItem(HudContainer.CRAFTING_GRID_START_SLOT + slot);
        }
        return container.getItem(container.bedrockSlot(slot + 1));
    }

    private boolean matchShapelessRecipe(final BedrockItem[] inputs, final ShapelessRecipe recipe) {
        if (recipe.getIngredients().size() > inputs.length) {
            return false;
        }
        return this.matchShapelessIngredients(recipe.getIngredients(), inputs, new boolean[inputs.length], 0);
    }

    private boolean matchShapelessIngredients(final List<ItemDescriptor> ingredients, final BedrockItem[] inputs, final boolean[] used, final int index) {
        if (index == ingredients.size()) {
            for (int slot = 0; slot < inputs.length; slot++) {
                if (!used[slot] && !inputs[slot].isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        final ItemDescriptor descriptor = ingredients.get(index);
        if (descriptor.amount() <= 0) {
            return false;
        }
        for (int slot = 0; slot < inputs.length; slot++) {
            if (used[slot] || inputs[slot].isEmpty()) {
                continue;
            }
            if (inputs[slot].amount() < descriptor.amount() || !descriptor.matchesItem(this.user(), inputs[slot])) {
                continue;
            }
            used[slot] = true;
            if (this.matchShapelessIngredients(ingredients, inputs, used, index + 1)) {
                return true;
            }
            used[slot] = false;
        }
        return false;
    }

    private boolean matchShapedRecipe(final BedrockItem[] inputs, final ShapedRecipe recipe, final int gridSize) {
        final int height = recipe.getPattern().length;
        final int width = recipe.getPattern()[0].length;
        if (height == 0 || width == 0 || height > gridSize || width > gridSize) {
            return false;
        }

        for (int startY = 0; startY <= gridSize - height; startY++) {
            for (int startX = 0; startX <= gridSize - width; startX++) {
                if (!this.noExtraItemsOutsidePattern(inputs, startX, startY, width, height, gridSize)) {
                    continue;
                }
                if (this.checkPattern(inputs, recipe, startX, startY, gridSize, false)) {
                    return true;
                }
                if (recipe.isMirrored() && this.checkPattern(inputs, recipe, startX, startY, gridSize, true)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean checkPattern(final BedrockItem[] inputs, final ShapedRecipe recipe, final int startX, final int startY, final int gridSize, final boolean mirror) {
        final int height = recipe.getPattern().length;
        final int width = recipe.getPattern()[0].length;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                final ItemDescriptor descriptor = recipe.getPattern()[y][mirror ? width - 1 - x : x];
                final BedrockItem item = inputs[(startY + y) * gridSize + (startX + x)];
                if (!descriptor.matchesItem(this.user(), item)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean noExtraItemsOutsidePattern(final BedrockItem[] inputs, final int startX, final int startY, final int width, final int height, final int gridSize) {
        for (int gy = 0; gy < gridSize; gy++) {
            for (int gx = 0; gx < gridSize; gx++) {
                if (gx >= startX && gx < startX + width && gy >= startY && gy < startY + height) {
                    continue;
                }
                if (!inputs[gy * gridSize + gx].isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    public void sendJavaUpdateRecipes(final UserConnection user) {
        if (this.craftingDataList.isEmpty()) {
            ViaBedrock.getPlatform().getLogger().warning("No crafting data available to update.");
            return;
        }
        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);

        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_4.UPDATE_RECIPES, user);
        packet.write(Types.VAR_INT, 0); // Property Sets (Prefixed array) TODO: Sends registries e.g. furnace fuel, smithing template
        final List<CraftingDataStorage> stonecutterList = this.craftingDataList.stream()
            .filter(c -> c.recipe().getRecipeTag().equals("stonecutter"))
            .filter(c -> c.recipe() instanceof ShapelessRecipe)
            .toList();
        packet.write(Types.VAR_INT, stonecutterList.size()); // Number of recipes
        for (CraftingDataStorage craftingData : stonecutterList) {
            final ShapelessRecipe recipe = (ShapelessRecipe) craftingData.recipe();
            packet.write(Types.VAR_INT, 2); // Type (Size + 1)
            final int bedrockId = ((ItemDescriptor.DefaultDescriptor) recipe.getIngredients().get(0)).itemId();
            final int javaId = itemRewriter.javaItem(new BedrockItem(bedrockId)).identifier();
            packet.write(Types.VAR_INT, javaId);

            // Slot Display
            final Item javaOutput = itemRewriter.javaItem(recipe.getResults().get(0));
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item_stack")); // Type
            packet.write(VersionedTypes.V26_4.itemTemplate, javaOutput);
        }

        packet.send(BedrockProtocol.class);
    }

    public void sendJavaRecipeBook(final UserConnection user) {
        if (this.craftingDataList.isEmpty()) {
            ViaBedrock.getPlatform().getLogger().warning("No crafting data available to send Java recipe book.");
            return;
        }

        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_4.RECIPE_BOOK_ADD, user);
        packet.write(Types.VAR_INT, this.craftingDataList.size()); // Number of recipes
        for (CraftingDataStorage craftingData : this.craftingDataList) {
            packet.write(Types.VAR_INT, craftingData.networkId()); // Recipe ID
            craftingData.recipe().writeJavaRecipeData(packet, user);
            packet.write(Types.OPTIONAL_VAR_INT, craftingData.networkId()); //TODO: Group Id
            packet.write(Types.VAR_INT, 1); // TODO: Category ID
            packet.write(Types.BOOLEAN, false); // Optional Ingredients list
            packet.write(Types.BYTE, (byte) 0x00); // Recipe Flags (0x01: show notification; 0x02: highlight as new)
        }
        packet.write(Types.BOOLEAN, false); // Replace or Add
        packet.send(BedrockProtocol.class);
    }

}
