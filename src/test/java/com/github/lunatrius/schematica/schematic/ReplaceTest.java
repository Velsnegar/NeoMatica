package com.github.lunatrius.schematica.schematic;

import com.github.lunatrius.schematica.schematic.BlockSwaps.Halves;
import com.github.lunatrius.schematica.schematic.BlockSwaps.Source;
import com.github.lunatrius.schematica.schematic.ReplaceMode.Decision;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReplaceTest {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState BRICKS = Blocks.BRICKS.defaultBlockState();
    private static final BlockState TORCH = Blocks.TORCH.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static void check(final BlockState expected, final BlockState current, final Decision keep, final Decision solid, final Decision any, final Decision empty) {
        final Decision[] decisions = { keep, solid, any, empty };
        for (final ReplaceMode mode : ReplaceMode.values()) {
            assertEquals(decisions[mode.ordinal()], mode.decide(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, expected, current, true), mode + ": " + expected + " on " + current);
        }
    }

    @Test
    void modes() {
        check(BRICKS, AIR, Decision.PLACE, Decision.PLACE, Decision.PLACE, Decision.PLACE);
        check(BRICKS, Blocks.WATER.defaultBlockState(), Decision.PLACE, Decision.PLACE, Decision.PLACE, Decision.PLACE);
        check(BRICKS, BRICKS, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING);
        check(BRICKS, TORCH, Decision.REPLACE, Decision.REPLACE, Decision.REPLACE, Decision.REPLACE);
        check(BRICKS, STONE, Decision.BLOCKED, Decision.REPLACE, Decision.REPLACE, Decision.REPLACE);
        check(TORCH, STONE, Decision.BLOCKED, Decision.BLOCKED, Decision.REPLACE, Decision.REPLACE);
        check(AIR, STONE, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING, Decision.REMOVE);
        check(AIR, AIR, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING);
    }

    @Test
    void chestsAreProtected() {
        final BlockState chest = Blocks.CHEST.defaultBlockState();
        check(BRICKS, chest, Decision.BLOCKED, Decision.BLOCKED, Decision.BLOCKED, Decision.BLOCKED);
        check(AIR, chest, Decision.NOTHING, Decision.NOTHING, Decision.NOTHING, Decision.BLOCKED);
        assertEquals(Decision.REPLACE, ReplaceMode.SOLID_WITH_SOLID.decide(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, BRICKS, chest, false));
        assertEquals(Decision.REMOVE, ReplaceMode.SOLID_WITH_EMPTY.decide(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, AIR, chest, false));
    }

    private static CompoundTag unknown(final String name, final String... properties) {
        final CompoundTag entry = new CompoundTag();
        entry.putString("Name", name);
        final CompoundTag tag = new CompoundTag();
        for (int i = 0; i < properties.length; i += 2) {
            tag.putString(properties[i], properties[i + 1]);
        }
        entry.put("Properties", tag);
        return entry;
    }

    @Test
    void swapsKeepWhatBlocksHaveInCommon() {
        final Schematic schematic = new Schematic(3, 1, 1);
        schematic.setBlockState(new BlockPos(0, 0, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.HALF, Half.TOP));
        schematic.setBlockState(new BlockPos(2, 0, 0), STONE);
        final Schematic result = BlockSwaps.apply(schematic, Map.of("minecraft:oak_stairs", Blocks.BRICK_STAIRS));
        final BlockState stairs = result.getBlockState(new BlockPos(0, 0, 0));
        assertTrue(stairs.is(Blocks.BRICK_STAIRS));
        assertEquals(Direction.WEST, stairs.getValue(StairBlock.FACING));
        assertEquals(Half.TOP, stairs.getValue(StairBlock.HALF));
        assertSame(STONE, result.getBlockState(new BlockPos(2, 0, 0)));
        assertTrue(schematic.getBlockState(new BlockPos(0, 0, 0)).is(Blocks.OAK_STAIRS), "the original must not change");
        assertSame(schematic, BlockSwaps.apply(schematic, Map.of()));
    }

    @Test
    void unknownBlocksGetReplacements() {
        final Schematic schematic = new Schematic(3, 2, 1);
        final CompoundTag stairs = unknown("nomod:marble_stairs", "facing", "south", "half", "top", "color", "red");
        schematic.setUnknownBlock(new BlockPos(0, 0, 0), stairs);
        schematic.setUnknownBlock(new BlockPos(1, 0, 0), stairs);
        schematic.setUnknownBlock(new BlockPos(2, 0, 0), unknown("nomod:door", "half", "lower"));
        schematic.setUnknownBlock(new BlockPos(2, 1, 0), unknown("nomod:door", "half", "upper"));
        schematic.setBlockState(new BlockPos(0, 1, 0), STONE);

        final List<Source> sources = BlockSwaps.list(schematic);
        assertEquals(List.of("nomod:door", "nomod:marble_stairs", "minecraft:stone"), sources.stream().map(Source::id).toList());
        assertEquals(Halves.TALL, sources.get(0).halves());
        assertTrue(sources.get(0).accepts(Blocks.OAK_DOOR));
        assertFalse(sources.get(1).accepts(Blocks.OAK_DOOR));
        assertFalse(sources.get(0).accepts(Blocks.RED_BED));
        assertNull(sources.get(1).block());

        final Schematic result = BlockSwaps.apply(schematic, Map.of("nomod:marble_stairs", Blocks.QUARTZ_STAIRS));
        assertEquals(Direction.SOUTH, result.getBlockState(new BlockPos(1, 0, 0)).getValue(StairBlock.FACING));
        assertTrue(result.getBlockState(new BlockPos(0, 0, 0)).is(Blocks.QUARTZ_STAIRS));
        assertTrue(result.getBlockState(new BlockPos(2, 0, 0)).isAir());
        assertEquals(2, result.getUnknownBlocks().size());
        assertEquals(4, schematic.getUnknownBlocks().size());
    }

    @Test
    void swappedPanesConnectAndLeavesStay() {
        final Schematic schematic = new Schematic(3, 1, 1);
        for (int x = 0; x < 3; x++) {
            schematic.setBlockState(new BlockPos(x, 0, 0), STONE);
        }
        final Schematic panes = BlockSwaps.apply(schematic, Map.of("minecraft:stone", Blocks.GLASS_PANE));
        assertTrue(panes.getBlockState(new BlockPos(0, 0, 0)).getValue(IronBarsBlock.EAST));
        assertFalse(panes.getBlockState(new BlockPos(0, 0, 0)).getValue(IronBarsBlock.WEST));
        assertTrue(panes.getBlockState(new BlockPos(1, 0, 0)).getValue(IronBarsBlock.WEST));
        final Schematic leaves = BlockSwaps.apply(schematic, Map.of("minecraft:stone", Blocks.OAK_LEAVES));
        assertTrue(leaves.getBlockState(new BlockPos(0, 0, 0)).getValue(LeavesBlock.PERSISTENT));
    }

    @Test
    void blockDataOnlyStaysWhereItFits() {
        final Schematic schematic = new Schematic(1, 1, 1);
        schematic.setBlockState(BlockPos.ZERO, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST));
        final CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:chest");
        schematic.setBlockEntity(BlockPos.ZERO, tag);
        final Schematic barrel = BlockSwaps.apply(schematic, Map.<String, Block>of("minecraft:chest", Blocks.BARREL));
        assertEquals(Direction.EAST, barrel.getBlockState(BlockPos.ZERO).getValue(BarrelBlock.FACING));
        assertTrue(barrel.getBlockEntities().isEmpty());
        assertTrue(BlockSwaps.apply(schematic, Map.of("minecraft:chest", Blocks.AIR)).getBlockEntities().isEmpty());
        final Schematic stone = BlockSwaps.apply(schematic, Map.of("minecraft:stone", Blocks.DIRT));
        assertEquals(1, stone.getBlockEntities().size());
    }
}
