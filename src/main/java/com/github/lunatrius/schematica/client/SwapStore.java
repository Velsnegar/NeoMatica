package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.schematic.BlockSwaps;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.loading.FMLPaths;

import java.util.Map;
import java.util.TreeMap;

/** Remembers which blocks the player exchanged in which schematic. */
final class SwapStore {
    private static final JsonStore<TreeMap<String, String>> STORE = new JsonStore<>(
            FMLPaths.CONFIGDIR.get().resolve("schematica-swaps.json"), new TypeToken<>() {});

    private SwapStore() {}

    static Map<String, Block> read(final String schematic) {
        final Map<String, Block> swaps = new TreeMap<>();
        final Map<String, String> saved = STORE.read().get(schematic);
        if (saved != null) {
            saved.forEach((source, target) -> {
                final ResourceLocation id = target == null ? null : ResourceLocation.tryParse(target);
                // The mod of the replacement may be gone by now.
                if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                    swaps.put(source, BuiltInRegistries.BLOCK.get(id));
                }
            });
        }
        return swaps;
    }

    static void write(final String schematic, final Map<String, Block> swaps) {
        final TreeMap<String, String> saved = new TreeMap<>();
        swaps.forEach((source, target) -> saved.put(source, BlockSwaps.id(target)));
        STORE.change(all -> {
            if (saved.isEmpty()) {
                all.remove(schematic);
            } else {
                all.put(schematic, saved);
            }
        });
    }
}
