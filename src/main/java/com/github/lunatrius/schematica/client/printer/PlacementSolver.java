package com.github.lunatrius.schematica.client.printer;

import com.github.lunatrius.schematica.mixin.BlockItemInvoker;
import com.github.lunatrius.schematica.schematic.PrintRules;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds out how to click to get a certain block. Instead of rules for every kind of block, it asks the block itself what
 * each way of looking and clicking would give, which also covers blocks of other mods.
 */
final class PlacementSolver {
    record Look(float yaw, float pitch) {}

    record Solution(Look look, BlockHitResult hit) {}

    private static final double[] HEIGHTS = { 0.25, 0.75 };
    private static final double[] CENTRE = { 0.5 };
    /** Which side of the space is clicked decides where a door has its hinge. */
    private static final double[] SIDES = { 0.25, 0.75 };

    private PlacementSolver() {}

    @Nullable
    static Solution solve(final LocalPlayer player, final BlockPos pos, final BlockState expected, final ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        final BlockState current = player.level().getBlockState(pos);
        // Adding to a block that is there already (slabs, candles, snow...) must get closer to the goal.
        int best = PrintRules.distance(expected, current);
        Solution solution = null;
        final float yaw = player.getYRot();
        final float pitch = player.getXRot();
        try {
            for (final Look look : looks(expected, yaw, pitch)) {
                player.setYRot(look.yaw);
                player.setXRot(look.pitch);
                for (final BlockHitResult hit : hits(pos, expected)) {
                    final BlockPlaceContext context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
                    if (!context.getClickedPos().equals(pos) || !context.canPlace()) {
                        continue;
                    }
                    final BlockState result = ((BlockItemInvoker) item).schematica$getPlacementState(context);
                    if (result == null || !result.is(expected.getBlock()) || PrintRules.isMisplaced(expected, result)) {
                        continue;
                    }
                    final int distance = PrintRules.distance(expected, result);
                    if (distance < best) {
                        best = distance;
                        solution = new Solution(look, hit);
                        if (distance == 0) {
                            return solution;
                        }
                    }
                }
            }
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
        return solution;
    }

    private static List<Look> looks(final BlockState expected, final float yaw, final float pitch) {
        final List<Look> looks = new ArrayList<>();
        looks.add(new Look(yaw, pitch));
        final int turns = expected.hasProperty(BlockStateProperties.ROTATION_16) ? 16 : 4;
        for (final float up : new float[] { 0, 80, -80 }) {
            for (int i = 0; i < turns; i++) {
                looks.add(new Look(i * 360F / turns, up));
            }
        }
        return looks;
    }

    private static List<BlockHitResult> hits(final BlockPos pos, final BlockState expected) {
        final List<BlockHitResult> hits = new ArrayList<>();
        final double[] sides = expected.hasProperty(BlockStateProperties.DOOR_HINGE) ? SIDES : CENTRE;
        for (final Direction face : Direction.values()) {
            for (final double y : HEIGHTS) {
                for (final double x : sides) {
                    for (final double z : sides) {
                        final Vec3 inside = new Vec3(
                                face.getAxis() == Direction.Axis.X ? Math.max(0, face.getStepX()) : x,
                                face.getAxis() == Direction.Axis.Y ? Math.max(0, face.getStepY()) : y,
                                face.getAxis() == Direction.Axis.Z ? Math.max(0, face.getStepZ()) : z);
                        hits.add(new BlockHitResult(Vec3.atLowerCornerOf(pos).add(inside), face, pos, false));
                    }
                }
            }
        }
        return hits;
    }
}
