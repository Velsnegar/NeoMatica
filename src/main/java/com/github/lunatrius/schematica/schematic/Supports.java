package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.DirtPathBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.UnaryOperator;

/** Finds blocks that lost what they stood on or hung from, by asking the blocks themselves. */
final class Supports {
    private final Schematic schematic;
    private final LevelAccessor level;
    /** Whether the last question was about a place outside, where anything could be. */
    private boolean lookedOutside;

    private Supports(final Schematic schematic) {
        this.schematic = schematic;
        this.level = NeighbourConnections.view(schematic, () -> this.lookedOutside = true);
    }

    /**
     * Takes out of the changed schematic what would fall off. What was already floating in the source may stay.
     *
     * @param origin where a block of the changed schematic was in the source
     */
    static void removeUnsupported(final Schematic source, final Schematic changed, final UnaryOperator<BlockPos> origin) {
        final Supports before = new Supports(source);
        final Supports now = new Supports(changed);
        final Deque<BlockPos> removed = new ArrayDeque<>();
        for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0, changed.getWidth() - 1, changed.getHeight() - 1, changed.getLength() - 1)) {
            check(before, now, pos, origin, removed);
        }
        while (!removed.isEmpty()) {
            final BlockPos pos = removed.remove();
            for (final Direction direction : Direction.values()) {
                check(before, now, pos.relative(direction), origin, removed);
            }
        }
    }

    private static void check(final Supports before, final Supports now, final BlockPos pos, final UnaryOperator<BlockPos> origin, final Deque<BlockPos> removed) {
        if (now.falls(pos) && !before.falls(origin.apply(pos))) {
            now.schematic.remove(pos);
            removed.add(pos.immutable());
        }
    }

    private boolean falls(final BlockPos pos) {
        final BlockState state = this.schematic.getBlockState(pos);
        // These two only turn into dirt under a solid block.
        if (state.isAir() || state.getBlock() instanceof FarmBlock || state.getBlock() instanceof DirtPathBlock) {
            return false;
        }
        this.lookedOutside = false;
        try {
            return !state.canSurvive(this.level, pos) && !this.lookedOutside;
        } catch (final RuntimeException e) {
            return false; // a block of a mod that needs a real world to tell
        }
    }
}
