package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.client.printer.Printer;
import com.github.lunatrius.schematica.client.render.SchematicRenderer;
import com.github.lunatrius.schematica.config.ServerConfig;
import com.github.lunatrius.schematica.schematic.LoadedSchematic;
import com.github.lunatrius.schematica.schematic.Schematic;
import com.github.lunatrius.schematica.schematic.SchematicReader;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** The schematic the player is working with. Only touched from the client thread. */
public final class ClientSchematic {
    @Nullable
    private static Placement current;
    /** Changes with every load or unload so that a slow, outdated load is dropped. */
    private static int generation;

    private record Result(Map<String, Integer> unknown, int unknownCount, Placement placement, int blocks) {}

    private ClientSchematic() {}

    @Nullable
    public static Placement get() {
        return current;
    }

    public static boolean isLoadAllowed() {
        return !ServerConfig.SPEC.isLoaded() || ServerConfig.LOAD_ENABLED.get();
    }

    public static void unload() {
        generation++;
        current = null;
        Printer.stop();
        SchematicRenderer.rebuild();
    }

    public static void load(final Path path) {
        final Minecraft minecraft = Minecraft.getInstance();
        final String name = path.getFileName().toString();
        if (!isLoadAllowed()) {
            tell(Component.translatable("schematica.message.loadDisabled").withStyle(ChatFormatting.RED));
            return;
        }

        final int ticket = ++generation;
        CompletableFuture.supplyAsync(() -> {
            try {
                final LoadedSchematic loaded = SchematicReader.read(path, minecraft.getFixerUpper());
                // Also prepared here, because it counts every block.
                return new Result(loaded.unknownBlocks(), loaded.unknownBlockCount(), new Placement(name, loaded.schematic()), loaded.schematic().countBlocks());
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Util.ioPool()).whenCompleteAsync((loaded, error) -> {
            if (ticket != generation) {
                return;
            }
            if (error != null) {
                Schematica.LOGGER.error("Failed to read schematic {}", path, error);
                tell(Component.translatable("schematica.message.loadFailed", name).withStyle(ChatFormatting.RED));
            } else {
                finishLoading(name, loaded);
            }
        }, minecraft);
    }

    private static void finishLoading(final String name, final Result result) {
        final Schematic schematic = result.placement.getSchematic();
        Printer.stop();
        current = result.placement;
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            current.moveTo(minecraft.player);
        }
        SchematicRenderer.rebuild();
        Schematica.LOGGER.info("Loaded {} ({}x{}x{}, {} blocks)", name, schematic.getWidth(), schematic.getHeight(), schematic.getLength(), result.blocks);
        tell(Component.translatable("schematica.message.loaded", name,
                schematic.getWidth(), schematic.getHeight(), schematic.getLength(), result.blocks));
        if (!result.unknown.isEmpty()) {
            Schematica.LOGGER.warn("Unknown blocks in {}: {}", name, result.unknown);
            tell(Component.translatable("schematica.message.unknownBlocks", result.unknownCount,
                    String.join(", ", result.unknown.keySet().stream().limit(5).toList())).withStyle(ChatFormatting.YELLOW));
        }
    }

    static void tell(final MutableComponent message) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(message, false);
        }
    }
}
