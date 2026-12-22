package com.github.lunatrius.schematica.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;

/** The part of the world to save, between two corners. */
public final class AreaSelection {
    public enum Part { WHOLE, CORNER_1, CORNER_2 }

    @Nullable
    private static BlockPos corner1;
    @Nullable
    private static BlockPos corner2;
    /** What the scroll wheel moves. */
    private static Part selected = Part.WHOLE;

    private AreaSelection() {}

    @Nullable
    public static BlockPos getCorner(final Part corner) {
        return corner == Part.CORNER_1 ? corner1 : corner2;
    }

    public static void setCorner(final Part corner, final BlockPos pos) {
        if (corner == Part.CORNER_1) {
            corner1 = pos.immutable();
        } else {
            corner2 = pos.immutable();
        }
    }

    public static Part getSelected() {
        return selected;
    }

    public static void select(final Part part) {
        selected = part;
    }

    /** Null until both corners are set. */
    @Nullable
    public static BoundingBox getBox() {
        return corner1 == null || corner2 == null ? null : BoundingBox.fromCorners(corner1, corner2);
    }

    public static void nudge(final Direction direction, final int amount) {
        if (selected != Part.CORNER_2 && corner1 != null) {
            corner1 = corner1.relative(direction, amount);
        }
        if (selected != Part.CORNER_1 && corner2 != null) {
            corner2 = corner2.relative(direction, amount);
        }
    }

    public static void clear() {
        corner1 = null;
        corner2 = null;
        selected = Part.WHOLE;
    }
}
