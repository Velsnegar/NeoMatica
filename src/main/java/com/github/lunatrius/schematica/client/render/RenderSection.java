package com.github.lunatrius.schematica.client.render;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.client.Chunks;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.config.ClientConfig;
import com.github.lunatrius.schematica.schematic.BlockComparison;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The meshes for one 16x16x16 piece of the schematic. */
final class RenderSection implements AutoCloseable {
    private static final int SIZE = 16;
    /** Reused between sections; all building happens on the render thread. */
    private static final Map<RenderType, ByteBufferBuilder> BLOCK_BUFFERS = new HashMap<>();
    private static final ByteBufferBuilder OVERLAY_BUFFER = new ByteBufferBuilder(1 << 16);
    /** Blocks whose models failed, so that they are tried and logged only once. */
    private static final Set<Block> BROKEN = new HashSet<>();

    private enum Difference {
        /** Purple: in the world, but the schematic has air. */
        EXTRA(0x3FBF00BF),
        /** Red: a different block. */
        WRONG_BLOCK(0x3FFF0000),
        /** Orange: the right block in the wrong state. */
        WRONG_STATE(0x3FBF5F00),
        /** Blue: still to be placed. */
        MISSING(0x3F00BFFF);

        final int color;

        Difference(final int color) {
            this.color = color;
        }
    }

    /** Position inside the schematic, so that moving the schematic keeps the sections. */
    private final BlockPos local;
    BlockPos origin;
    AABB bounds;
    /** Where the section was when its block entities were created. */
    BlockPos builtOrigin;
    final Map<RenderType, VertexBuffer> layers = new HashMap<>();
    final List<BlockEntity> blockEntities = new ArrayList<>();
    @Nullable
    VertexBuffer overlay;
    boolean blocksDirty = true;
    boolean overlayDirty = true;

    RenderSection(final BlockPos local, final BlockPos placement) {
        this.local = local;
        this.builtOrigin = local.offset(placement);
        refresh(placement);
    }

    static void forgetBrokenModels() {
        BROKEN.clear();
    }

    /** Marks everything for rebuilding. Until then the old meshes are drawn, at the new place. */
    void refresh(final BlockPos placement) {
        this.blocksDirty = true;
        this.overlayDirty = true;
        this.origin = this.local.offset(placement);
        this.bounds = new AABB(this.origin).expandTowards(SIZE - 1, SIZE - 1, SIZE - 1).inflate(0.5);
    }

    void buildBlocks(final SchematicView view) {
        closeBlocks();
        this.blocksDirty = false;
        this.builtOrigin = this.origin;

        final BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        final Map<RenderType, BufferBuilder> builders = new HashMap<>();
        final RandomSource random = RandomSource.create();
        final PoseStack pose = new PoseStack();
        ModelBlockRenderer.enableCaching();
        try {
            for (final BlockPos pos : BlockPos.betweenClosed(this.origin, this.origin.offset(SIZE - 1, SIZE - 1, SIZE - 1))) {
                final BlockState state = view.getBlockState(pos);
                if (state.isAir() || BROKEN.contains(state.getBlock())) {
                    continue;
                }
                final int x = pos.getX() - this.origin.getX();
                final int y = pos.getY() - this.origin.getY();
                final int z = pos.getZ() - this.origin.getZ();
                final FluidState fluid = state.getFluidState();
                pose.pushPose();
                try {
                    if (!fluid.isEmpty()) {
                        // Liquids are always drawn at their place in a world chunk section.
                        final VertexConsumer consumer = new OffsetVertexConsumer(builder(builders, ItemBlockRenderTypes.getRenderLayer(fluid)),
                                x - (pos.getX() & 15), y - (pos.getY() & 15), z - (pos.getZ() & 15));
                        dispatcher.renderLiquid(pos, view, consumer, state, fluid);
                    }
                    if (state.getRenderShape() == RenderShape.MODEL) {
                        final BakedModel model = dispatcher.getBlockModel(state);
                        final ModelData data = model.getModelData(view, pos, state, ModelData.EMPTY);
                        random.setSeed(state.getSeed(pos));
                        pose.translate(x, y, z);
                        for (final RenderType type : model.getRenderTypes(state, random, data)) {
                            dispatcher.renderBatched(state, pos, view, pose, builder(builders, type), true, random, data, type);
                        }
                    }
                } catch (final RuntimeException e) {
                    // Models of other mods may expect a real world around them. Leave the block out instead of crashing.
                    BROKEN.add(state.getBlock());
                    Schematica.LOGGER.error("Cannot preview {}", state, e);
                } finally {
                    pose.popPose();
                }
                if (state.hasBlockEntity()) {
                    addBlockEntity(view, pos.immutable(), state);
                }
            }
        } finally {
            ModelBlockRenderer.clearCache();
            builders.forEach((type, builder) -> {
                try {
                    final VertexBuffer buffer = upload(builder.build());
                    if (buffer != null) {
                        this.layers.put(type, buffer);
                    }
                } catch (final IllegalStateException e) {
                    // A broken model stopped in the middle of a vertex. The rest of this buffer is of no use.
                    Schematica.LOGGER.error("Cannot build a part of the preview", e);
                    BLOCK_BUFFERS.remove(type).close();
                }
            });
        }
    }

