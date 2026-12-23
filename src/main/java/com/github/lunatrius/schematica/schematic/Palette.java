package com.github.lunatrius.schematica.schematic;

import com.mojang.datafixers.DataFixer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/** The numbered block states of a file, and how often blocks that do not exist in this game were asked for. */
final class Palette {
    private final BlockState[] states;
    /** Null for blocks that exist. */
    private final String[] unknownNames;
    private final int[] unknownCounts;

    /** @param entries block states in the form the game saves them, with "Name" and "Properties" */
    Palette(final ListTag entries, final DataFixer fixer, final int version) {
        this.states = new BlockState[entries.size()];
        this.unknownNames = new String[entries.size()];
        this.unknownCounts = new int[entries.size()];
        for (int i = 0; i < this.states.length; i++) {
            final CompoundTag original = entries.getCompound(i);
            final CompoundTag upgraded = Upgrade.toCurrent(fixer, References.BLOCK_STATE, original, version);
            final CompoundTag entry = upgraded == null ? original : upgraded;
            final ResourceLocation id = ResourceLocation.tryParse(entry.getString("Name"));
            if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                this.states[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
            } else {
                this.states[i] = Blocks.AIR.defaultBlockState();
                this.unknownNames[i] = entry.getString("Name");
            }
        }
    }

    int size() {
        return this.states.length;
    }

    /** The state to place for one block of the file. */
    BlockState use(final int index) throws IOException {
        if (index < 0 || index >= this.states.length) {
            throw new IOException("Block state " + index + " is not in the palette");
        }
        if (this.unknownNames[index] != null) {
            this.unknownCounts[index]++;
        }
        return this.states[index];
    }

    void addUnknownTo(final Map<String, Integer> unknown) {
        for (int i = 0; i < this.states.length; i++) {
            if (this.unknownCounts[i] > 0) {
                unknown.merge(this.unknownNames[i], this.unknownCounts[i], Integer::sum);
            }
        }
    }

    Map<String, Integer> unknown() {
        final Map<String, Integer> unknown = new TreeMap<>();
        addUnknownTo(unknown);
        return unknown;
    }
}
