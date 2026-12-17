// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum VirtualContainerCloseCause {

    Unknown(0),
    UserClosed(1),
    ServerRequested(2),
    UserBusy(3),
    ClientNotReady(4),
    InvalidContents(5),
    UiCreationFailed(6),
    UiCancelled(7),
    ;

    private static final Int2ObjectMap<VirtualContainerCloseCause> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (VirtualContainerCloseCause value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static VirtualContainerCloseCause getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static VirtualContainerCloseCause getByValue(final int value, final VirtualContainerCloseCause fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static VirtualContainerCloseCause getByName(final String name) {
        for (VirtualContainerCloseCause value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static VirtualContainerCloseCause getByName(final String name, final VirtualContainerCloseCause fallback) {
        for (VirtualContainerCloseCause value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    VirtualContainerCloseCause(final VirtualContainerCloseCause value) {
        this(value.value);
    }

    VirtualContainerCloseCause(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
