package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Old versions worked out fence, wall, stair and chest shapes while drawing, so old files do not contain them. The game
 * repairs its own old worlds by updating every block against its neighbours; this does the same inside a schematic.
 */
final class NeighbourConnections {
    private NeighbourConnections() {}

    static void apply(final Schematic schematic) {
        final LevelAccessor level = view(schematic);
        // Walls look at the shape of the wall above, which is only right after a first pass.
        for (int pass = 0; pass < 2; pass++) {
            for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0,
                    schematic.getWidth() - 1, schematic.getHeight() - 1, schematic.getLength() - 1)) {
                final BlockState state = schematic.getBlockState(pos);
                if (state.getBlock() instanceof ChestBlock) {
                    joinChest(schematic, pos, state);
                } else if (isConnecting(state.getBlock())) {
                    connect(schematic, level, pos, state);
                }
            }
        }
    }

    /** Only for the changed blocks and those next to them. */
    static void reconnect(final Schematic schematic, final BitSet changed) {
        if (changed.isEmpty()) {
            return;
        }
        final LevelAccessor level = view(schematic);
        final Map<Block, Boolean> connecting = new IdentityHashMap<>();
        for (int pass = 0; pass < 2; pass++) {
            for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0,
                    schematic.getWidth() - 1, schematic.getHeight() - 1, schematic.getLength() - 1)) {
                final BlockState state = schematic.getBlockState(pos);
                if (connecting.computeIfAbsent(state.getBlock(), NeighbourConnections::isConnecting) && isNear(schematic, changed, pos)) {
                    connect(schematic, level, pos, state);
                }
            }
            if (!connecting.containsValue(true)) {
                return;
            }
        }
    }

    private static boolean isNear(final Schematic schematic, final BitSet changed, final BlockPos pos) {
        if (changed.get(schematic.index(pos))) {
            return true;
        }
        for (final Direction direction : Direction.values()) {
            final BlockPos neighbour = pos.relative(direction);
            if (schematic.isInside(neighbour) && changed.get(schematic.index(neighbour))) {
                return true;
            }
        }
        return false;
    }

    private static void connect(final Schematic schematic, final LevelAccessor level, final BlockPos pos, final BlockState state) {
        BlockState updated = state;
        for (final Direction direction : Direction.values()) {
            final BlockPos neighbour = pos.relative(direction);
            updated = updated.updateShape(direction, schematic.getBlockState(neighbour), level, pos.immutable(), neighbour);
        }
        if (updated.is(state.getBlock())) { // never let an unsupported block pop off
            schematic.setBlockState(pos, updated);
        }
    }

    private static boolean isConnecting(final Block block) {
        return block instanceof CrossCollisionBlock || block instanceof WallBlock || block instanceof FenceGateBlock
                || block instanceof StairBlock || block instanceof RedStoneWireBlock || block instanceof TripWireBlock;
    }

    /** Before 1.13 two equal chests side by side were always one double chest. */
    private static void joinChest(final Schematic schematic, final BlockPos pos, final BlockState state) {
        final BlockState left = state.setValue(ChestBlock.TYPE, ChestType.LEFT);
        final BlockPos otherPos = pos.relative(ChestBlock.getConnectedDirection(left));
        if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE && schematic.getBlockState(otherPos) == state) {
            schematic.setBlockState(pos, left);
            schematic.setBlockState(otherPos, state.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        }
    }

    /** Shape updates only read blocks, so everything else a level can do stays unsupported. */
    private static LevelAccessor view(final Schematic schematic) {
        final InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "getBlockState" -> schematic.getBlockState((BlockPos) args[0]);
            case "getFluidState" -> schematic.getBlockState((BlockPos) args[0]).getFluidState();
            case "getBlockEntity" -> null;
            case "getMinBuildHeight" -> 0;
            case "getHeight" -> schematic.getHeight();
            case "isClientSide" -> true;
            case "scheduleTick" -> null;
            default -> {
                if (method.isDefault()) {
                    yield InvocationHandler.invokeDefault(proxy, method, args);
                }
                throw new UnsupportedOperationException(method.toString());
            }
        };
        return (LevelAccessor) Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(), new Class<?>[] { LevelAccessor.class }, handler);
    }
}