    private static BufferBuilder builder(final Map<RenderType, BufferBuilder> builders, final RenderType type) {
        return builders.computeIfAbsent(type, key -> new BufferBuilder(
                BLOCK_BUFFERS.computeIfAbsent(key, k -> new ByteBufferBuilder(1 << 18)), VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK));
    }

    private void addBlockEntity(final SchematicView view, final BlockPos pos, final BlockState state) {
        try {
            final ClientLevel level = view.level();
            final CompoundTag tag = view.placement().getSchematic().getBlockEntities().get(pos.subtract(view.placement().getOrigin()));
            BlockEntity blockEntity = tag == null ? null : BlockEntity.loadStatic(pos, state, tag, level.registryAccess());
            if (blockEntity == null && state.getBlock() instanceof EntityBlock block) {
                blockEntity = block.newBlockEntity(pos, state);
            }
            if (blockEntity != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity) != null) {
                blockEntity.setLevel(level);
                this.blockEntities.add(blockEntity);
            }
        } catch (final RuntimeException e) {
            Schematica.LOGGER.error("Cannot preview the block entity of {}", state, e);
        }
    }

    void buildOverlay(final SchematicView view) {
        closeOverlay();
        this.overlayDirty = false;
        if (!ClientConfig.HIGHLIGHT.get() && !ClientConfig.HIGHLIGHT_AIR.get()) {
            return;
        }

        // One block of padding on every side, so that faces between equal blocks can be left out.
        final int padded = SIZE + 2;
        final Difference[] differences = new Difference[padded * padded * padded];
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < padded; y++) {
            for (int z = 0; z < padded; z++) {
                for (int x = 0; x < padded; x++) {
                    pos.setWithOffset(this.origin, x - 1, y - 1, z - 1);
                    differences[x + (z + y * padded) * padded] = compare(view, pos);
                }
            }
        }

        final BufferBuilder builder = new BufferBuilder(OVERLAY_BUFFER, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        final float delta = ClientConfig.BLOCK_DELTA.get().floatValue();
        for (int y = 1; y <= SIZE; y++) {
            for (int z = 1; z <= SIZE; z++) {
                for (int x = 1; x <= SIZE; x++) {
                    final Difference difference = differences[x + (z + y * padded) * padded];
                    if (difference == null) {
                        continue;
                    }
                    for (final Direction side : Direction.values()) {
                        final int neighbour = x + side.getStepX() + (z + side.getStepZ() + (y + side.getStepY()) * padded) * padded;
                        if (differences[neighbour] != difference) {
                            addFace(builder, side, x - 1, y - 1, z - 1, delta, difference.color);
                        }
                    }
                }
            }
        }
        this.overlay = upload(builder.build());
    }

    @Nullable
    private static Difference compare(final SchematicView view, final BlockPos pos) {
        final Placement placement = view.placement();
        final BlockPos local = pos.subtract(placement.getOrigin());
        if (!placement.getSchematic().isInside(local) || !placement.showsLayer(local.getY())
                || !Chunks.isLoaded(view.level(), pos.getX() >> 4, pos.getZ() >> 4)) {
            return null;
        }
        final BlockState expected = placement.getSchematic().getBlockState(local);
        final BlockState actual = view.level().getBlockState(pos);
        final boolean actualAir = actual.isAir() || ClientConfig.isExtraAirBlock(actual.getBlock());
        if (expected.isAir()) {
            return !actualAir && ClientConfig.HIGHLIGHT_AIR.get() ? Difference.EXTRA : null;
        }
        if (!ClientConfig.HIGHLIGHT.get() || BlockComparison.matches(expected, actual)) {
            return null;
        }
        if (actualAir) {
            return Difference.MISSING;
        }
        return expected.is(actual.getBlock()) ? Difference.WRONG_STATE : Difference.WRONG_BLOCK;
    }

    private static void addFace(final VertexConsumer out, final Direction side, final int x, final int y, final int z, final float delta, final int color) {
        final float x0 = x - delta;
        final float y0 = y - delta;
        final float z0 = z - delta;
        final float x1 = x + 1 + delta;
        final float y1 = y + 1 + delta;
        final float z1 = z + 1 + delta;
        switch (side) {
            case DOWN -> quad(out, color, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
            case UP -> quad(out, color, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            case NORTH -> quad(out, color, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
            case SOUTH -> quad(out, color, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            case WEST -> quad(out, color, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            case EAST -> quad(out, color, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        }
    }

    private static void quad(final VertexConsumer out, final int color, final float... v) {
        for (int i = 0; i < v.length; i += 3) {
            out.addVertex(v[i], v[i + 1], v[i + 2]).setColor(color);
        }
    }

    @Nullable
    private static VertexBuffer upload(@Nullable final MeshData mesh) {
        if (mesh == null) {
            return null;
        }
        final VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        return buffer;
    }

    private void closeBlocks() {
        this.layers.values().forEach(VertexBuffer::close);
        this.layers.clear();
        this.blockEntities.clear();
    }

    private void closeOverlay() {
        if (this.overlay != null) {
            this.overlay.close();
            this.overlay = null;
        }
    }

    @Override
    public void close() {
        closeBlocks();
        closeOverlay();
    }
}
