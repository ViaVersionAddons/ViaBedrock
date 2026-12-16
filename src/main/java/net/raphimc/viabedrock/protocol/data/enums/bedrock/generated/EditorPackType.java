// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum EditorPackType {

    None(0),
    Core(1),
    Annotation(2),
    ;

    private static final Int2ObjectMap<EditorPackType> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (EditorPackType value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static EditorPackType getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static EditorPackType getByValue(final int value, final EditorPackType fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static EditorPackType getByName(final String name) {
        for (EditorPackType value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static EditorPackType getByName(final String name, final EditorPackType fallback) {
        for (EditorPackType value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    EditorPackType(final EditorPackType value) {
        this(value.value);
    }

    EditorPackType(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
