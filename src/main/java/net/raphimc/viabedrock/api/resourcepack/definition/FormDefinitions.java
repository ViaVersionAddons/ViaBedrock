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

import com.viaversion.viaversion.libs.gson.JsonObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.raphimc.viabedrock.api.resourcepack.definition.HudDefinitions.aliases;
import static net.raphimc.viabedrock.api.resourcepack.definition.HudDefinitions.string;

/** Decode literal formatting instructions from the active pack's action form bindings. */
public final class FormDefinitions {

    private static final Pattern PROPERTY = Pattern.compile("#[a-zA-Z0-9_]+");
    private static final Pattern SUBTRACT = Pattern.compile("-\\s*'([^']{1,64})'");
    private static final Pattern MARKER = Pattern.compile("[&@#!%~][a-zA-Z][a-zA-Z0-9_./:+-]{1,62}(?![a-zA-Z0-9_./:+-])");
    private static final Pattern FORMAT = Pattern.compile("§.");
    private static final Pattern PADDING = Pattern.compile("`{3,}");
    private final Map<String, Layout> titles = new HashMap<>();
    private final Map<String, Layout> buttons = new HashMap<>();

    void register(final Layout layout) {
        // Other screens also bind #title_text. A title alone cannot identify a form.
        if (!layout.form) {
            return;
        }
        // Keep markers local to the UI file which declared them. A visible title
        // may be localized or absent, in which case only a tagged button opts in.
        for (String marker : layout.titles) {
            if (this.titles.size() < 512) {
                this.titles.putIfAbsent(marker, layout);
            }
        }
        for (String marker : layout.buttons) {
            if (this.buttons.size() < 1024) {
                this.buttons.putIfAbsent(marker, layout);
            }
        }
    }

    public Layout forTitle(final String title) {
        return find(this.titles, title);
    }

    public String button(final Layout layout, final String text) {
        final Layout active = layout != null ? layout : find(this.buttons, text);
        return active == null ? text : active.clean(text, false);
    }

    private static Layout find(final Map<String, Layout> layouts, final String text) {
        if (layouts.isEmpty()) {
            return null;
        }
        final Matcher matcher = MARKER.matcher(text);
        while (matcher.find()) {
            final Layout layout = layouts.get(matcher.group());
            if (layout != null) {
                return layout;
            }
        }
        return null;
    }

    public static final class Layout {
        private final Set<String> titles = new HashSet<>();
        private final Set<String> buttons = new HashSet<>();
        private boolean form;
        private boolean padded;

        Layout(final boolean serverForm) {
            this.form = serverForm;
        }

        void read(final List<JsonObject> nodes) {
            if (nodes.isEmpty()) {
                return;
            }
            final Set<String> titleNames = aliases(nodes, "#title_text");
            final Set<String> buttonNames = aliases(nodes, "#form_button_text");
            if (!buttonNames.isEmpty()) {
                this.form = true;
            }
            for (JsonObject node : nodes) {
                final String source = string(node, "source_property_name");
                if (source.isEmpty() || source.length() > 4096 || source.indexOf('-') < 0) {
                    continue;
                }
                final Matcher property = PROPERTY.matcher(source);
                if (!property.find()) {
                    continue;
                }
                final String name = property.group();
                final boolean title = name.equals("#title_text") || name.equals("#form_title") || titleNames.contains(name);
                if (!title && !name.equals("#form_button_text") && !buttonNames.contains(name)) {
                    continue;
                }
                if (!title || name.equals("#form_title")) {
                    this.form = true;
                }
                final Set<String> markers = title ? this.titles : this.buttons;
                final Matcher minus = SUBTRACT.matcher(source);
                while (minus.find() && markers.size() < 128) {
                    final String literal = minus.group(1);
                    if (MARKER.matcher(literal).matches()) {
                        markers.add(literal);
                    }
                    if (!title && literal.equals("`")) {
                        this.padded = true;
                    }
                }
            }
        }

        public String title(final String text) {
            return this.clean(text, true);
        }

        private String clean(final String text, final boolean title) {
            final Set<String> markers = title ? this.titles : this.buttons;
            final Matcher matcher = MARKER.matcher(text);
            final StringBuilder label = new StringBuilder();
            String first = null;
            while (matcher.find()) {
                if (!markers.contains(matcher.group())) {
                    continue;
                }
                if (first == null) {
                    first = matcher.group();
                }
                matcher.appendReplacement(label, "");
            }
            matcher.appendTail(label);
            String plain = label.toString();
            if (!title && this.padded && plain.indexOf('`') >= 0) {
                final StringBuilder joined = new StringBuilder();
                for (String field : PADDING.split(plain)) {
                    final String part = field.replace("`", "").strip();
                    if (part.isEmpty()) {
                        continue;
                    }
                    if (!joined.isEmpty()) {
                        joined.append(" · ");
                    }
                    joined.append(part);
                }
                plain = joined.toString();
            }
            if (first == null) {
                return plain;
            }
            return FORMAT.matcher(plain).replaceAll("").isBlank() ? plain + this.fallback(first, title) : plain.strip();
        }

        // A Java dialog still needs a readable name for an icon-only action.
        private String fallback(final String marker, final boolean title) {
            final int split = marker.lastIndexOf('_');
            if (!title && split > 1) {
                final String stem = marker.substring(0, split);
                if (this.buttons.contains(stem + "_empty") && this.buttons.contains(stem + "_selected")
                        && (marker.endsWith("_empty") || marker.endsWith("_selected"))) {
                    final String item = stem.substring(Math.max(1, stem.lastIndexOf('_') + 1));
                    if (!item.isBlank()) {
                        return (marker.endsWith("_empty") ? "Add " : "Remove ") + item;
                    }
                }
            }
            final StringBuilder label = new StringBuilder();
            for (String word : marker.substring(1).split("[_./:+-]+")) {
                if (word.isEmpty()) {
                    continue;
                }
                if (!label.isEmpty()) {
                    label.append(' ');
                }
                label.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
            return label.toString();
        }
    }

}
