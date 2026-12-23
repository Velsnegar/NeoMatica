package com.github.lunatrius.schematica.client;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The face of a box under the crosshair. From outside it is the face where the line of sight enters, from inside the one
 * where it leaves. {@link AABB#clip} only knows the former.
 *
 * @param face     which side of the box it is
 * @param away     where the box goes when this face is pushed away from the eye
 * @param distance from the eye to the face
 */
record FaceTarget(Direction face, Direction away, double distance) {
    private static final double PARALLEL = 1.0E-7;

    /** Returns null if the line of sight misses the box. */
    @Nullable
    static FaceTarget find(final AABB box, final Vec3 eye, final Vec3 view, final double range) {
        final Vec3 look = view.normalize();
        double enter = Double.NEGATIVE_INFINITY;
        double leave = Double.POSITIVE_INFINITY;
        Direction.Axis enterAxis = null;
        Direction.Axis leaveAxis = null;
        for (final Direction.Axis axis : Direction.Axis.values()) {
            final double start = eye.get(axis);
            final double step = look.get(axis);
            if (Math.abs(step) < PARALLEL) {
                if (start < box.min(axis) || start > box.max(axis)) {
                    return null;
                }
                continue;
            }
            final double toMin = (box.min(axis) - start) / step;
            final double toMax = (box.max(axis) - start) / step;
            if (Math.min(toMin, toMax) > enter) {
                enter = Math.min(toMin, toMax);
                enterAxis = axis;
            }
            if (Math.max(toMin, toMax) < leave) {
                leave = Math.max(toMin, toMax);
                leaveAxis = axis;
            }
        }
        if (enter > leave || leave <= 0) {
            return null;
        }
        final boolean outside = enter >= 0;
        final double distance = outside ? enter : leave;
        final Direction.Axis axis = outside ? enterAxis : leaveAxis;
        if (axis == null || distance > range) {
            return null;
        }
        // Away from the eye is always along the line of sight, whichever side of the face the eye is on.
        final Direction away = Direction.fromAxisAndDirection(axis,
                look.get(axis) > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        return new FaceTarget(outside ? away.getOpposite() : away, away, distance);
    }
}
