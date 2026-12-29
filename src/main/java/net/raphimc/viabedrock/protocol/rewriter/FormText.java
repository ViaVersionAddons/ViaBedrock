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
package net.raphimc.viabedrock.protocol.rewriter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.lenni0451.mcstructs_bedrock.text.components.TranslationBedrockComponent;
import net.lenni0451.mcstructs_bedrock.text.serializer.BedrockComponentSerializer;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.Set;

public final class FormText {

    private static final Set<String> TEXT_FIELDS = Set.of("title", "content", "text", "button1", "button2", "label", "placeholder");
    private static final Set<String> ARRAY_TEXT_FIELDS = Set.of("options", "steps");

    public static String resolveRawText(final ResourcePackStorage packs, final String formJson) {
        final JsonElement form = JsonParser.parseString(formJson);
        resolveRawText(packs, form, 0);
        return form.toString();
    }

    private static void resolveRawText(final ResourcePackStorage packs, final JsonElement node, final int depth) {
        if (depth > 24) {
            return;
        }
        if (node instanceof JsonArray array) {
            for (final JsonElement entry : array) {
                resolveRawText(packs, entry, depth + 1);
            }
        } else if (node instanceof JsonObject object) {
            for (final var entry : object.entrySet()) {
                final JsonElement value = entry.getValue();
                if (TEXT_FIELDS.contains(entry.getKey()) && isRawText(value)) {
                    entry.setValue(rawText(packs, value));
                } else if (ARRAY_TEXT_FIELDS.contains(entry.getKey()) && value instanceof JsonArray entries) {
                    for (int i = 0; i < entries.size(); i++) {
                        if (isRawText(entries.get(i))) {
                            entries.set(i, rawText(packs, entries.get(i)));
                        }
                    }
                } else if (value.isJsonArray()) {
                    resolveRawText(packs, value, depth + 1);
                }
            }
        }
    }

    private static boolean isRawText(final JsonElement value) {
        return value instanceof JsonObject object && object.get("rawtext") instanceof JsonArray;
    }

    private static JsonElement rawText(final ResourcePackStorage packs, final JsonElement json) {
        final var component = BedrockComponentSerializer.deserialize(json);
        component.forEach(part -> {
            if (part instanceof TranslationBedrockComponent translation) {
                translation.setTranslator(packs.getTexts().lookup());
            }
        });
        return new JsonPrimitive(component.asString());
    }

    /** Bedrock layouts pad fields with tabs. Java renders each one as a visible control glyph. */
    public static String buttonLabel(final String text) {
        if (text.indexOf('\t') < 0) {
            return text;
        }
        final StringBuilder label = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            if (text.charAt(i) != '\t') {
                label.append(text.charAt(i++));
                continue;
            }
            final int start = i;
            while (i < text.length() && text.charAt(i) == '\t') {
                i++;
            }
            if (start > 0 && i < text.length() && !Character.isWhitespace(text.charAt(start - 1))
                    && !Character.isWhitespace(text.charAt(i))) {
                label.append(i - start > 1 ? " · " : " ");
            }
        }
        return label.toString().strip();
    }

    private FormText() {
    }

}
