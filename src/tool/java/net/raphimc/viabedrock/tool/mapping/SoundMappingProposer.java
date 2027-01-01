/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2027 RK_01/RaphiMC and contributors
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.tool.mapping;

import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;

import java.util.*;

/**
 * Suggests Java sound identifiers for Bedrock sounds which are not mapped yet.
 */
public final class SoundMappingProposer {

    private static final Map<String, String> DIRECT_ALIASES = Map.ofEntries(
        Map.entry("block.dispenser.click", "block.dispenser.dispense"),
        Map.entry("block.tripwire.click", "block.tripwire.click_on"),
        Map.entry("block.painting.break", "entity.painting.break"),
        Map.entry("block.painting.place", "entity.painting.place"),
        Map.entry("break.slime", "block.slime_block.break"),
        Map.entry("place.slime", "block.slime_block.place"),
        Map.entry("entity.generic.teleport", "entity.player.teleport"),
        Map.entry("entity.potion.throw", "entity.splash_potion.throw"),
        Map.entry("leashknot.tied", "item.lead.tied"),
        Map.entry("leashknot.untied", "item.lead.untied"),
        Map.entry("mob.creeper.fuse", "entity.creeper.primed"),
        Map.entry("mob.enderman.portal", "entity.enderman.teleport"),
        Map.entry("mob.frostbite.shoot", "entity.frostbite.throw"),
        Map.entry("record.flurry", "music_disc.flurry")
    );

    private final Set<String> javaSounds;

    public SoundMappingProposer(final MappingAssets assets) {
        this.javaSounds = assets.javaNamespaced("sounds");
    }

    public Result propose(final List<MappingGap> gaps) {
        final JsonObject proposals = new JsonObject();
        final Map<String, String> reasons = new TreeMap<>();
        final List<String> unresolved = new ArrayList<>();
        for (MappingGap gap : gaps) {
            if (!gap.category().equals(MappingAnalysis.SOUNDS) || gap.kind() != MappingGap.Kind.MISSING) {
                continue;
            }
            final String source = gap.key();
            final String identity = Key.namespaced(source);
            if (this.javaSounds.contains(identity)) {
                proposals.addProperty(source, identity);
                reasons.put(source, identity + " (same identifier)");
                continue;
            }

            final Set<String> candidates = this.candidates(source);
            if (candidates.size() == 1) {
                final String target = candidates.iterator().next();
                proposals.addProperty(source, target);
                reasons.put(source, target + " (sound-name convention)");
            } else {
                unresolved.add(source);
            }
        }
        return new Result(proposals, reasons, unresolved);
    }

    private Set<String> candidates(final String source) {
        final Set<String> candidates = new TreeSet<>();
        final String directAlias = DIRECT_ALIASES.get(source);
        if (directAlias != null) {
            this.addIfJavaSound(candidates, directAlias);
        }

        final String[] parts = source.split("\\.");
        if (parts.length >= 2) {
            final String last = parts[parts.length - 1];
            final String eventAlias = switch (last) {
                case "jump" -> "step";
                case "land" -> "fall";
                default -> null;
            };
            if (parts[0].equals("jump") || parts[0].equals("land")) {
                final String event = parts[0].equals("jump") ? "step" : "fall";
                this.addIfJavaSound(candidates, "block." + blockNameAlias(String.join(".", Arrays.copyOfRange(parts, 1, parts.length))) + "." + event);
            } else if (eventAlias != null && (parts[0].equals("trial_spawner") || parts[0].equals("vault"))) {
                this.addIfJavaSound(candidates, "block." + String.join(".", Arrays.copyOfRange(parts, 0, parts.length - 1)) + "." + eventAlias);
            } else if (eventAlias != null && parts[0].equals("block")) {
                final String blockName = blockNameAlias(String.join(".", Arrays.copyOfRange(parts, 1, parts.length - 1)));
                this.addIfJavaSound(candidates, "block." + blockName + "." + eventAlias);
            } else if (parts[0].equals("mob")) {
                this.addIfJavaSound(candidates, mobSoundAlias(parts, false));
                if (last.equals("idle")) {
                    this.addIfJavaSound(candidates, mobSoundAlias(parts, true));
                }
            }
        }
        return candidates;
    }

    private static String mobSoundAlias(final String[] parts, final boolean idleAsAmbient) {
        final String event = parts[parts.length - 1].equals("idle") && idleAsAmbient
            ? "ambient" : parts[parts.length - 1];
        final String sound = String.join(".", Arrays.copyOfRange(parts, 1, parts.length - 1)) + "." + event;
        if (sound.startsWith("imitate.")) {
            return "entity.parrot." + sound;
        }
        if (sound.startsWith("horse.")) {
            return "entity." + sound.substring("horse.".length());
        }
        if (sound.startsWith("elderguardian.")) {
            return "entity.elder_guardian." + sound.substring("elderguardian.".length());
        }
        return "entity." + sound;
    }

    private static String blockNameAlias(final String blockName) {
        return switch (blockName) {
            case "frog_spawn" -> "frogspawn";
            case "web" -> "cobweb";
            case "mob_spawner" -> "spawner";
            case "resin_brick" -> "resin_bricks";
            case "large_amethyst_bud", "medium_amethyst_bud", "small_amethyst_bud" -> "amethyst_cluster";
            default -> blockName;
        };
    }

    private void addIfJavaSound(final Set<String> candidates, final String sound) {
        final String identifier = Key.namespaced(sound);
        if (this.javaSounds.contains(identifier)) {
            candidates.add(identifier);
        }
    }

    public record Result(JsonObject proposals, Map<String, String> reasons, List<String> unresolved) {

        public String report() {
            final StringBuilder report = new StringBuilder("Missing sound mapping proposals\n");
            report.append("Review identifiers.json before applying these suggestions.\n\n");
            for (Map.Entry<String, String> proposal : this.reasons.entrySet()) {
                report.append("  ").append(proposal.getKey()).append(" -> ").append(proposal.getValue()).append("\n");
            }
            if (!this.unresolved.isEmpty()) {
                report.append("\nUnresolved (need manual mappings):\n");
                for (String identifier : this.unresolved) {
                    report.append("  ").append(identifier).append("\n");
                }
            }
            return report.toString();
        }

    }

}
