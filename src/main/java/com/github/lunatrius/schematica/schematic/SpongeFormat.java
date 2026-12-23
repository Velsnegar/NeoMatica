package com.github.lunatrius.schematica.schematic;

import com.mojang.datafixers.DataFixer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.fixes.References;

import javax.annotation.Nullable;
import java.io.IOException;

/** The Sponge format (.schem), versions 1 to 3, as saved by WorldEdit since Minecraft 1.13. Read only. */
final class SpongeFormat {
    private SpongeFormat() {}

    static boolean matches(final CompoundTag tag) {
        return tag.contains("Palette", Tag.TAG_COMPOUND) && tag.contains("BlockData", Tag.TAG_BYTE_ARRAY)
                || tag.getInt("Version") >= 3 && tag.contains("Width", Tag.TAG_ANY_NUMERIC);
    }

    static LoadedSchematic read(final CompoundTag tag, final DataFixer fixer) throws IOException {
        final int version = tag.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? tag.getInt("DataVersion") : Upgrade.DEFAULT_VERSION;
        final int width = tag.getShort("Width") & 0xFFFF;
        final int height = tag.getShort("Height") & 0xFFFF;
        final int length = tag.getShort("Length") & 0xFFFF;
        final Schematic schematic = new Schematic(width, height, length);
        schematic.setAuthor(tag.getCompound("Metadata").getString("Author"));

        // Since version 3 the block data has a compound of its own, and extra data is no longer mixed with position and ID.
        final boolean nested = tag.getInt("Version") >= 3;
        final CompoundTag blocks = nested ? tag.getCompound("Blocks") : tag;
        final Palette palette = new Palette(readPalette(blocks.getCompound("Palette")), fixer, version);
        if (!nested || tag.contains("Blocks", Tag.TAG_COMPOUND)) {
            readBlocks(schematic, palette, blocks.getByteArray(nested ? "Data" : "BlockData"));
        }

        final ListTag blockEntities = blocks.getList(blocks.contains("BlockEntities", Tag.TAG_LIST) ? "BlockEntities" : "TileEntities", Tag.TAG_COMPOUND);
        for (int i = 0; i < blockEntities.size(); i++) {
            final int[] pos = blockEntities.getCompound(i).getIntArray("Pos");
            if (pos.length == 3) {
                schematic.addUpgradedBlockEntity(new BlockPos(pos[0], pos[1], pos[2]),
                        Upgrade.toCurrent(fixer, References.BLOCK_ENTITY, unwrap(blockEntities.getCompound(i), nested), version));
            }
        }

        final int[] offset = tag.getIntArray("Offset");
        final ListTag entities = tag.getList("Entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            final ListTag pos = findPosition(schematic, entities.getCompound(i).getList("Pos", Tag.TAG_DOUBLE), offset);
            final CompoundTag entity = pos == null ? null
                    : Upgrade.toCurrent(fixer, References.ENTITY, unwrap(entities.getCompound(i), nested), version);
            if (entity != null) {
                entity.put("Pos", pos);
                schematic.addEntity(entity);
            }
        }
        return new LoadedSchematic(schematic, palette.unknown());
    }

    /** Turns keys like "minecraft:oak_log[axis=y]" into the form the game saves. */
    private static ListTag readPalette(final CompoundTag palette) throws IOException {
        final CompoundTag[] entries = new CompoundTag[palette.size()];
        for (final String key : palette.getAllKeys()) {
            final int index = palette.getInt(key);
            if (index < 0 || index >= entries.length) {
                throw new IOException("Block state " + index + " is outside of the palette");
            }
            final CompoundTag entry = new CompoundTag();
            final int bracket = key.indexOf('[');
            entry.putString("Name", bracket < 0 ? key : key.substring(0, bracket));
            if (bracket >= 0 && key.endsWith("]")) {
                final CompoundTag properties = new CompoundTag();
                for (final String property : key.substring(bracket + 1, key.length() - 1).split(",")) {
                    final int equals = property.indexOf('=');
                    if (equals > 0) {
                        properties.putString(property.substring(0, equals).trim(), property.substring(equals + 1).trim());
                    }
                }
                entry.put("Properties", properties);
            }
            entries[index] = entry;
        }
        final ListTag list = new ListTag();
        for (final CompoundTag entry : entries) {
            if (entry == null) {
                throw new IOException("The palette uses a number twice");
            }
            list.add(entry);
        }
        return list;
    }

    /** Palette numbers follow each other as varints of 7 bits per byte. */
    private static void readBlocks(final Schematic schematic, final Palette palette, final byte[] data) throws IOException {
        final int width = schematic.getWidth();
        final int length = schematic.getLength();
        final int volume = Schematic.volume(width, schematic.getHeight(), length);
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int read = 0;
        for (int i = 0; i < volume; i++) {
            int value = 0;
            int shift = 0;
            byte next;
            do {
                if (read >= data.length || shift > 28) {
                    throw new IOException("Broken block data at block " + i + " of " + volume);
                }
                next = data[read++];
                value |= (next & 0x7F) << shift;
                shift += 7;
            } while (next < 0);
            pos.set(i % width, i / width / length, i / width % length);
            schematic.setBlockState(pos, palette.use(value));
        }
    }

    private static CompoundTag unwrap(final CompoundTag entry, final boolean nested) {
        final CompoundTag data = nested ? entry.getCompound("Data").copy() : entry.copy();
        data.putString("id", entry.getString("Id"));
        data.remove("Id");
        data.remove("Pos");
        return data;
    }

    /** Before version 3, WorldEdit saved the place in the world instead of the place in the schematic. */
    @Nullable
    private static ListTag findPosition(final Schematic schematic, final ListTag saved, final int[] offset) {
        if (saved.size() != 3) {
            return null;
        }
        if (isInside(schematic, saved) || offset.length != 3) {
            return isInside(schematic, saved) ? saved : null;
        }
        final ListTag moved = new ListTag();
        for (int i = 0; i < 3; i++) {
            moved.add(DoubleTag.valueOf(saved.getDouble(i) - offset[i]));
        }
        return isInside(schematic, moved) ? moved : null;
    }

    private static boolean isInside(final Schematic schematic, final ListTag pos) {
        return pos.getDouble(0) >= 0 && pos.getDouble(0) <= schematic.getWidth()
                && pos.getDouble(1) >= 0 && pos.getDouble(1) <= schematic.getHeight()
                && pos.getDouble(2) >= 0 && pos.getDouble(2) <= schematic.getLength();
    }
}
