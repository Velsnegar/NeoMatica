package com.github.lunatrius.schematica.schematic;

import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Set;

/** Compares blocks the way the original mod did with metadata, which held no neighbour-dependent details. */
public final class BlockComparison {
    /** Computed by the game from the surroundings, so the player cannot choose them. */
    private static final Set<Property<?>> DERIVED = Set.of(
            BlockStateProperties.STAIRS_SHAPE, BlockStateProperties.DISTANCE, BlockStateProperties.PERSISTENT,
            BlockStateProperties.SNOWY, BlockStateProperties.NOTEBLOCK_INSTRUMENT, BlockStateProperties.IN_WALL);
    /** Real choices on vines or mushroom blocks, but derived on blocks that connect to their neighbours. */
    private static final Set<String> CONNECTIONS = Set.of("north", "south", "east", "west", "up", "down");

    private BlockComparison() {}

    public static boolean matches(final BlockState expected, final BlockState actual) {
        if (expected == actual) {
            return true;
        }
        if (!expected.is(actual.getBlock())) {
            return false;
        }
        for (final Property<?> property : expected.getProperties()) {
            if (isDerived(expected, property)) {
                continue;
            }
            if (!expected.getValue(property).equals(actual.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    static boolean isDerived(final BlockState state, final Property<?> property) {
        return DERIVED.contains(property) || CONNECTIONS.contains(property.getName()) && connectsToNeighbours(state);
    }

    private static boolean connectsToNeighbours(final BlockState state) {
        return state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock
                || state.getBlock() instanceof RedStoneWireBlock || state.getBlock() instanceof TripWireBlock
                || state.getBlock() instanceof FireBlock || state.getBlock() instanceof ChorusPlantBlock;
    }
}
