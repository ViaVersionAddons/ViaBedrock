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
package net.raphimc.viabedrock.api.resourcepack.definition;

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.api.resourcepack.content.Content;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A subset of JSON UI uses title and fake-player strings as a data channel.
 * Read literal selectors from active controls only. Never evaluate UI code.
 */
public final class HudDefinitions {

    private static final Pattern FORMATTING = Pattern.compile("§.|\\p{Cf}");
    private static final Pattern SEPARATORS = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}\\p{Co}]+");
    private static final Pattern CONTAINS = Pattern.compile("not\\s*\\(\\s*\\(\\s*([#$]\\w+)\\s*-\\s*'([^']{1,64})'\\s*\\)\\s*=\\s*\\1\\s*\\)");
    private static final Pattern PREFIX = Pattern.compile("not\\s*\\(\\s*\\(\\s*'%\\.(\\d{1,2})s'\\s*\\*\\s*(#\\w+)\\s*\\)\\s*=\\s*'([^']{1,64})'");
    private static final Pattern SUBTITLE = Pattern.compile("'%\\.(\\d{1,2})s'\\s*\\*\\s*#hud_subtitle_text_string\\s*\\)?\\s*=\\s*'([^']{2,64})'");
    private static final Pattern TEMPLATE = Pattern.compile("\\(\\s*'([^']{1,12})'\\s*\\+\\s*(\\$\\w+)\\s*\\+\\s*'([^']{1,12})'\\s*\\)");
    private static final Pattern REMOVE = Pattern.compile("-\\s*'([^']{2,64})'");
    private static final Pattern EXCLUDED = Pattern.compile("not\\s*\\(\\s*#\\w+\\s*=\\s*'@([^']{1,64})'");
    private static final Pattern LABEL = Pattern.compile("(?i)([a-z][a-z0-9_]{0,30}?)(?:_list|_row|_label|_panel)?(?:@.*)?");
    private static final Pattern INTERNAL = Pattern.compile("(?i)(?:^|_)(?:id|xuid|uuid|head|skin|avatar|icon|image|server|flag|gap|key|internal|data)(?:_|$)");
    private final FormDefinitions forms = new FormDefinitions();
    private final Map<String, Sidebar> sidebars = new LinkedHashMap<>();
    private final Set<String> hiddenPrefixes = new HashSet<>();
    private final Set<String> hiddenFragments = new HashSet<>();
    private final Set<String> messages = new TreeSet<>(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
    private final Set<String> panels = new HashSet<>();
    private final Set<String> subtitleData = new HashSet<>();

    public HudDefinitions(final List<Content> stack) {
        final Map<String, JsonObject> controls = new LinkedHashMap<>();
        final Set<String> paths = new LinkedHashSet<>(List.of("ui/hud_screen.json", "ui/scoreboards.json", "ui/server_form.json"));
        int remaining = 8 << 20;
        for (Content content : stack) {
            final JsonObject defs = read(content, "ui/_ui_defs.json", 128 << 10);
            if (defs == null || !defs.has("ui_defs") || !defs.get("ui_defs").isJsonArray()) {
                continue;
            }
            for (JsonElement element : defs.getAsJsonArray("ui_defs")) {
                if (paths.size() >= 512) {
                    break;
                }
                if (!element.isJsonPrimitive()) {
                    continue;
                }
                final String path = element.getAsString();
                if (path.length() <= 256 && path.startsWith("ui/") && path.endsWith(".json") && !path.contains("..")) {
                    paths.add(path);
                }
            }
        }
        for (String path : paths) {
            for (Content content : stack) {
                if (!content.contains(path)) {
                    continue;
                }
                final JsonObject file = read(content, path, Math.min(remaining, 1 << 20));
                if (file != null) {
                    remaining -= content.get(path).length;
                    this.parse(file, controls, path.equals("ui/server_form.json"));
                }
                break; // A higher priority file shadows this path even if its syntax is unsupported.
            }
        }
        // Resolve panel@namespace.template after all referenced definitions are loaded.
        for (var entry : controls.entrySet()) {
            final String key = entry.getKey();
            final int at = key.indexOf('@');
            if (at < 0) {
                continue;
            }
            final JsonObject template = controls.get(key.substring(at + 1));
            if (template == null) {
                continue;
            }
            final Matcher format = TEMPLATE.matcher(string(template, "$update_string"));
            if (!format.matches()) {
                continue;
            }
            final String id = string(entry.getValue(), format.group(2));
            if (!id.isEmpty() && id.length() <= 48) {
                this.panels.add(format.group(1) + id + format.group(3));
            }
        }
        this.messages.removeIf(prefix -> this.hiddenFragments.stream().noneMatch(prefix::startsWith)
                && this.hiddenPrefixes.stream().noneMatch(prefix::startsWith));
    }

    private static JsonObject read(final Content content, final String path, final int limit) {
        final byte[] bytes = content.get(path);
        if (bytes == null || bytes.length > limit) {
            return null;
        }
        try {
            return content.getJson(path);
        } catch (final RuntimeException unsupported) {
            return null; // Optional UI declarations do not determine pack validity.
        }
    }

    static String string(final JsonObject obj, final String key) {
        final JsonElement value = obj.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private void parse(final JsonObject file, final Map<String, JsonObject> controls, final boolean serverForm) {
        final FormDefinitions.Layout layout = new FormDefinitions.Layout(serverForm);
        final Set<String> selectors = new LinkedHashSet<>();
        final Map<String, Field> fields = new LinkedHashMap<>();
        for (var entry : file.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            final JsonObject control = entry.getValue().getAsJsonObject();
            final String key = entry.getKey().split("@", 2)[0];
            if (controls.size() < 4096 && (control.has("$update_string") || entry.getKey().contains("@"))) {
                controls.putIfAbsent(string(file, "namespace") + "." + entry.getKey(), control);
            }
            final List<JsonObject> nodes = new ArrayList<>();
            collect(control, nodes, 0);
            layout.read(nodes);
            final Set<String> rowNames = aliases(nodes, "#player_name_sidebar");
            final Set<String> objectiveNames = aliases(nodes, "#objective_sidebar_name");
            final Set<String> titles = aliases(nodes, "#hud_title_text_string");
            if (key.equals("hud_title_text")) {
                titles.add("$title_text");
            }
            final Set<String> emptyValues = new HashSet<>();
            for (JsonObject node : nodes) {
                final String filter = string(node, "$source_property_name");
                if (filter.contains("#hud_subtitle_text_string") && filter.length() <= 4096 && this.subtitleData.size() < 128) {
                    final Matcher prefix = SUBTITLE.matcher(filter);
                    if (prefix.find() && Integer.parseInt(prefix.group(1)) == prefix.group(2).length()) {
                        this.subtitleData.add(prefix.group(2));
                    }
                }
                final boolean visibility = "#visible".equals(string(node, "target_property_name"));
                final String source = node == control && node.has("ignored") ? string(node, "ignored") : string(node, "source_property_name");
                if (source.isEmpty() || source.length() > 4096) {
                    continue;
                }
                if (!rowNames.isEmpty() && visibility) {
                    final Matcher empty = EXCLUDED.matcher(source);
                    while (empty.find()) {
                        emptyValues.add(empty.group(1));
                    }
                }
                final Matcher match = CONTAINS.matcher(source);
                while (match.find()) {
                    final String property = match.group(1);
                    final String marker = match.group(2);
                    if (objectiveNames.contains(property) && selectors.size() < 64) {
                        selectors.add(marker);
                    }
                    if (fields.size() < 128 && rowNames.contains(property) && marker.length() >= 2 && !marker.startsWith("§")) {
                        fields.putIfAbsent(marker, new Field(key, emptyValues));
                    }
                    if (this.hiddenFragments.size() < 128 && key.equals("hud_title_text") && titles.contains(property) && (visibility || node == control)) {
                        this.hiddenFragments.add(marker);
                    }
                }
                if (key.equals("hud_title_text") && visibility) {
                    final Matcher prefix = PREFIX.matcher(source);
                    while (prefix.find()) {
                        if (this.hiddenPrefixes.size() < 128 && titles.contains(prefix.group(2)) && Integer.parseInt(prefix.group(1)) == prefix.group(3).length()) {
                            this.hiddenPrefixes.add(prefix.group(3));
                        }
                    }
                }
                if ("#text".equals(string(node, "target_property_name")) && source.startsWith("(#")) {
                    final Matcher remove = REMOVE.matcher(source);
                    while (remove.find() && this.messages.size() < 256) {
                        if (!remove.group(1).startsWith("§")) {
                            this.messages.add(remove.group(1));
                        }
                    }
                }
            }
        }
        this.forms.register(layout);
        if (!fields.isEmpty()) {
            for (String selector : selectors) {
                if (this.sidebars.size() < 128) {
                    this.sidebars.putIfAbsent(selector, new Sidebar(selector, Collections.unmodifiableMap(fields)));
                }
            }
        }
    }

    private static void collect(final JsonElement element, final List<JsonObject> nodes, final int depth) {
        if (depth > 48 || nodes.size() >= 8192) {
            return;
        }
        if (element.isJsonObject()) {
            final JsonObject obj = element.getAsJsonObject();
            if (obj.has("$source_property_name") || obj.has("binding_name") || obj.has("source_property_name") || obj.has("ignored")) {
                nodes.add(obj);
            }
            for (var entry : obj.entrySet()) {
                collect(entry.getValue(), nodes, depth + 1);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collect(child, nodes, depth + 1);
            }
        }
    }

    static Set<String> aliases(final List<JsonObject> nodes, final String binding) {
        final Set<String> names = new HashSet<>();
        for (JsonObject node : nodes) {
            if (binding.equals(string(node, "binding_name"))) {
                names.add(binding);
                names.add(string(node, "binding_name_override"));
            }
        }
        return names;
    }

    public FormDefinitions forms() {
        return this.forms;
    }

    public Sidebar sidebar(final String slot, final String name) {
        if (!"sidebar".equals(slot)) {
            return null;
        }
        final String plain = plain(name);
        return this.sidebars.values().stream().filter(s -> plain.contains(s.selector))
                .max(Comparator.comparingInt(s -> s.selector.length())).orElse(null);
    }

    private static String plain(final String text) {
        return FORMATTING.matcher(text).replaceAll("").strip();
    }

    public boolean isSubtitleData(final String text) {
        if (this.subtitleData.isEmpty()) {
            return false;
        }
        final String plain = plain(text);
        return this.subtitleData.stream().anyMatch(plain::startsWith);
    }

    public Title title(final String text) {
        if (this.panels.isEmpty() && this.hiddenFragments.isEmpty() && this.hiddenPrefixes.isEmpty()) {
            return new Title(text, false);
        }
        final String plain = plain(text);
        for (String prefix : this.panels) {
            if (plain.startsWith(prefix)) {
                return prompt(plain.substring(prefix.length()));
            }
        }
        for (String prefix : this.messages) {
            if (plain.startsWith(prefix)) {
                final String message = plain.substring(prefix.length()).strip();
                if (message.isEmpty()) {
                    return null;
                }
                return SEPARATORS.matcher(message).find() || message.length() > 32 ? prompt(message) : new Title(message, false);
            }
        }
        if (this.hiddenFragments.stream().anyMatch(plain::contains) || this.hiddenPrefixes.stream().anyMatch(plain::startsWith)) {
            return null;
        }
        if (!this.panels.isEmpty() && (plain.contains("\n") || plain.contains("\r") || (plain.length() > 32 && SEPARATORS.matcher(plain).find()))) {
            return prompt(plain);
        }
        return new Title(text, false);
    }

    private static Title prompt(final String value) {
        final String message = SEPARATORS.matcher(value.strip()).replaceAll(" • ").strip();
        return message.isBlank() ? null : new Title(message, true);
    }

    private record Field(String control, Set<String> emptyValues) {
    }

    public static final class Sidebar {
        private final String selector;
        private final Map<String, Field> fields;

        private Sidebar(final String selector, final Map<String, Field> fields) {
            this.selector = selector;
            this.fields = fields;
        }

        public String heading() {
            final String name = this.selector.split("[^\\p{L}\\p{N}]+", 2)[0];
            return "§a" + (name.isEmpty() ? "Status" : capitalize(name));
        }

        public String line(final String row) {
            final String plain = plain(row);
            for (var field : this.fields.entrySet()) {
                final int offset = plain.indexOf(field.getKey());
                if (offset < 0) {
                    continue;
                }
                final String value = plain.substring(offset + field.getKey().length()).strip();
                final Matcher label = LABEL.matcher(field.getValue().control);
                if (!label.matches() || INTERNAL.matcher(label.group(1)).find() || value.isEmpty()
                        || field.getValue().emptyValues.contains(value.replace(" ", "")) || value.matches("[0-9]{15,}")) {
                    return null;
                }
                return "§7" + capitalize(label.group(1).replace('_', ' ')) + ": §f" + value;
            }
            return null; // Unbound rows are often identifiers or flags, not labels.
        }

        private static String capitalize(final String word) {
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
    }

    public record Title(String text, boolean actionBar) {
    }

}
