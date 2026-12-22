package com.github.lunatrius.schematica.client.printer;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.client.LayerMode;
import com.github.lunatrius.schematica.client.Materials;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.config.ClientConfig;
import com.github.lunatrius.schematica.schematic.BlockComparison;
import com.github.lunatrius.schematica.schematic.PrintRules;
import com.github.lunatrius.schematica.schematic.Schematic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;
import java.util.stream.Collectors;

/** Builds everything at once. Only for the player's own world, where the game itself runs the server. */
final class CreativePaste {
    private CreativePaste() {}

    static boolean isPossible() {
        final Minecraft minecraft = Minecraft.getInstance();
        return minecraft.getSingleplayerServer() != null && minecraft.player != null && minecraft.player.getAbilities().instabuild;
    }

    static void start(final Placement placement) {
        final Minecraft minecraft = Minecraft.getInstance();
        final IntegratedServer server = minecraft.getSingleplayerServer();
        final ServerLevel level = server.getLevel(minecraft.level.dimension());
        // Copied, because the server runs on another thread.
        final Schematic schematic = placement.getSchematic();
        final BlockPos origin = placement.getOrigin();
        final LayerMode layerMode = placement.getLayerMode();
        final int layer = placement.getLayer();
        final boolean replace = ClientConfig.DESTROY_BLOCKS.get();
        final Set<Item> ignored = placement.getMaterials().getItems().stream()
                .filter(item -> placement.getMaterials().has(Materials.Mark.IGNORED, item)).collect(Collectors.toSet());
        server.submit(() -> paste(level, schematic, origin, layerMode, layer, replace, ignored)).whenCompleteAsync((result, error) -> {
            if (error != null) {
                Schematica.LOGGER.error("Printing failed", error);
            }
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(error != null ? Component.translatable("schematica.message.printFailed")
                        : Component.translatable("schematica.message.printPasted", result.placed, result.blocked), false);
            }
        }, minecraft);
    }

    private record Result(int placed, int blocked) {}

    private static Result paste(final ServerLevel level, final Schematic schematic, final BlockPos origin, final LayerMode layerMode,
            final int layer, final boolean replace, final Set<Item> ignored) {
        int placed = 0;
        int blocked = 0;
        for (final BlockPos local : BlockPos.betweenClosed(0, 0, 0, schematic.getWidth() - 1, schematic.getHeight() - 1, schematic.getLength() - 1)) {
            final BlockPos pos = local.offset(origin);
            final BlockState expected = schematic.getBlockState(local);
            if (!layerMode.shows(local.getY(), layer) || level.isOutsideBuildHeight(pos) || expected.isAir() && !replace) {
                continue;
            }
            final BlockState current = level.getBlockState(pos);
            if (BlockComparison.matches(expected, current) || PrintRules.cost(expected).keySet().stream().anyMatch(ignored::contains)) {
                continue;
            }
            if (!replace && !current.canBeReplaced()) {
                blocked++;
                continue;
            }
            Clearable.tryClear(level.getBlockEntity(pos));
            // The states are complete, so neighbours must not change them or let them drop while half is missing.
            level.setBlock(pos, expected, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            placed++;
            final CompoundTag tag = schematic.getBlockEntities().get(local);
            final BlockEntity blockEntity = tag == null ? null : level.getBlockEntity(pos);
            if (blockEntity != null) {
                blockEntity.loadWithComponents(tag, level.registryAccess());
                blockEntity.setChanged();
                level.sendBlockUpdated(pos, expected, expected, Block.UPDATE_CLIENTS);
            }
        }
        // Without new blocks this is a repeated print, which would only double the entities.
        if (placed > 0 && layerMode == LayerMode.ALL) {
            for (final CompoundTag original : schematic.getEntities()) {
                addEntity(level, original.copy(), origin);
            }
        }
        return new Result(placed, blocked);
    }

    private static void addEntity(final ServerLevel level, final CompoundTag tag, final BlockPos origin) {
        final ListTag local = tag.getList("Pos", Tag.TAG_DOUBLE);
        final double x = local.getDouble(0) + origin.getX();
        final double y = local.getDouble(1) + origin.getY();
        final double z = local.getDouble(2) + origin.getZ();
        tag.remove("UUID");
        tag.remove("Pos");
        if (tag.contains("TileX")) {
            final BlockPos tile = BlockPos.containing(x, y, z);
            tag.putInt("TileX", tile.getX());
            tag.putInt("TileY", tile.getY());
            tag.putInt("TileZ", tile.getZ());
            final ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(x));
            pos.add(DoubleTag.valueOf(y));
            pos.add(DoubleTag.valueOf(z));
            tag.put("Pos", pos);
        }
        EntityType.create(tag, level).ifPresent(entity -> {
            if (!tag.contains("TileX")) {
                entity.moveTo(x, y, z, entity.getYRot(), entity.getXRot());
            }
            level.addFreshEntityWithPassengers(entity);
        });
    }
}
