package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;

/** Turned and mirrored copies of a schematic. */
public final class SchematicTransform {
    private SchematicTransform() {}

    /** A quarter turn clockwise, seen from above. */
    public static Schematic rotate(final Schematic source) {
        final int length = source.getLength();
        return transform(source, new Schematic(length, source.getHeight(), source.getWidth()),
                pos -> new BlockPos(length - 1 - pos.getZ(), pos.getY(), pos.getX()),
                (pos, height) -> new Vec3(length - pos.z, pos.y, pos.x),
                state -> state.rotate(Rotation.CLOCKWISE_90),
                Rotation.CLOCKWISE_90::rotate, yaw -> yaw + 90);
    }

    /**
     * Swaps both ends of an axis. Upside down, blocks without such a version stay upright, and those that would fall off
     * then are left out, so this cannot always be undone by doing it again.
     */
    public static Schematic mirror(final Schematic source, final Direction.Axis axis) {
        if (axis == Direction.Axis.Y) {
            return turnOver(source);
        }
        final boolean x = axis == Direction.Axis.X;
        final int width = source.getWidth();
        final int length = source.getLength();
        final Mirror mirror = x ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;
        return transform(source, new Schematic(width, source.getHeight(), length),
                pos -> x ? new BlockPos(width - 1 - pos.getX(), pos.getY(), pos.getZ()) : new BlockPos(pos.getX(), pos.getY(), length - 1 - pos.getZ()),
                (pos, height) -> x ? new Vec3(width - pos.x, pos.y, pos.z) : new Vec3(pos.x, pos.y, length - pos.z),
                state -> MirroredState.of(state, axis),
                mirror::mirror, yaw -> x ? -yaw : 180 - yaw);
    }

    private static Schematic turnOver(final Schematic source) {
        final int height = source.getHeight();
        final UnaryOperator<BlockPos> place = pos -> new BlockPos(pos.getX(), height - 1 - pos.getY(), pos.getZ());
        final Schematic result = transform(source, new Schematic(source.getWidth(), height, source.getLength()), place,
                // Entities stay upright in the space they took.
                (pos, tall) -> new Vec3(pos.x, height - pos.y - tall, pos.z),
                state -> MirroredState.of(state, Direction.Axis.Y),
                facing -> facing.getAxis() == Direction.Axis.Y ? facing.getOpposite() : facing, yaw -> yaw);
        Supports.removeUnsupported(source, result, place);
        NeighbourConnections.updateHeights(result);
        return result;
    }

    private static Schematic transform(final Schematic source, final Schematic target, final UnaryOperator<BlockPos> blockPos,
            final BiFunction<Vec3, Float, Vec3> entityPos, final UnaryOperator<BlockState> state, final UnaryOperator<Direction> facing,
            final UnaryOperator<Float> yaw) {
        target.setAuthor(source.getAuthor());
        final Map<BlockState, BlockState> states = new IdentityHashMap<>();
        for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0, source.getWidth() - 1, source.getHeight() - 1, source.getLength() - 1)) {
            final BlockState original = source.getBlockState(pos);
            if (!original.isAir()) {
                target.setBlockState(blockPos.apply(pos), states.computeIfAbsent(original, state));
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
            // The position of pictures and frames is their centre, of all others their feet.
            final float tall = tag.contains("TileX") ? 0 : EntityType.by(tag).map(EntityType::getHeight).orElse(0F);
            final Vec3 moved = entityPos.apply(new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)), tall);
            final ListTag newPos = new ListTag();
            newPos.add(DoubleTag.valueOf(moved.x));
            newPos.add(DoubleTag.valueOf(moved.y));
            newPos.add(DoubleTag.valueOf(moved.z));
            tag.put("Pos", newPos);
            final ListTag rotation = tag.getList("Rotation", Tag.TAG_FLOAT);
            if (rotation.size() == 2) {
                rotation.set(0, FloatTag.valueOf(Mth.wrapDegrees(yaw.apply(rotation.getFloat(0)))));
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
