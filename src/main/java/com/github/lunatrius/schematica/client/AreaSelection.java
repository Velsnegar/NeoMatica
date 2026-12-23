package com.github.lunatrius.schematica.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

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

    /** The box whose faces the wheel moves: the area, or only the chosen corner. Null if that is not set. */
    @Nullable
    public static AABB getTargetBox() {
        if (selected == Part.WHOLE && getBox() != null) {
            return AABB.of(getBox());
        }
        final BlockPos corner = selected == Part.WHOLE && corner1 != null ? corner1 : getCorner(selected);
        return corner == null ? null : new AABB(corner);
    }

    /**
     * Moves one face of {@link #getTargetBox}. The area grows or shrinks with it, down to one block; a corner moves as it is.
     */
    static void moveFace(final Direction face, final Direction direction, final int amount) {
        if (corner1 == null || corner2 == null) {
            if (corner1 != null) {
                corner1 = corner1.relative(direction, amount);
            } else if (corner2 != null) {
                corner2 = corner2.relative(direction, amount);
            }
            return;
        }
        Part moved = selected;
        if (moved == Part.WHOLE) {
            // The corner that lies on this face.
            final int ahead = (corner1.get(face.getAxis()) - corner2.get(face.getAxis())) * face.getAxisDirection().getStep();
            final boolean shrinks = (direction == face ? amount : -amount) < 0;
            if (ahead == 0 && shrinks) {
                return;
            }
            moved = ahead > 0 ? Part.CORNER_1 : Part.CORNER_2;
        }
        setCorner(moved, getCorner(moved).relative(direction, amount));
    }

    public static void clear() {
        corner1 = null;
        corner2 = null;
        selected = Part.WHOLE;
    }
}
