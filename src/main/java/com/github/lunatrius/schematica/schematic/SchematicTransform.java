package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.function.UnaryOperator;

/** Turned and mirrored copies of a schematic. */
public final class SchematicTransform {
    private SchematicTransform() {}

    /** A quarter turn clockwise, seen from above. */
    public static Schematic rotate(final Schematic source) {
        final int length = source.getLength();
        return transform(source, new Schematic(length, source.getHeight(), source.getWidth()),
                pos -> new BlockPos(length - 1 - pos.getZ(), pos.getY(), pos.getX()),
                pos -> new Vec3(length - pos.z, pos.y, pos.x),
                state -> state.rotate(Rotation.CLOCKWISE_90),
                Rotation.CLOCKWISE_90::rotate, yaw -> yaw + 90);
    }

    /** Swaps both ends of a horizontal axis. */
    public static Schematic mirror(final Schematic source, final Direction.Axis axis) {
        final boolean x = axis == Direction.Axis.X;
        final int width = source.getWidth();
        final int length = source.getLength();
        final Mirror mirror = x ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;
        return transform(source, new Schematic(width, source.getHeight(), length),
                pos -> x ? new BlockPos(width - 1 - pos.getX(), pos.getY(), pos.getZ()) : new BlockPos(pos.getX(), pos.getY(), length - 1 - pos.getZ()),
                pos -> x ? new Vec3(width - pos.x, pos.y, pos.z) : new Vec3(pos.x, pos.y, length - pos.z),
                state -> state.mirror(mirror),
                mirror::mirror, yaw -> x ? -yaw : 180 - yaw);
    }

    private static Schematic transform(final Schematic source, final Schematic target, final UnaryOperator<BlockPos> blockPos,
            final UnaryOperator<Vec3> entityPos, final UnaryOperator<BlockState> state, final UnaryOperator<Direction> facing,
            final UnaryOperator<Float> yaw) {
        target.setAuthor(source.getAuthor());
        for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0, source.getWidth() - 1, source.getHeight() - 1, source.getLength() - 1)) {
            final BlockState original = source.getBlockState(pos);
            if (!original.isAir()) {
                target.setBlockState(blockPos.apply(pos), state.apply(original));
            }
        }
        source.getBlockEntities().forEach((pos, original) -> {
            final BlockPos moved = blockPos.apply(pos);
            final CompoundTag tag = original.copy();
            tag.putInt("x", moved.getX());
            tag.putInt("y", moved.getY());
            tag.putInt("z", moved.getZ());
            target.setBlockEntity(moved, tag);
        });
        for (final CompoundTag original : source.getEntities()) {
            final CompoundTag tag = original.copy();
            final ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
            final Vec3 moved = entityPos.apply(new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)));
            final ListTag newPos = new ListTag();
            newPos.add(DoubleTag.valueOf(moved.x));
            newPos.add(DoubleTag.valueOf(moved.y));
            newPos.add(DoubleTag.valueOf(moved.z));
            tag.put("Pos", newPos);
            final ListTag rotation = tag.getList("Rotation", Tag.TAG_FLOAT);
            if (rotation.size() == 2) {
                rotation.set(0, FloatTag.valueOf(yaw.apply(rotation.getFloat(0))));
            }
            if (tag.contains("Facing", Tag.TAG_ANY_NUMERIC)) { // item frames
                tag.putByte("Facing", (byte) facing.apply(Direction.from3DDataValue(tag.getByte("Facing"))).get3DDataValue());
            }
            if (tag.contains("facing", Tag.TAG_ANY_NUMERIC)) { // paintings
                tag.putByte("facing", (byte) facing.apply(Direction.from2DDataValue(tag.getByte("facing"))).get2DDataValue());
            }
            target.addEntity(tag);
        }
        return target;
    }
}
