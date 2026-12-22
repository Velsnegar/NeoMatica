package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** Copies a part of a world. Must run on the thread that owns the level. */
public final class WorldCapture {
    private WorldCapture() {}

    public static Schematic capture(final Level level, final BoundingBox box, final String author) {
        final BlockPos min = new BlockPos(box.minX(), box.minY(), box.minZ());
        final Schematic schematic = new Schematic(box.getXSpan(), box.getYSpan(), box.getZSpan());
        schematic.setAuthor(author);
        for (final BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            final BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            final BlockPos local = pos.subtract(min);
            schematic.setBlockState(local, state);
            final BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            if (blockEntity != null) {
                schematic.setBlockEntity(local, blockEntity.saveWithId(level.registryAccess()));
            }
        }
        for (final Entity entity : level.getEntities((Entity) null, AABB.of(box), entity -> !(entity instanceof Player))) {
            final CompoundTag tag = new CompoundTag();
            if (entity.save(tag)) {
                final ListTag pos = new ListTag();
                pos.add(DoubleTag.valueOf(entity.getX() - min.getX()));
                pos.add(DoubleTag.valueOf(entity.getY() - min.getY()));
                pos.add(DoubleTag.valueOf(entity.getZ() - min.getZ()));
                tag.put("Pos", pos);
                schematic.addEntity(tag);
            }
        }
        return schematic;
    }
}
