package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A block of the world kept in memory. Block entities and entities stay as NBT in the current data version, with
 * positions relative to the schematic, until something needs a live instance.
 */
public class Schematic {
    private final int width;
    private final int height;
    private final int length;
    private final BlockState[] blocks;
    private final Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
    private final List<CompoundTag> entities = new ArrayList<>();
    private String author = "";

    public Schematic(final int width, final int height, final int length) {
        this.width = width;
        this.height = height;
        this.length = length;
        this.blocks = new BlockState[volume(width, height, length)];
        Arrays.fill(this.blocks, Blocks.AIR.defaultBlockState());
    }

    static int volume(final int width, final int height, final int length) {
        if (width <= 0 || height <= 0 || length <= 0) {
            throw new IllegalArgumentException("Invalid schematic size " + width + "x" + height + "x" + length);
        }
        return Math.multiplyExact(Math.multiplyExact(width, height), length);
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public int getLength() {
        return this.length;
    }

    public Vec3i getSize() {
        return new Vec3i(this.width, this.height, this.length);
    }

    public boolean isInside(final BlockPos pos) {
        return pos.getX() >= 0 && pos.getX() < this.width
                && pos.getY() >= 0 && pos.getY() < this.height
                && pos.getZ() >= 0 && pos.getZ() < this.length;
    }

    private int index(final BlockPos pos) {
        return pos.getX() + (pos.getY() * this.length + pos.getZ()) * this.width;
    }

    public BlockState getBlockState(final BlockPos pos) {
        return isInside(pos) ? this.blocks[index(pos)] : Blocks.AIR.defaultBlockState();
    }

    public boolean setBlockState(final BlockPos pos, final BlockState state) {
        if (!isInside(pos)) {
            return false;
        }
        this.blocks[index(pos)] = state;
        return true;
    }

    public int countBlocks() {
        int count = 0;
        for (final BlockState state : this.blocks) {
            if (!state.isAir()) {
                count++;
            }
        }
        return count;
    }

    /** How often each state is used. */
    public Map<BlockState, Integer> countStates() {
        final Map<BlockState, Integer> counts = new IdentityHashMap<>();
        int start = 0;
        for (int i = 1; i <= this.blocks.length; i++) {
            if (i == this.blocks.length || this.blocks[i] != this.blocks[start]) {
                counts.merge(this.blocks[start], i - start, Integer::sum);
                start = i;
            }
        }
        return counts;
    }

    public Map<BlockPos, CompoundTag> getBlockEntities() {
        return Collections.unmodifiableMap(this.blockEntities);
    }

    public void setBlockEntity(final BlockPos pos, final CompoundTag tag) {
        if (isInside(pos)) {
            this.blockEntities.put(pos.immutable(), tag);
        }
    }

    /** For the readers: skips what could not be upgraded and what belongs to a block that does not exist here. */
    void addUpgradedBlockEntity(final BlockPos pos, @Nullable final CompoundTag tag) {
        if (tag != null && getBlockState(pos).hasBlockEntity()) {
            tag.putInt("x", pos.getX());
            tag.putInt("y", pos.getY());
            tag.putInt("z", pos.getZ());
            setBlockEntity(pos, tag);
        }
    }

    public List<CompoundTag> getEntities() {
        return Collections.unmodifiableList(this.entities);
    }

    public void addEntity(final CompoundTag tag) {
        this.entities.add(tag);
    }

    public String getAuthor() {
        return this.author;
    }

    public void setAuthor(final String author) {
        this.author = author;
    }
}
