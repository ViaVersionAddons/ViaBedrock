// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum StringAttributeOperation {

    OVERRIDE(0),
    ;

    private static final Int2ObjectMap<StringAttributeOperation> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (StringAttributeOperation value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static StringAttributeOperation getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static StringAttributeOperation getByValue(final int value, final StringAttributeOperation fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static StringAttributeOperation getByName(final String name) {
        for (StringAttributeOperation value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static StringAttributeOperation getByName(final String name, final StringAttributeOperation fallback) {
        for (StringAttributeOperation value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    StringAttributeOperation(final StringAttributeOperation value) {
        this(value.value);
    }

    StringAttributeOperation(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
