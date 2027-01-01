/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2027 RK_01/RaphiMC and contributors
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.api.chunk.datapalette;

import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.api.minecraft.chunks.ChunkSection;
import com.viaversion.viaversion.libs.fastutil.ints.IntArrayList;
import com.viaversion.viaversion.libs.fastutil.ints.IntList;
import com.viaversion.viaversion.libs.fastutil.objects.Object2IntFunction;
import net.raphimc.viabedrock.api.chunk.bitarray.BitArray;
import net.raphimc.viabedrock.api.chunk.bitarray.BitArrayVersion;

import java.util.List;

public class BedrockDataPalette implements DefaultedDataPalette {

    private final IntList palette;
    private BitArray bitArray;

    private List<Tag> persistentPalette;

    public BedrockDataPalette() {
        this(BitArrayVersion.V2);
    }

    public BedrockDataPalette(final BitArrayVersion version) {
        this.palette = new IntArrayList(version.getEntriesPerWord());
        this.bitArray = version.createArray(ChunkSection.SIZE);
    }

    public BedrockDataPalette(final IntList palette, final BitArray bitArray) {
        this.palette = palette;
        this.bitArray = bitArray;
    }

    public BedrockDataPalette(final List<Tag> persistentPalette, final BitArray bitArray) {
        this.palette = new IntArrayList(persistentPalette.size());
        this.bitArray = bitArray;
        this.persistentPalette = persistentPalette;
    }

    @Override
    public int index(final int x, final int y, final int z) {
        return (x << 8) + (z << 4) + y;
    }

    @Override
    public int idAt(final int sectionCoordinate) {
        this.checkPersistentIds();
        return this.palette.getInt(this.bitArray.get(sectionCoordinate));
    }

    @Override
    public void setIdAt(final int sectionCoordinate, final int id) {
        this.checkPersistentIds();
        int index = this.palette.indexOf(id);
        if (index == -1) {
            index = this.palette.size();
            this.addId(id);
        }
        this.bitArray.set(sectionCoordinate, index);
    }

    @Override
    public int idByIndex(final int index) {
        this.checkPersistentIds();
        return this.palette.getInt(index);
    }

    @Override
    public void setIdByIndex(final int index, final int id) {
        this.checkPersistentIds();
        this.palette.set(index, id);
    }

    @Override
    public int paletteIndexAt(final int packedCoordinate) {
        return this.bitArray.get(packedCoordinate);
    }

    @Override
    public void setPaletteIndexAt(final int sectionCoordinate, final int index) {
        this.bitArray.set(sectionCoordinate, index);
    }

    @Override
    public void addId(final int id) {
        this.checkPersistentIds();
        this.palette.add(id);

        final BitArrayVersion currentVersion = this.bitArray.getVersion();
        if (this.palette.size() >= currentVersion.getMaxEntryValue()) {
            final BitArrayVersion nextVersion = currentVersion.getNext();
            if (nextVersion != null) {
                final BitArray newBitArray = nextVersion.createArray(this.bitArray.size());
                for (int i = 0; i < this.bitArray.size(); i++) {
                    newBitArray.set(i, this.bitArray.get(i));
                }
                this.bitArray = newBitArray;
            }
        }
    }

    @Override
    public int size() {
        if (!this.usesPersistentIds()) {
            return this.palette.size();
        } else {
            return this.persistentPalette.size();
        }
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    public BedrockDataPalette copy() {
        return new BedrockDataPalette(new IntArrayList(this.palette), this.bitArray.copy());
    }

    public BitArray getBitArray() {
        return this.bitArray;
    }

    public boolean usesPersistentIds() {
        return this.persistentPalette != null;
    }

    public List<Tag> getPersistentPalette() {
        return this.persistentPalette;
    }

    public void resolvePersistentIds(final Object2IntFunction<Tag> persistentToRuntimeId) {
        if (this.usesPersistentIds()) {
            this.palette.clear();
            for (Tag tag : this.persistentPalette) {
                this.palette.add(persistentToRuntimeId.getInt(tag));
            }
            this.persistentPalette = null;
        }
    }

    private void checkPersistentIds() {
        if (this.usesPersistentIds()) {
            throw new IllegalStateException("Persistent IDs need to be resolved before performing this operation");
        }
    }

    @Override
    public String toString() {
        return "BedrockDataPalette{"
            + "palette=" + this.palette
            + ", bitArray=" + this.bitArray
            + ", persistentPalette=" + this.persistentPalette
            + '}';
    }

}
