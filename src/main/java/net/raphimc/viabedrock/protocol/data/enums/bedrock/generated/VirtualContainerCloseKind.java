// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum VirtualContainerCloseKind {

    Request(0),
    Closed(1),
    Confirmed(2),
    ;

    private static final Int2ObjectMap<VirtualContainerCloseKind> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (VirtualContainerCloseKind value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static VirtualContainerCloseKind getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static VirtualContainerCloseKind getByValue(final int value, final VirtualContainerCloseKind fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static VirtualContainerCloseKind getByName(final String name) {
        for (VirtualContainerCloseKind value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static VirtualContainerCloseKind getByName(final String name, final VirtualContainerCloseKind fallback) {
        for (VirtualContainerCloseKind value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    VirtualContainerCloseKind(final VirtualContainerCloseKind value) {
        this(value.value);
    }

    VirtualContainerCloseKind(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
