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
import java.util.concurrent.CompletableFuture;

/** The schematic the player is working with. Only touched from the client thread. */
public final class ClientSchematic {
    @Nullable
    private static Placement current;
    /** Changes with every load or unload so that a slow, outdated load is dropped. */
    private static int generation;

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
                return SchematicReader.read(path, minecraft.getFixerUpper());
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

    private static void finishLoading(final String name, final LoadedSchematic loaded) {
        final Schematic schematic = loaded.schematic();
        Printer.stop();
        current = new Placement(name, schematic);
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            current.moveTo(minecraft.player);
        }
        SchematicRenderer.rebuild();
        Schematica.LOGGER.info("Loaded {} ({}x{}x{}, {} blocks)", name, schematic.getWidth(), schematic.getHeight(), schematic.getLength(), schematic.countBlocks());
        tell(Component.translatable("schematica.message.loaded", name,
                schematic.getWidth(), schematic.getHeight(), schematic.getLength(), schematic.countBlocks()));
        if (!loaded.unknownBlocks().isEmpty()) {
            Schematica.LOGGER.warn("Unknown blocks in {}: {}", name, loaded.unknownBlocks());
            tell(Component.translatable("schematica.message.unknownBlocks", loaded.unknownBlockCount(),
                    String.join(", ", loaded.unknownBlocks().keySet().stream().limit(5).toList())).withStyle(ChatFormatting.YELLOW));
        }
    }

    static void tell(final MutableComponent message) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(message, false);
        }
    }
}
