package com.github.lunatrius.schematica.schematic;

import com.mojang.datafixers.DataFixer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The format of the Litematica mod (.litematic). Read only. All regions are merged into one schematic. */
final class LitematicaFormat {
    /**
     * @param position the corner the player selected first; positions of entities count from here
     * @param min the lowest corner; blocks and block entities count from here
     */
    private record Region(CompoundTag tag, BlockPos position, BlockPos min, BlockPos size) {
        static Region of(final CompoundTag tag) {
            final BlockPos position = readPos(tag.getCompound("Position"));
            // Negative when the second corner is on the lower side.
            final BlockPos size = readPos(tag.getCompound("Size"));
            return new Region(tag, position,
                    position.offset(Math.min(size.getX() + 1, 0), Math.min(size.getY() + 1, 0), Math.min(size.getZ() + 1, 0)),
                    new BlockPos(Math.abs(size.getX()), Math.abs(size.getY()), Math.abs(size.getZ())));
        }
    }

    private LitematicaFormat() {}

    static LoadedSchematic read(final CompoundTag tag, final DataFixer fixer) throws IOException {
        final int version = tag.contains("MinecraftDataVersion", Tag.TAG_ANY_NUMERIC) ? tag.getInt("MinecraftDataVersion") : Upgrade.DEFAULT_VERSION;
        final CompoundTag regionTags = tag.getCompound("Regions");
        final List<Region> regions = new ArrayList<>();
        for (final String name : regionTags.getAllKeys()) {
            regions.add(Region.of(regionTags.getCompound(name)));
        }
        if (regions.isEmpty()) {
            throw new IOException("The file has no regions");
        }

        BlockPos min = regions.getFirst().min;
        BlockPos max = min;
        for (final Region region : regions) {
            min = BlockPos.min(min, region.min);
            max = BlockPos.max(max, region.min.offset(region.size));
        }
        final Schematic schematic = new Schematic(max.getX() - min.getX(), max.getY() - min.getY(), max.getZ() - min.getZ());
        schematic.setAuthor(tag.getCompound("Metadata").getString("Author"));

        final Map<String, Integer> unknown = new TreeMap<>();
        for (final Region region : regions) {
            final BlockPos offset = region.min.subtract(min);
            readBlocks(schematic, region, offset, fixer, version, unknown);
            readBlockEntities(schematic, region, offset, fixer, version);
            readEntities(schematic, region, region.position.subtract(min), fixer, version);
        }
        return new LoadedSchematic(schematic, unknown);
    }

    private static void readBlocks(final Schematic schematic, final Region region, final BlockPos offset, final DataFixer fixer,
            final int version, final Map<String, Integer> unknown) throws IOException {
        final int width = region.size.getX();
        final int length = region.size.getZ();
        final int volume = Schematic.volume(width, region.size.getY(), length);
        final Palette palette = new Palette(region.tag.getList("BlockStatePalette", Tag.TAG_COMPOUND), fixer, version);
        final int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        final long[] packed = region.tag.getLongArray("BlockStates");
        if ((long) packed.length * 64 < (long) volume * bits) {
            throw new IOException("Expected " + volume + " blocks of " + bits + " bits, found only " + packed.length + " longs");
        }
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < volume; i++) {
            final BlockState state = palette.use(unpack(packed, bits, i));
            // Regions may overlap, so air must not erase another region.
            if (!state.isAir()) {
                pos.setWithOffset(offset, i % width, i / width / length, i / width % length);
                schematic.setBlockState(pos, state);
            }
        }
        palette.addUnknownTo(unknown);
    }

    /** Values are packed without gaps, so they can span two longs. */
    private static int unpack(final long[] packed, final int bits, final int index) {
        final long bit = (long) index * bits;
        final int word = (int) (bit >> 6);
        final int shift = (int) (bit & 63);
        long value = packed[word] >>> shift;
        if (shift + bits > 64) {
            value |= packed[word + 1] << 64 - shift;
        }
        return (int) (value & (1L << bits) - 1);
    }

    private static void readBlockEntities(final Schematic schematic, final Region region, final BlockPos offset, final DataFixer fixer, final int version) {
        final ListTag list = region.tag.getList("TileEntities", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag entry = list.getCompound(i);
            // The first version of the format wrapped the data.
            final CompoundTag data = entry.contains("TileNBT", Tag.TAG_COMPOUND) ? entry.getCompound("TileNBT") : entry;
            schematic.addUpgradedBlockEntity(readPos(entry).offset(offset), Upgrade.toCurrent(fixer, References.BLOCK_ENTITY, data, version));
        }
    }

    private static void readEntities(final Schematic schematic, final Region region, final BlockPos offset, final DataFixer fixer, final int version) {
        final ListTag list = region.tag.getList("Entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag entity = Upgrade.toCurrent(fixer, References.ENTITY, list.getCompound(i), version);
            if (entity == null || entity.getList("Pos", Tag.TAG_DOUBLE).size() != 3) {
                continue;
            }
            final ListTag original = entity.getList("Pos", Tag.TAG_DOUBLE);
            final ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(original.getDouble(0) + offset.getX()));
            pos.add(DoubleTag.valueOf(original.getDouble(1) + offset.getY()));
            pos.add(DoubleTag.valueOf(original.getDouble(2) + offset.getZ()));
            entity.put("Pos", pos);
            schematic.addEntity(entity);
        }
    }

    private static BlockPos readPos(final CompoundTag tag) {
        return new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
    }
}
