// THIS FILE IS AUTO-GENERATED. DO NOT EDIT!
package net.raphimc.viabedrock.protocol.data.enums.bedrock.generated;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum MusicPlaybackState {

    Local(0),
    Online(1),
    NotFound(2),
    Pending(3),
    ;

    private static final Int2ObjectMap<MusicPlaybackState> BY_VALUE = new Int2ObjectOpenHashMap<>();

    static {
        for (MusicPlaybackState value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static MusicPlaybackState getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static MusicPlaybackState getByValue(final int value, final MusicPlaybackState fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static MusicPlaybackState getByName(final String name) {
        for (MusicPlaybackState value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static MusicPlaybackState getByName(final String name, final MusicPlaybackState fallback) {
        for (MusicPlaybackState value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    private final int value;

    MusicPlaybackState(final MusicPlaybackState value) {
        this(value.value);
    }

    MusicPlaybackState(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
