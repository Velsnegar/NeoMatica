package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.schematic.BlockSwaps;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Remembers which blocks the player exchanged in which schematic. */
final class SwapStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("schematica-swaps.json");
    private static final TypeToken<TreeMap<String, TreeMap<String, String>>> FILE_TYPE = new TypeToken<>() {};

    private SwapStore() {}

    static Map<String, Block> read(final String schematic) {
        final Map<String, Block> swaps = new TreeMap<>();
        final Map<String, String> saved = readFile().get(schematic);
        if (saved != null) {
            saved.forEach((source, target) -> {
                final ResourceLocation id = ResourceLocation.tryParse(target);
                // The mod of the replacement may be gone by now.
                if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                    swaps.put(source, BuiltInRegistries.BLOCK.get(id));
                }
            });
        }
        return swaps;
    }

    static void write(final String schematic, final Map<String, Block> swaps) {
        final TreeMap<String, TreeMap<String, String>> all = readFile();
        final TreeMap<String, String> saved = new TreeMap<>();
        swaps.forEach((source, target) -> saved.put(source, BlockSwaps.id(target)));
        if (saved.isEmpty()) {
            all.remove(schematic);
        } else {
            all.put(schematic, saved);
        }
        try {
            Files.writeString(FILE, GSON.toJson(all, FILE_TYPE.getType()));
        } catch (final IOException e) {
            Schematica.LOGGER.error("Cannot save the exchanged blocks", e);
        }
    }

    private static TreeMap<String, TreeMap<String, String>> readFile() {
        try {
            if (Files.exists(FILE)) {
                final TreeMap<String, TreeMap<String, String>> all = GSON.fromJson(Files.readString(FILE), FILE_TYPE);
                if (all != null) {
                    return all;
                }
            }
        } catch (final IOException | JsonParseException e) {
            Schematica.LOGGER.error("Cannot read the exchanged blocks", e);
        }
        return new TreeMap<>();
    }
}
