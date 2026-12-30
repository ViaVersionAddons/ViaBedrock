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
package net.raphimc.viabedrock.protocol.model;

import java.util.List;

/**
 * One of the three offers of an enchanting table.
 *
 * @param cost      the experience level required to pick the offer
 * @param slotFlags the equipment slots the item can be used in
 * @param enchants  the enchantments applied by the offer
 * @param name      the random name shown for the offer
 * @param networkId the id used to request the offer
 */
public record EnchantOption(int cost, int slotFlags, List<Enchant> enchants, String name, int networkId) {

    public EnchantOption {
        enchants = List.copyOf(enchants);
    }

    public record Enchant(int type, int level) {
    }

}
