package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.client.AreaSelection.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AreaSelectionTest {
    @AfterEach
    void clear() {
        AreaSelection.clear();
    }

    private static int size(final Direction.Axis axis) {
        final var box = AreaSelection.getBox();
        return axis.choose(box.getXSpan(), box.getYSpan(), box.getZSpan());
    }

    @Test
    void onlyTheFaceMovesWhicheverCornersWereSet() {
        final BlockPos low = new BlockPos(-3, 5, 7);
        final BlockPos high = new BlockPos(1, 8, 12);
        for (int mix = 0; mix < 8; mix++) {
            final BlockPos a = new BlockPos((mix & 1) == 0 ? low.getX() : high.getX(), (mix & 2) == 0 ? low.getY() : high.getY(), (mix & 4) == 0 ? low.getZ() : high.getZ());
            final BlockPos b = low.offset(high).subtract(a);
            for (final Direction face : Direction.values()) {
                for (final int amount : new int[] { 1, -1 }) {
                    AreaSelection.setCorner(Part.CORNER_1, a);
                    AreaSelection.setCorner(Part.CORNER_2, b);
                    AreaSelection.moveFace(face, face, amount);
                    final boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                    final var box = AreaSelection.getBox();
                    assertEquals(positive ? low : low.relative(face, amount), new BlockPos(box.minX(), box.minY(), box.minZ()));
                    assertEquals(positive ? high.relative(face, amount) : high, new BlockPos(box.maxX(), box.maxY(), box.maxZ()));
                }
            }
        }
    }

    @Test
    void shrinksToOneBlockAndGrowsAgain() {
        for (final Direction face : Direction.values()) {
            AreaSelection.setCorner(Part.CORNER_1, BlockPos.ZERO);
            AreaSelection.setCorner(Part.CORNER_2, new BlockPos(2, 2, 2));
            for (int i = 0; i < 5; i++) {
                AreaSelection.moveFace(face, face.getOpposite(), 1);
            }
            assertEquals(1, size(face.getAxis()));
            AreaSelection.moveFace(face, face.getOpposite(), -1);
            assertEquals(2, size(face.getAxis()));
        }
    }
}
