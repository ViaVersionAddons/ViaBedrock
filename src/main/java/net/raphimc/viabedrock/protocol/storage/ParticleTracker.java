/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StorableObject;

import java.util.HashSet;
import java.util.Set;

public final class ParticleTracker implements StorableObject {

    private final Set<String> warned = new HashSet<>();
    private long windowStart;
    private int decorations;

    // Limit only decorative aliases. Preserve vanilla effects and gameplay cues.
    public boolean allowDecoration(final long now) {
        if (this.decorations == 0 || now - this.windowStart >= 50_000_000L) {
            this.windowStart = now;
            this.decorations = 0;
        }
        if (this.decorations >= 3) {
            return false;
        }
        this.decorations++;
        return true;
    }

    public boolean firstUnknown(final String identifier) {
        return identifier.length() <= 256 && this.warned.size() < 64 && this.warned.add(identifier);
    }

}
