// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum SctpRecoveryProfile {

    Default(0),
    Balanced(2),
    Fast(1),
    ;

    private static final Int2ObjectMap<SctpRecoveryProfile> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (SctpRecoveryProfile value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static SctpRecoveryProfile getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static SctpRecoveryProfile getByValue(final int value, final SctpRecoveryProfile fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static SctpRecoveryProfile getByName(final String name) {
        for (SctpRecoveryProfile value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static SctpRecoveryProfile getByName(final String name, final SctpRecoveryProfile fallback) {
        for (SctpRecoveryProfile value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    SctpRecoveryProfile(final SctpRecoveryProfile value) {
        this(value.value);
    }

    SctpRecoveryProfile(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
