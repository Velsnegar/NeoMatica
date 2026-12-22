package com.github.lunatrius.schematica.schematic;

import com.github.lunatrius.schematica.Schematica;
import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The MCEdit/Schematica format (.schematic), with numeric block IDs from Minecraft 1.12 and older. Read only: it cannot
 * describe newer blocks.
 *
 * <p>Some old blocks keep part of their state in the block entity (beds, heads, banners) or in a neighbour (doors, tall
 * plants), so IDs cannot be converted one by one. Instead the blocks are wrapped in 1.12 chunks and passed through the
 * game's own chunk upgrade.
 */
final class LegacySchematicFormat {
    /** Before every block entity rename; the format does not say which version wrote it. */
    private static final int OLDEST_VERSION = 99;
    /** Minecraft 1.12.2. */
    private static final int LEGACY_VERSION = 1343;
    /** Just after "the flattening" replaced numeric IDs with palettes. */
    private static final int FLATTENED_VERSION = 1452;
    private static final int VANILLA_IDS = 256;

    private LegacySchematicFormat() {}

    static LoadedSchematic read(final CompoundTag tag, final DataFixer fixer) throws IOException {
        final int width = tag.getShort("Width");
        final int height = tag.getShort("Height");
        final int length = tag.getShort("Length");
        final int volume = Schematic.volume(width, height, length);
        final int[] ids = readIds(tag, volume);
        final byte[] metadata = tag.getByteArray("Data");
        if (metadata.length < volume) {
            throw new IOException("Expected " + volume + " metadata values, found " + metadata.length);
        }

        final Schematic schematic = new Schematic(width, height, length);
        final Map<String, Integer> unknown = new TreeMap<>();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // Modded blocks: the game cannot upgrade them, but SchematicaMapping gives us their names.
        final Map<Integer, String> modded = readModdedNames(tag);
        for (int i = 0; i < volume; i++) {
            if (ids[i] < VANILLA_IDS && !modded.containsKey(ids[i])) {
                continue;
            }
            final String name = modded.getOrDefault(ids[i], "#" + ids[i]);
            final ResourceLocation id = ResourceLocation.tryParse(name);
            if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                pos.set(i % width, i / width / length, i / width % length);
                schematic.setBlockState(pos, BuiltInRegistries.BLOCK.get(id).defaultBlockState());
            } else {
                unknown.merge(name, 1, Integer::sum);
            }
            ids[i] = 0;
        }

        final Map<Long, ListTag> blockEntities = readBlockEntities(tag, fixer);
        final Map<Tag, BlockState> stateCache = new HashMap<>();
        for (int baseY = 0; baseY < height; baseY += 256) {
            for (int chunkX = 0; chunkX << 4 < width; chunkX++) {
                for (int chunkZ = 0; chunkZ << 4 < length; chunkZ++) {
                    final ListTag tiles = blockEntities.getOrDefault(chunkKey(chunkX, baseY >> 8, chunkZ), new ListTag());
                    final CompoundTag level = upgradeChunk(fixer, schematic, ids, metadata, chunkX, baseY, chunkZ, tiles);
                    copyBlocks(fixer, schematic, level, chunkX, baseY, chunkZ, stateCache);
                    copyBlockEntities(fixer, schematic, level, baseY);
                }
            }
        }

        NeighbourConnections.apply(schematic);

