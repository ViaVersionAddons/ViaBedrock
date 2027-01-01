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

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.api.model.BedrockBlockState;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;

import java.util.*;

/**
 * Proposes mappings for Bedrock items which do not have an entry yet.
 */
public final class ItemMappingProposer {

    private final MappingAssets assets;
    private final Set<String> javaItems;

    public ItemMappingProposer(final MappingAssets assets) {
        this.assets = assets;
        this.javaItems = assets.javaNamespaced("items");
    }

    public Result propose(final Map<BlockState, BlockState> blockStateMappings) {
        final JsonObject existing = this.assets.json("custom/item_mappings.json");
        final Map<String, String> javaIdByBedrockItem = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : existing.entrySet()) {
            final String javaId = primaryJavaId(entry.getValue().getAsJsonObject());
            if (javaId != null) {
                javaIdByBedrockItem.put(entry.getKey(), javaId);
            }
        }

        final Set<String> bedrockItems = this.assets.bedrockItems();
        final Set<String> bedrockBlockItems = this.assets.bedrockBlockItems(ProtocolConstants.LAST_BLOCK_ITEM_ID);
        final Map<String, List<BedrockBlockState>> statesByIdentifier = new LinkedHashMap<>();
        for (BedrockBlockState state : this.assets.bedrockBlockStates()) {
            statesByIdentifier.computeIfAbsent(state.namespacedIdentifier(), key -> new ArrayList<>()).add(state);
        }

        final JsonObject proposals = new JsonObject();
        final Map<String, String> reasons = new TreeMap<>();
        final List<String> unresolved = new ArrayList<>();
        for (String identifier : bedrockItems) {
            if (existing.has(identifier)) {
                continue;
            }
            final boolean blockItem = bedrockBlockItems.contains(identifier);
            final JsonObject definition;
            final String reason;
            if (blockItem) {
                final BlockProposal blockProposal = this.proposeBlockItem(identifier, statesByIdentifier.getOrDefault(identifier, List.of()), blockStateMappings);
                if (blockProposal != null) {
                    definition = blockProposal.definition();
                    reason = blockProposal.reason();
                } else {
                    final String analogous = this.analogy(identifier, javaIdByBedrockItem);
                    if (analogous == null) {
                        unresolved.add(identifier + " (no matching Java item or complete block-state mapping)");
                        continue;
                    }
                    definition = blockDefinition(identifier, analogous);
                    reason = "item analogy";
                }
            } else {
                final String identity = Key.namespaced(identifier);
                final String javaId = this.javaItems.contains(identity) ? identity : this.analogy(identifier, javaIdByBedrockItem);
                if (javaId == null) {
                    unresolved.add(identifier + " (no matching Java item or unambiguous item analogy)");
                    continue;
                }
                definition = metaDefinition(javaId);
                reason = javaId.equals(identity) ? "same identifier" : "item analogy";
            }
            proposals.add(identifier, definition);
            reasons.put(identifier, reason);
        }
        return new Result(proposals, reasons, unresolved);
    }

    private BlockProposal proposeBlockItem(final String identifier, final List<BedrockBlockState> states,
                                           final Map<BlockState, BlockState> blockStateMappings) {
        final String identity = Key.namespaced(identifier);
        if (this.javaItems.contains(identity)) {
            return new BlockProposal(blockDefinition(identifier, identity), "same identifier");
        }
        if (states.isEmpty()) {
            return null;
        }

        final Map<BedrockBlockState, String> javaItemsByState = new LinkedHashMap<>();
        for (BedrockBlockState state : states) {
            final BlockState javaState = blockStateMappings.get(state);
            if (javaState == null || !this.javaItems.contains(javaState.namespacedIdentifier())) {
                return null;
            }
            javaItemsByState.put(state, javaState.namespacedIdentifier());
        }

        final Set<String> javaIdentifiers = new LinkedHashSet<>(javaItemsByState.values());
        if (javaIdentifiers.size() == 1) {
            return new BlockProposal(blockDefinition(identifier, javaIdentifiers.iterator().next()), "block-state mapping");
        }

        final JsonObject blockMappings = new JsonObject();
        for (Map.Entry<BedrockBlockState, String> state : javaItemsByState.entrySet()) {
            blockMappings.add(state.getKey().toBlockStateString(true), javaId(state.getValue()));
        }
        final JsonObject definition = new JsonObject();
        definition.add("block", blockMappings);
        return new BlockProposal(definition, "per-state block mappings");
    }

    private String analogy(final String identifier, final Map<String, String> javaIdByBedrockItem) {
        final Set<String> suggestions = new TreeSet<>();
        for (Map.Entry<String, String> sibling : javaIdByBedrockItem.entrySet()) {
            if (!sharesFamily(sibling.getKey(), identifier)) {
                continue;
            }
            final String suggested = Similarity.rewriteIdentifier(sibling.getKey(), identifier, sibling.getValue());
            if (suggested != null && this.javaItems.contains(suggested)) {
                suggestions.add(suggested);
            }
        }
        return suggestions.size() == 1 ? suggestions.iterator().next() : null;
    }

    private static JsonObject blockDefinition(final String identifier, final String javaIdentifier) {
        final JsonObject blockMappings = new JsonObject();
        blockMappings.add(identifier, javaId(javaIdentifier));
        final JsonObject definition = new JsonObject();
        definition.add("block", blockMappings);
        return definition;
    }

    private static JsonObject metaDefinition(final String javaIdentifier) {
        final JsonObject metaMappings = new JsonObject();
        metaMappings.add("", javaId(javaIdentifier));
        final JsonObject definition = new JsonObject();
        definition.add("meta", metaMappings);
        return definition;
    }

    private static JsonObject javaId(final String identifier) {
        final JsonObject mapping = new JsonObject();
        mapping.addProperty("java_id", identifier);
        return mapping;
    }

    private static String primaryJavaId(final JsonObject definition) {
        final JsonObject container = definition.has("block") ? definition.getAsJsonObject("block") : definition.getAsJsonObject("meta");
        for (Map.Entry<String, JsonElement> mapping : container.entrySet()) {
            if (mapping.getValue().isJsonObject() && mapping.getValue().getAsJsonObject().has("java_id")) {
                return Key.namespaced(mapping.getValue().getAsJsonObject().get("java_id").getAsString());
            }
        }
        return null;
    }

    private static boolean sharesFamily(final String a, final String b) {
        final int suffix = Similarity.commonSuffixLength(a, b);
        final int shorter = Math.min(stripNamespace(a).length(), stripNamespace(b).length());
        return suffix >= 6 && suffix * 2 >= shorter;
    }

    private static String stripNamespace(final String identifier) {
        final int namespace = identifier.indexOf(':');
        return namespace == -1 ? identifier : identifier.substring(namespace + 1);
    }

    public record Result(JsonObject proposals, Map<String, String> reasons, List<String> unresolved) {

        public String report() {
            final StringBuilder report = new StringBuilder("New item mapping proposals\n");
            report.append("Proposals are guesses; review items.json before applying.\n\n");
            for (Map.Entry<String, String> proposal : this.reasons.entrySet()) {
                report.append("  ").append(proposal.getKey()).append(" [").append(proposal.getValue()).append("]\n");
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

    private record BlockProposal(JsonObject definition, String reason) {
    }

}
