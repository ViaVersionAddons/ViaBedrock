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
package net.raphimc.viabedrock.api.model.scoreboard;

/** Mineville uses the Bedrock title and fake-player rows as inputs to its JSON UI. */
public final class MinevilleHud {

    public static boolean isEarthSidebar(final String slot, final String displayName) {
        return "sidebar".equals(slot) && "earth:hud:h3".equals(displayName.replaceAll("§.", ""));
    }

    public static String title(final String text) {
        if (text.startsWith("mv;title;")) {
            final String message = text.substring("mv;title;".length());
            if (message.startsWith("g;")) return "§a" + message.substring(2);
            if (message.startsWith("r;")) return "§c" + message.substring(2);
            return message;
        }
        if (text.startsWith("mv;") && text.indexOf(';', 3) > 3) return null;
        return text;
    }

    public static String sidebarLine(final String row) {
        if (row.length() < 3 || row.charAt(0) != '~' || row.charAt(2) != '~') return row;
        final String value = row.substring(3).strip();
        if (value.isEmpty() || value.equals("None")) return null;
        // Only expose player-facing fields. Other rows carry the head ID, server
        // routing data, display flags and empty placeholders.
        return switch (row.charAt(1)) {
            case 'n' -> "§e" + value;
            case 'j' -> "§7Job: §f" + value;
            case 'm' -> "§7Balance: §a" + value;
            case 'e' -> "§7Hearts: §c" + value;
            case 'o' -> "§7Orebits: §b" + value;
            case 'c' -> "§7Group: §f" + value;
            case 'f' -> value.equals("No time remaining") ? null : "§7Flight: §f" + value;
            case 'x' -> "§7Time: §f" + value;
            default -> null;
        };
    }

    private MinevilleHud() {
    }
}
