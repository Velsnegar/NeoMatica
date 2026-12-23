package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Litematica (.litematic) and Sponge/WorldEdit (.schem) files. */
class ForeignFormatsTest {
    /** Minecraft 1.20.1, where short grass was still called grass. */
    private static final int OLD_VERSION = 3465;

    private static LoadedSchematic read(final CompoundTag tag) throws IOException {
        return SchematicReader.read(tag, DataFixers.getDataFixer());
    }

    private static CompoundTag pos(final int x, final int y, final int z) {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        return tag;
    }

    private static CompoundTag state(final String name, final String... properties) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("Name", name);
        if (properties.length > 0) {
            final CompoundTag values = new CompoundTag();
            for (int i = 0; i < properties.length; i += 2) {
                values.putString(properties[i], properties[i + 1]);
            }
            tag.put("Properties", values);
        }
        return tag;
    }

    private static ListTag doubles(final double... values) {
        final ListTag list = new ListTag();
        for (final double value : values) {
            list.add(DoubleTag.valueOf(value));
        }
        return list;
    }

    private static CompoundTag region(final CompoundTag position, final CompoundTag size, final int[] blocks, final CompoundTag... palette) {
        final int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.length - 1));
        final long[] packed = new long[(blocks.length * bits + 63) / 64];
        for (int i = 0; i < blocks.length * bits; i++) {
            if ((blocks[i / bits] >> i % bits & 1) != 0) {
                packed[i / 64] |= 1L << i % 64;
            }
        }
        final CompoundTag region = new CompoundTag();
        region.put("Position", position);
        region.put("Size", size);
        region.putLongArray("BlockStates", packed);
        final ListTag list = new ListTag();
        list.addAll(java.util.List.of(palette));
        region.put("BlockStatePalette", list);
        region.put("TileEntities", new ListTag());
        region.put("Entities", new ListTag());
        return region;
    }

    private static CompoundTag litematic(final CompoundTag... regions) {
        final CompoundTag all = new CompoundTag();
        for (int i = 0; i < regions.length; i++) {
            all.put("region" + i, regions[i]);
        }
        final CompoundTag tag = new CompoundTag();
        tag.putInt("MinecraftDataVersion", OLD_VERSION);
        tag.putInt("Version", 6);
        tag.put("Regions", all);
        return tag;
    }

    @Test
    void litematicBlocksUpgradesAndUnknowns() throws IOException {
        final LoadedSchematic loaded = read(litematic(region(pos(0, 0, 0), pos(2, 2, 2), new int[] { 1, 0, 0, 2, 3, 0, 0, 1 },
                state("minecraft:air"), state("minecraft:grass"),
                state("minecraft:oak_stairs", "facing", "west", "half", "top", "shape", "straight", "waterlogged", "false"),
                state("missingmod:thing"))));
        final Schematic s = loaded.schematic();
        assertTrue(s.getBlockState(new BlockPos(0, 0, 0)).is(Blocks.SHORT_GRASS));
        assertTrue(s.getBlockState(new BlockPos(1, 1, 1)).is(Blocks.SHORT_GRASS));
        assertEquals(Direction.WEST, s.getBlockState(new BlockPos(1, 0, 1)).getValue(StairBlock.FACING));
        assertTrue(s.getBlockState(new BlockPos(0, 1, 0)).isAir());
        assertEquals(Map.of("missingmod:thing", 1), loaded.unknownBlocks());
        assertEquals(3, s.countBlocks());
    }

    /** With 5 bits per block, some values are split between two longs. */
    @Test
    void litematicValuesAcrossLongs() throws IOException {
        final String[] colors = { "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue",
                "brown", "green", "red", "black" };
        final CompoundTag[] palette = new CompoundTag[17];
        palette[0] = state("minecraft:air");
        for (int i = 0; i < 16; i++) {
            palette[i + 1] = state("minecraft:" + colors[i] + "_wool");
        }
        final int[] blocks = new int[3 * 4 * 5];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = i * 7 % 17;
        }
        final Schematic s = read(litematic(region(pos(0, 0, 0), pos(3, 4, 5), blocks, palette))).schematic();
        for (int i = 0; i < blocks.length; i++) {
            final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlockState(new BlockPos(i % 3, i / 15, i / 3 % 5)).getBlock()).toString();
            assertEquals(palette[blocks[i]].getString("Name"), id, "block " + i);
        }
    }

    @Test
    void litematicNegativeSizesAndSeveralRegions() throws IOException {
        // From (10, 5, 10) back to (8, 5, 10), with a chest on the lowest corner.
        final CompoundTag backwards = region(pos(10, 5, 10), pos(-3, 1, 1), new int[] { 1, 0, 2 },
                state("minecraft:air"), state("minecraft:chest", "facing", "north", "type", "single", "waterlogged", "false"), state("minecraft:stone"));
        final CompoundTag chest = pos(0, 0, 0);
        chest.putString("id", "minecraft:chest");
        backwards.getList("TileEntities", Tag.TAG_COMPOUND).add(chest);
        final CompoundTag pig = new CompoundTag();
        pig.putString("id", "minecraft:pig");
        pig.put("Pos", doubles(-0.5, 0, 0.5)); // from the first corner, which is the highest one here
        backwards.getList("Entities", Tag.TAG_COMPOUND).add(pig);
        // One block above the first region's end.
        final Schematic s = read(litematic(backwards,
                region(pos(10, 6, 10), pos(1, 1, 1), new int[] { 1 }, state("minecraft:air"), state("minecraft:dirt")))).schematic();

        assertEquals(new net.minecraft.core.Vec3i(3, 2, 1), s.getSize());
        assertTrue(s.getBlockState(new BlockPos(0, 0, 0)).is(Blocks.CHEST));
        assertTrue(s.getBlockState(new BlockPos(2, 0, 0)).is(Blocks.STONE));
        assertTrue(s.getBlockState(new BlockPos(2, 1, 0)).is(Blocks.DIRT));
        assertEquals("minecraft:chest", s.getBlockEntities().get(BlockPos.ZERO).getString("id"));
        final ListTag pos = s.getEntities().getFirst().getList("Pos", Tag.TAG_DOUBLE);
        assertEquals(1.5, pos.getDouble(0));
        assertEquals(0.5, pos.getDouble(2));
    }

    @Test
    void litematicWithMissingDataIsRefused() {
        final CompoundTag region = region(pos(0, 0, 0), pos(2, 2, 2), new int[8], state("minecraft:air"), state("minecraft:stone"));
        region.putLongArray("BlockStates", new long[0]);
        assertThrows(IOException.class, () -> read(litematic(region)));
    }

    /** A 200x1x1 row with more than 127 states, so that some numbers need two bytes. */
    private static CompoundTag sponge(final int version) {
        final CompoundTag palette = new CompoundTag();
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        palette.putInt("minecraft:air", 0);
        palette.putInt("minecraft:grass", 1);
        palette.putInt("minecraft:chest[facing=east,type=single,waterlogged=false]", 2);
        for (int i = 0; i < 150; i++) {
            palette.putInt("minecraft:note_block[instrument=" + (i < 25 ? "harp" : i < 50 ? "bass" : i < 75 ? "bell" : i < 100 ? "flute" : i < 125 ? "guitar" : "chime")
                    + ",note=" + i % 25 + ",powered=false]", i + 3);
        }
        for (int i = 0; i < 200; i++) {
            int value = i < 153 ? i : 0;
            while (value > 127) {
                data.write(value & 127 | 128);
                value >>= 7;
            }
            data.write(value);
        }
        final CompoundTag tag = new CompoundTag();
        tag.putInt("Version", version);
        tag.putInt("DataVersion", OLD_VERSION);
        tag.putShort("Width", (short) 200);
        tag.putShort("Height", (short) 1);
        tag.putShort("Length", (short) 1);
        tag.putIntArray("Offset", new int[] { 1000, 60, -500 });

        final CompoundTag chest = new CompoundTag();
        chest.putString("Id", "minecraft:chest");
        chest.putIntArray("Pos", new int[] { 2, 0, 0 });
        final CompoundTag pig = new CompoundTag();
        pig.putString("Id", "minecraft:pig");
        final ListTag chests = new ListTag();
        final ListTag pigs = new ListTag();
        if (version >= 3) {
            final CompoundTag content = new CompoundTag();
            content.putString("Lock", "key");
            chest.put("Data", content);
            chests.add(chest);
            pig.put("Data", new CompoundTag());
            pig.put("Pos", doubles(4.5, 0, 0.5));
            final CompoundTag blocks = new CompoundTag();
            blocks.put("Palette", palette);
            blocks.putByteArray("Data", data.toByteArray());
            blocks.put("BlockEntities", chests);
            tag.put("Blocks", blocks);
        } else {
            chest.putString("Lock", "key");
            chests.add(chest);
            pig.put("Pos", doubles(1004.5, 60, -499.5));
            tag.put("Palette", palette);
            tag.putByteArray("BlockData", data.toByteArray());
            tag.put(version == 1 ? "TileEntities" : "BlockEntities", chests);
        }
        pigs.add(pig);
        tag.put("Entities", pigs);
        return tag;
    }

    private static void checkSponge(final Schematic s) {
        assertEquals(200, s.getWidth());
        assertTrue(s.getBlockState(new BlockPos(1, 0, 0)).is(Blocks.SHORT_GRASS));
        assertTrue(s.getBlockState(new BlockPos(2, 0, 0)).is(Blocks.CHEST));
        for (int i = 0; i < 150; i++) {
            assertEquals(i % 25, s.getBlockState(new BlockPos(i + 3, 0, 0)).getValue(net.minecraft.world.level.block.NoteBlock.NOTE));
        }
        assertEquals(152, s.countBlocks());
        final CompoundTag chest = s.getBlockEntities().get(new BlockPos(2, 0, 0));
        assertEquals("minecraft:chest", chest.getString("id"));
        assertEquals("key", chest.getString("Lock"));
        assertEquals("minecraft:pig", s.getEntities().getFirst().getString("id"));
        assertEquals(4.5, s.getEntities().getFirst().getList("Pos", Tag.TAG_DOUBLE).getDouble(0));
    }

    @Test
    void spongeVersions() throws IOException {
        checkSponge(read(sponge(1)).schematic());
        checkSponge(read(sponge(2)).schematic());
        checkSponge(read(sponge(3)).schematic());
    }

    @Test
    void spongeVersion3FromFile(@TempDir final Path dir) throws IOException {
        final CompoundTag root = new CompoundTag();
        root.put("Schematic", sponge(3));
        final Path file = dir.resolve("test.schem");
        NbtIo.writeCompressed(root, file);
        assertTrue(SchematicReader.isSchematicFile(file));
        checkSponge(SchematicReader.read(file, DataFixers.getDataFixer()).schematic());
    }

    @Test
    void spongeWithTooLittleDataIsRefused() {
        final CompoundTag tag = sponge(2);
        tag.putByteArray("BlockData", new byte[10]);
        assertThrows(IOException.class, () -> read(tag));
    }
}
