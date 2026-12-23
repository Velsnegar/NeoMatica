package com.github.lunatrius.schematica.schematic;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Exchanges one kind of block for another, including blocks of mods that are not installed. */
public final class BlockSwaps {
    /** Blocks that are made of two halves can only take the place of others like them. */
    public enum Halves { NONE, TALL, BED }

    /** @param block null if it does not exist in this game */
    public record Source(String id, @Nullable Block block, int count, Halves halves) {
        public boolean accepts(final Block target) {
            final Halves needed = BlockSwaps.halves(target.defaultBlockState());
            return needed == Halves.NONE || needed == this.halves;
        }
    }

    private BlockSwaps() {}

    public static String id(final Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    /** The kinds of blocks in a schematic as it was loaded: first those that do not exist, then by amount. */
    public static List<Source> list(final Schematic schematic) {
        final Map<Block, Integer> known = new IdentityHashMap<>();
        schematic.countStates().forEach((state, count) -> known.merge(state.getBlock(), count, Integer::sum));
        final Map<String, Integer> unknown = new HashMap<>();
        final Map<String, Halves> halves = new HashMap<>();
        for (final CompoundTag entry : schematic.getUnknownBlocks().values()) {
            if (unknown.merge(entry.getString("Name"), 1, Integer::sum) == 1) {
                halves.put(entry.getString("Name"), halves(entry.getCompound("Properties")));
            }
        }

        final List<Source> sources = new ArrayList<>();
        unknown.forEach((name, count) -> sources.add(new Source(name, null, count, halves.get(name))));
        known.forEach((block, count) -> {
            if (!block.defaultBlockState().isAir()) {
                sources.add(new Source(id(block), block, count, halves(block.defaultBlockState())));
            }
        });
        sources.sort((a, b) -> {
            if ((a.block == null) != (b.block == null)) {
                return a.block == null ? -1 : 1;
            }
            return a.count != b.count ? Integer.compare(b.count, a.count) : a.id.compareTo(b.id);
        });
        return sources;
    }

    private static Halves halves(final BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) ? Halves.TALL
                : state.hasProperty(BlockStateProperties.BED_PART) ? Halves.BED : Halves.NONE;
    }

    private static Halves halves(final CompoundTag properties) {
        return switch (properties.getString("half")) {
            case "lower", "upper" -> Halves.TALL;
            default -> switch (properties.getString("part")) {
                case "head", "foot" -> Halves.BED;
                default -> Halves.NONE;
            };
        };
    }

    /** A copy with the blocks exchanged, or the schematic itself if there is nothing to do. */
    public static Schematic apply(final Schematic source, final Map<String, Block> swaps) {
        if (swaps.isEmpty()) {
            return source;
        }
        final Map<Block, Block> byBlock = new IdentityHashMap<>();
        BuiltInRegistries.BLOCK.forEach(block -> {
            final Block target = swaps.get(id(block));
            if (target != null) {
                byBlock.put(block, target);
            }
        });
        final Map<BlockState, BlockState> states = new IdentityHashMap<>();
        for (final BlockState state : source.countStates().keySet()) {
            final Block target = byBlock.get(state.getBlock());
            if (target != null && !state.isAir()) {
                states.put(state, convert(state, target));
            }
        }
        // Many places share one entry.
        final Map<CompoundTag, BlockState> unknown = new IdentityHashMap<>();

        final BitSet changed = new BitSet();
        final Schematic result = source.exchange(states, entry -> unknown.computeIfAbsent(entry, key -> {
            final Block target = swaps.get(key.getString("Name"));
            return target == null ? Blocks.AIR.defaultBlockState() : convert(key, target);
        }), changed);
        NeighbourConnections.reconnect(result, changed);
        return result;
    }

    /** Keeps what both blocks have in common, such as the direction. */
    private static BlockState convert(final BlockState state, final Block target) {
        BlockState result = target.defaultBlockState();
        for (final Property<?> property : state.getProperties()) {
            // By name, because a direction with six choices is not the same property as one with four.
            final Property<?> same = target.getStateDefinition().getProperty(property.getName());
            if (same != null) {
                result = with(result, same, valueName(state, property));
            }
        }
        return lasting(result, state.getBlock() instanceof LeavesBlock);
    }

    private static <T extends Comparable<T>> String valueName(final BlockState state, final Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static <T extends Comparable<T>> BlockState with(final BlockState state, final Property<T> property, final String value) {
        return property.getValue(value).map(parsed -> state.setValue(property, parsed)).orElse(state);
    }

    private static BlockState convert(final CompoundTag entry, final Block target) {
        final CompoundTag renamed = entry.copy();
        renamed.putString("Name", id(target));
        return lasting(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), renamed), false);
    }

    /** Leaves that were something else have no tree, so they would decay. */
    private static BlockState lasting(final BlockState state, final boolean fromLeaves) {
        return !fromLeaves && state.hasProperty(BlockStateProperties.PERSISTENT) ? state.setValue(BlockStateProperties.PERSISTENT, true) : state;
    }

    /** Whether the data of a block still means something to the block that took its place. */
    static boolean fits(final CompoundTag blockEntity, final BlockState state) {
        if (!state.hasBlockEntity()) {
            return false;
        }
        final var id = ResourceLocation.tryParse(blockEntity.getString("id"));
        final var type = id == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id).orElse(null);
        return type != null && type.isValid(state);
    }
}