        final ListTag entities = tag.getList("Entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            final CompoundTag entity = update(fixer, References.ENTITY, entities.getCompound(i),
                    versionOf(entities.getCompound(i)), currentVersion());
            if (entity != null) {
                schematic.addEntity(entity);
            }
        }
        return new LoadedSchematic(schematic, unknown);
    }

    private static int[] readIds(final CompoundTag tag, final int volume) throws IOException {
        final byte[] low = tag.getByteArray("Blocks");
        if (low.length < volume) {
            throw new IOException("Expected " + volume + " blocks, found " + low.length);
        }
        final byte[] nibbles = tag.getByteArray("AddBlocks");
        final byte[] bytes = tag.getByteArray("Add");
        final int[] ids = new int[volume];
        for (int i = 0; i < volume; i++) {
            int high = 0;
            if (i >> 1 < nibbles.length) {
                high = (i & 1) == 0 ? nibbles[i >> 1] >> 4 & 0xF : nibbles[i >> 1] & 0xF;
            } else if (nibbles.length == 0 && i < bytes.length) {
                high = bytes[i] & 0xFF;
            }
            ids[i] = high << 8 | low[i] & 0xFF;
        }
        return ids;
    }

    private static Map<Integer, String> readModdedNames(final CompoundTag tag) {
        final Map<Integer, String> names = new HashMap<>();
        final CompoundTag mapping = tag.getCompound("SchematicaMapping");
        for (final String name : mapping.getAllKeys()) {
            if (!name.startsWith("minecraft:")) {
                names.put(mapping.getShort(name) & 0xFFFF, name);
            }
        }
        return names;
    }

    private static Map<Long, ListTag> readBlockEntities(final CompoundTag tag, final DataFixer fixer) {
        final Map<Long, ListTag> byChunk = new HashMap<>();
        final ListTag list = tag.getList("TileEntities", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag original = list.getCompound(i);
            final CompoundTag tile = update(fixer, References.BLOCK_ENTITY, original, versionOf(original), LEGACY_VERSION);
            if (tile != null) {
                final int y = tile.getInt("y");
                tile.putInt("y", y & 255);
                byChunk.computeIfAbsent(chunkKey(tile.getInt("x") >> 4, y >> 8, tile.getInt("z") >> 4), key -> new ListTag()).add(tile);
            }
        }
        return byChunk;
    }

    /** Namespaced IDs appeared in 1.11, together with the last big rename. */
    private static int versionOf(final CompoundTag tag) {
        return tag.getString("id").indexOf(':') >= 0 ? LEGACY_VERSION : OLDEST_VERSION;
    }

    private static long chunkKey(final int x, final int y, final int z) {
        return BlockPos.asLong(x, y, z);
    }

    private static CompoundTag upgradeChunk(final DataFixer fixer, final Schematic schematic, final int[] ids, final byte[] metadata,
            final int chunkX, final int baseY, final int chunkZ, final ListTag tiles) {
        final int width = schematic.getWidth();
        final int length = schematic.getLength();
        final ListTag sections = new ListTag();
        for (int sectionY = 0; sectionY < 16 && baseY + (sectionY << 4) < schematic.getHeight(); sectionY++) {
            final byte[] blocks = new byte[4096];
            final byte[] data = new byte[2048];
            for (int i = 0; i < 4096; i++) {
                final int x = (chunkX << 4) + (i & 15);
                final int y = baseY + (sectionY << 4) + (i >> 8);
                final int z = (chunkZ << 4) + (i >> 4 & 15);
                if (x < width && y < schematic.getHeight() && z < length) {
                    final int source = x + (y * length + z) * width;
                    blocks[i] = (byte) ids[source];
                    data[i >> 1] |= (byte) ((metadata[source] & 0xF) << ((i & 1) << 2));
                }
            }
            final CompoundTag section = new CompoundTag();
            section.putByte("Y", (byte) sectionY);
            section.putByteArray("Blocks", blocks);
            section.putByteArray("Data", data);
            sections.add(section);
        }

        final CompoundTag level = new CompoundTag();
        level.putInt("xPos", chunkX);
        level.putInt("zPos", chunkZ);
        level.put("Sections", sections);
        level.put("TileEntities", tiles);
        level.put("Entities", new ListTag());
        final CompoundTag chunk = new CompoundTag();
        chunk.put("Level", level);
        return DataFixTypes.CHUNK.update(fixer, chunk, LEGACY_VERSION, FLATTENED_VERSION).getCompound("Level");
    }

    private static void copyBlocks(final DataFixer fixer, final Schematic schematic, final CompoundTag level,
            final int chunkX, final int baseY, final int chunkZ, final Map<Tag, BlockState> cache) {
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final ListTag sections = level.getList("Sections", Tag.TAG_COMPOUND);
        for (int s = 0; s < sections.size(); s++) {
            final CompoundTag section = sections.getCompound(s);
            final ListTag palette = section.getList("Palette", Tag.TAG_COMPOUND);
            final BlockState[] states = new BlockState[palette.size()];
            for (int i = 0; i < states.length; i++) {
                states[i] = cache.computeIfAbsent(palette.get(i), entry -> toBlockState(fixer, (CompoundTag) entry));
            }
            final long[] packed = section.getLongArray("BlockStates");
            final int bits = packed.length / 64;
            for (int i = 0; i < 4096; i++) {
                final BlockState state = states[unpack(packed, bits, i)];
                if (!state.isAir()) {
                    pos.set((chunkX << 4) + (i & 15), baseY + (section.getByte("Y") << 4) + (i >> 8), (chunkZ << 4) + (i >> 4 & 15));
                    schematic.setBlockState(pos, state);
                }
            }
        }
    }

    /** Until 1.16 the packed values could span two longs. */
    private static int unpack(final long[] packed, final int bits, final int index) {
        final int bit = index * bits;
        final int offset = bit & 63;
        long value = packed[bit >> 6] >>> offset;
        if (offset + bits > 64) {
            value |= packed[(bit >> 6) + 1] << 64 - offset;
        }
        return (int) (value & (1L << bits) - 1);
    }

    private static BlockState toBlockState(final DataFixer fixer, final CompoundTag entry) {
        final Tag updated = fixer.update(References.BLOCK_STATE, new Dynamic<Tag>(NbtOps.INSTANCE, entry),
                FLATTENED_VERSION, currentVersion()).getValue();
        return NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) updated);
    }

    private static void copyBlockEntities(final DataFixer fixer, final Schematic schematic, final CompoundTag level, final int baseY) {
        final ListTag tiles = level.getList("TileEntities", Tag.TAG_COMPOUND);
        for (int i = 0; i < tiles.size(); i++) {
            final CompoundTag tile = update(fixer, References.BLOCK_ENTITY, tiles.getCompound(i), FLATTENED_VERSION, currentVersion());
            if (tile != null) {
                tile.putInt("y", tile.getInt("y") + baseY);
                final BlockPos pos = new BlockPos(tile.getInt("x"), tile.getInt("y"), tile.getInt("z"));
                if (schematic.getBlockState(pos).hasBlockEntity()) {
                    schematic.setBlockEntity(pos, tile);
                }
            }
        }
    }

    /** One broken chest should not make the whole schematic unreadable, so failures only skip the tag. */
    private static CompoundTag update(final DataFixer fixer, final DSL.TypeReference type, final CompoundTag tag, final int from, final int to) {
        try {
            return (CompoundTag) fixer.update(type, new Dynamic<Tag>(NbtOps.INSTANCE, tag.copy()), from, to).getValue();
        } catch (final RuntimeException e) {
            Schematica.LOGGER.error("Skipping {} that could not be upgraded: {}", type.typeName(), tag.getString("id"), e);
            return null;
        }
    }

    private static int currentVersion() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }
}
