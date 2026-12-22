package com.github.lunatrius.schematica.client.render;

import com.github.lunatrius.schematica.client.Placement;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;

/** The visible part of a placed schematic, in world coordinates and always fully lit. */
public record SchematicView(ClientLevel level, Placement placement) implements BlockAndTintGetter {
    @Override
    public BlockState getBlockState(final BlockPos pos) {
        final BlockPos local = pos.subtract(this.placement.getOrigin());
        return this.placement.showsLayer(local.getY())
                ? this.placement.getSchematic().getBlockState(local)
                : Blocks.AIR.defaultBlockState();
    }

    @Override
    public FluidState getFluidState(final BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(final BlockPos pos) {
        return null;
    }

    @Override
    public float getShade(final Direction direction, final boolean shade) {
        return this.level.getShade(direction, shade);
    }

    @Override
    public int getBlockTint(final BlockPos pos, final ColorResolver resolver) {
        return this.level.getBlockTint(pos, resolver);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return this.level.getLightEngine();
    }

    @Override
    public int getBrightness(final LightLayer type, final BlockPos pos) {
        return type == LightLayer.SKY ? 15 : 0;
    }

    @Override
    public int getRawBrightness(final BlockPos pos, final int amount) {
        return 15;
    }

    @Override
    public int getHeight() {
        return this.level.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return this.level.getMinBuildHeight();
    }
}
