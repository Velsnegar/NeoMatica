package com.github.lunatrius.schematica.schematic;

import java.util.Map;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.core.Vec3i;
import java.nio.file.Files;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SchematicReaderTest {
    private static LoadedSchematic read(final CompoundTag tag) throws IOException {
        return SchematicReader.read(tag, DataFixers.getDataFixer());
    }

    /** A 1.12 schematic builder; blocks are given as numeric ID and metadata. */
    private static final class Legacy {
        final int w, h, l;
        final byte[] blocks, data, add;
        final ListTag tiles = new ListTag();
        final CompoundTag tag = new CompoundTag();

        Legacy(final int w, final int h, final int l) {
            this.w = w; this.h = h; this.l = l;
            this.blocks = new byte[w * h * l];
            this.data = new byte[w * h * l];
            this.add = new byte[(w * h * l + 1) / 2];
        }

        Legacy set(final int x, final int y, final int z, final int id, final int meta) {
            final int i = x + (y * this.l + z) * this.w;
            this.blocks[i] = (byte) id;
            this.data[i] = (byte) meta;
            this.add[i >> 1] |= (byte) ((id >> 8) << ((i & 1) == 0 ? 4 : 0));
            return this;
        }

        CompoundTag tile(final String id, final int x, final int y, final int z) {
            final CompoundTag tile = new CompoundTag();
            tile.putString("id", id);
            tile.putInt("x", x);
            tile.putInt("y", y);
            tile.putInt("z", z);
            this.tiles.add(tile);
            return tile;
        }

        CompoundTag build() {
            this.tag.putString("Materials", "Alpha");
            this.tag.putShort("Width", (short) this.w);
            this.tag.putShort("Height", (short) this.h);
            this.tag.putShort("Length", (short) this.l);
            this.tag.putByteArray("Blocks", this.blocks);
            this.tag.putByteArray("Data", this.data);
            this.tag.putByteArray("AddBlocks", this.add);
            this.tag.put("TileEntities", this.tiles);
            return this.tag;
        }
    }

    @Test
    void legacyIdsAndMetadata() throws IOException {
        final Schematic s = read(new Legacy(3, 2, 2)
                .set(0, 0, 0, 1, 1)      // granite
                .set(2, 0, 1, 35, 14)    // red wool
                .set(1, 1, 0, 53, 5)     // upside-down oak stairs facing west
                .set(2, 1, 1, 17, 5)     // spruce log along x
                .build()).schematic();
        assertEquals(Blocks.GRANITE.defaultBlockState(), s.getBlockState(new BlockPos(0, 0, 0)));
        assertEquals(Blocks.RED_WOOL.defaultBlockState(), s.getBlockState(new BlockPos(2, 0, 1)));
        final BlockState stairs = s.getBlockState(new BlockPos(1, 1, 0));
        assertTrue(stairs.is(Blocks.OAK_STAIRS));
        assertEquals(Half.TOP, stairs.getValue(StairBlock.HALF));
        assertEquals(Direction.WEST, stairs.getValue(StairBlock.FACING));
        assertEquals(Direction.Axis.X, s.getBlockState(new BlockPos(2, 1, 1)).getValue(RotatedPillarBlock.AXIS));
        assertTrue(s.getBlockState(new BlockPos(2, 1, 1)).is(Blocks.SPRUCE_LOG));
        assertEquals(4, s.countBlocks());
    }

    @Test
    void legacyDoorHalvesAreMerged() throws IOException {
        final Schematic s = read(new Legacy(1, 2, 1).set(0, 0, 0, 64, 1).set(0, 1, 0, 64, 9).build()).schematic();
        for (int y = 0; y < 2; y++) {
            final BlockState door = s.getBlockState(new BlockPos(0, y, 0));
            assertTrue(door.is(Blocks.OAK_DOOR));
            assertEquals(Direction.SOUTH, door.getValue(DoorBlock.FACING));
            assertEquals(DoorHingeSide.RIGHT, door.getValue(DoorBlock.HINGE));
            assertEquals(y == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER, door.getValue(DoorBlock.HALF));
        }
    }

    @Test
    void legacyBlockEntitiesDecideTheBlock() throws IOException {
        final Legacy legacy = new Legacy(20, 1, 20).set(18, 0, 17, 144, 1).set(1, 0, 1, 63, 0).set(0, 0, 0, 26, 0);
        final CompoundTag skull = legacy.tile("Skull", 18, 0, 17); // pre-1.11 name, second chunk
        skull.putByte("SkullType", (byte) 4);
        skull.putByte("Rot", (byte) 8);
        legacy.tile("minecraft:bed", 0, 0, 0).putInt("color", 11);
        legacy.tile("Sign", 1, 0, 1).putString("Text1", "{\"text\":\"hello\"}");
        final Schematic s = read(legacy.build()).schematic();

        assertTrue(s.getBlockState(new BlockPos(18, 0, 17)).is(Blocks.CREEPER_HEAD));
        assertEquals(8, s.getBlockState(new BlockPos(18, 0, 17)).getValue(SkullBlock.ROTATION));
        assertTrue(s.getBlockState(new BlockPos(0, 0, 0)).is(Blocks.BLUE_BED));
        assertTrue(s.getBlockState(new BlockPos(1, 0, 1)).is(Blocks.OAK_SIGN));
        final CompoundTag sign = s.getBlockEntities().get(new BlockPos(1, 0, 1));
        assertEquals("minecraft:sign", sign.getString("id"));
        assertTrue(sign.getCompound("front_text").getList("messages", 8).getString(0).contains("hello"));
    }

    @Test
    void legacyTallerThanAChunk() throws IOException {
        final Legacy legacy = new Legacy(1, 300, 1).set(0, 255, 0, 1, 0).set(0, 299, 0, 54, 3);
        legacy.tile("Chest", 0, 299, 0);
        final Schematic s = read(legacy.build()).schematic();
        assertTrue(s.getBlockState(new BlockPos(0, 255, 0)).is(Blocks.STONE));
        assertTrue(s.getBlockState(new BlockPos(0, 299, 0)).is(Blocks.CHEST));
        assertEquals("minecraft:chest", s.getBlockEntities().get(new BlockPos(0, 299, 0)).getString("id"));
        assertEquals(2, s.countBlocks());
    }

    @Test
    void moddedBlocksAreReportedNotHidden() throws IOException {
        final Legacy legacy = new Legacy(4, 1, 1).set(0, 0, 0, 1000, 0).set(1, 0, 0, 1000, 2).set(2, 0, 0, 2000, 0).set(3, 0, 0, 4, 0);
        final CompoundTag mapping = new CompoundTag();
        mapping.putShort("oldmod:machine", (short) 1000);
        mapping.putShort("minecraft:cobblestone", (short) 4);
        legacy.tag.put("SchematicaMapping", mapping);
        final LoadedSchematic loaded = read(legacy.build());
        assertEquals(2, loaded.unknownBlocks().get("oldmod:machine"));
        assertEquals(1, loaded.unknownBlocks().get("#2000"));
        assertEquals(3, loaded.unknownBlockCount());
        assertTrue(loaded.schematic().getBlockState(new BlockPos(3, 0, 0)).is(Blocks.COBBLESTONE));
    }

    @Test
    void legacyBlocksConnectToNeighbours() throws IOException {
        final Schematic s = read(new Legacy(6, 1, 1)
                .set(0, 0, 0, 85, 0).set(1, 0, 0, 1, 0)    // a fence beside stone (fence to fence needs tags, which only a world has)
                .set(3, 0, 0, 54, 3).set(4, 0, 0, 54, 3)   // two chests facing south
                .build()).schematic();
        assertTrue(s.getBlockState(new BlockPos(0, 0, 0)).getValue(FenceBlock.EAST));
        assertFalse(s.getBlockState(new BlockPos(0, 0, 0)).getValue(FenceBlock.WEST));
        for (int x = 3; x < 5; x++) {
            final BlockState chest = s.getBlockState(new BlockPos(x, 0, 0));
            assertNotEquals(ChestType.SINGLE, chest.getValue(ChestBlock.TYPE));
            assertEquals(new BlockPos(7 - x, 0, 0), new BlockPos(x, 0, 0).relative(ChestBlock.getConnectedDirection(chest)));
        }
    }

    @Test
    void savedFilesLoadTheSame(@TempDir final Path dir) throws IOException {
        final Schematic s = new Schematic(3, 2, 2);
        s.setAuthor("Tester");
        s.setBlockState(new BlockPos(0, 0, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.TOP));
        s.setBlockState(new BlockPos(2, 1, 1), Blocks.CHEST.defaultBlockState());
        final CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putString("Lock", "key");
        s.setBlockEntity(new BlockPos(2, 1, 1), chest);
        final CompoundTag cow = new CompoundTag();
        cow.putString("id", "minecraft:cow");
        final ListTag cowPos = new ListTag();
        for (final double d : new double[] { 1.5, 0, 0.25 }) {
            cowPos.add(DoubleTag.valueOf(d));
        }
        cow.put("Pos", cowPos);
        s.addEntity(cow);

        final Path file = dir.resolve("new").resolve("saved.nbt");
        SchematicWriter.write(s, file);
        assertSame(s, SchematicReader.read(file, DataFixers.getDataFixer()).schematic());
        // Replacing works, leaves no temporary file, and the game's own code accepts the result.
        SchematicWriter.write(s, file);
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
        final StructureTemplate vanilla = new StructureTemplate();
        vanilla.load(BuiltInRegistries.BLOCK.asLookup(), NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
        assertEquals(s.getSize(), vanilla.getSize());
    }

    static void assertSame(final Schematic expected, final Schematic actual) {
        assertEquals(expected.getSize(), actual.getSize());
        assertEquals(expected.getAuthor(), actual.getAuthor());
        for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0, expected.getWidth() - 1, expected.getHeight() - 1, expected.getLength() - 1)) {
            assertEquals(expected.getBlockState(pos), actual.getBlockState(pos), pos.toShortString());
        }
        assertEquals(expected.getBlockEntities().keySet(), actual.getBlockEntities().keySet());
        expected.getBlockEntities().forEach((pos, tag) -> {
            for (final String key : tag.getAllKeys()) {
                if (!key.equals("x") && !key.equals("y") && !key.equals("z")) {
                    assertEquals(tag.get(key), actual.getBlockEntities().get(pos).get(key), key);
                }
            }
        });
        assertEquals(expected.getEntities(), actual.getEntities());
    }

    @Test
    void turningAndMirroringKeepTheBuilding() {
        final Schematic s = new Schematic(4, 2, 3);
        s.setBlockState(new BlockPos(0, 0, 0), Blocks.OAK_STAIRS.defaultBlockState()); // faces north
        final BlockState chest = Blocks.CHEST.defaultBlockState(); // a double chest facing north
        s.setBlockState(new BlockPos(1, 0, 1), chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        s.setBlockState(new BlockPos(2, 0, 1), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        final CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:chest");
        s.setBlockEntity(new BlockPos(1, 0, 1), tag);
        assertChestsJoined(s);

        final Schematic turned = SchematicTransform.rotate(s);
        assertEquals(new Vec3i(3, 2, 4), turned.getSize());
        assertEquals(Direction.EAST, turned.getBlockState(new BlockPos(2, 0, 0)).getValue(StairBlock.FACING));
        assertChestsJoined(turned);
        assertSame(s, SchematicTransform.rotate(SchematicTransform.rotate(SchematicTransform.rotate(turned))));

        for (final var axis : new Direction.Axis[] { Direction.Axis.X, Direction.Axis.Z }) {
            final Schematic mirrored = SchematicTransform.mirror(s, axis);
            assertChestsJoined(mirrored);
            assertSame(s, SchematicTransform.mirror(mirrored, axis));
        }
    }

    private static void assertChestsJoined(final Schematic s) {
        int chests = 0;
        for (final BlockPos pos : BlockPos.betweenClosed(0, 0, 0, s.getWidth() - 1, s.getHeight() - 1, s.getLength() - 1)) {
            final BlockState state = s.getBlockState(pos);
            if (state.is(Blocks.CHEST)) {
                chests++;
                final BlockState other = s.getBlockState(pos.relative(ChestBlock.getConnectedDirection(state)));
                assertTrue(other.is(Blocks.CHEST));
                assertEquals(state.getValue(ChestBlock.TYPE).getOpposite(), other.getValue(ChestBlock.TYPE));
            }
        }
        assertEquals(2, chests);
    }

    @Test
    void costsAndProgress() {
        final BlockState slab = Blocks.OAK_SLAB.defaultBlockState();
        final BlockState doubleSlab = slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        assertEquals(Map.of(Items.OAK_SLAB, 2), PrintRules.cost(doubleSlab));
        assertEquals(1, PrintRules.distance(doubleSlab, slab));
        assertFalse(PrintRules.isMisplaced(doubleSlab, slab));
        assertTrue(PrintRules.isMisplaced(slab, slab.setValue(SlabBlock.TYPE, SlabType.TOP)));
        assertEquals(Map.of(Items.TORCH, 1), PrintRules.cost(Blocks.WALL_TORCH.defaultBlockState()));
        assertEquals(Map.of(Items.REDSTONE, 1), PrintRules.cost(Blocks.REDSTONE_WIRE.defaultBlockState()));
        assertTrue(PrintRules.cost(Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF,
                DoubleBlockHalf.UPPER)).isEmpty());
        assertTrue(PrintRules.cost(Blocks.WATER.defaultBlockState()).isEmpty());
        final BlockState repeater = Blocks.REPEATER.defaultBlockState();
        assertEquals(2, PrintRules.distance(repeater.setValue(RepeaterBlock.DELAY, 3), repeater));
    }

    @Test
    void comparisonIgnoresDerivedState() {
        final BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        assertTrue(BlockComparison.matches(fence, fence.setValue(FenceBlock.EAST, true)));
        assertFalse(BlockComparison.matches(fence, Blocks.BIRCH_FENCE.defaultBlockState()));
        final BlockState vine = Blocks.VINE.defaultBlockState();
        assertFalse(BlockComparison.matches(vine, vine.setValue(VineBlock.EAST, true)));
        final BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState();
        assertTrue(BlockComparison.matches(stairs, stairs.setValue(StairBlock.SHAPE, StairsShape.INNER_LEFT)));
        assertFalse(BlockComparison.matches(stairs, stairs.setValue(StairBlock.HALF, Half.TOP)));
    }

    private static ListTag ints(final int... values) {
        final ListTag list = new ListTag();
        for (final int value : values) {
            list.add(IntTag.valueOf(value));
        }
        return list;
    }

    private static CompoundTag structure() {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("DataVersion", 1343);
        tag.putString("author", "someone");
        tag.put("size", ints(2, 1, 1));
        final ListTag palette = new ListTag();
        final CompoundTag planks = new CompoundTag();
        planks.putString("Name", "minecraft:planks");
        final CompoundTag properties = new CompoundTag();
        properties.putString("variant", "birch");
        planks.put("Properties", properties);
        palette.add(planks);
        final CompoundTag missing = new CompoundTag();
        missing.putString("Name", "nomod:thing");
        palette.add(missing);
        tag.put("palette", palette);
        final ListTag blocks = new ListTag();
        for (int i = 0; i < 2; i++) {
            final CompoundTag block = new CompoundTag();
            block.putInt("state", i);
            block.put("pos", ints(i, 0, 0));
            blocks.add(block);
        }
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        return tag;
    }

    @Test
    void oldStructureIsUpgraded() throws IOException {
        final LoadedSchematic loaded = read(structure());
        assertTrue(loaded.schematic().getBlockState(BlockPos.ZERO).is(Blocks.BIRCH_PLANKS));
        assertEquals("someone", loaded.schematic().getAuthor());
        assertEquals(1, loaded.unknownBlocks().get("nomod:thing"));
    }

    @Test
    void compressedAndPlainFiles(@TempDir final Path dir) throws IOException {
        NbtIo.writeCompressed(structure(), dir.resolve("a.nbt"));
        NbtIo.write(structure(), dir.resolve("b.nbt"));
        assertEquals(1, SchematicReader.read(dir.resolve("a.nbt"), DataFixers.getDataFixer()).schematic().countBlocks());
        assertEquals(1, SchematicReader.read(dir.resolve("b.nbt"), DataFixers.getDataFixer()).schematic().countBlocks());
    }

    @Test
    void badFilesFailCleanly() {
        assertThrows(UnsupportedFormatException.class, () -> read(new CompoundTag()));
        final CompoundTag truncated = new Legacy(2, 2, 2).build();
        truncated.putByteArray("Blocks", new byte[3]);
        assertThrows(IOException.class, () -> read(truncated));
    }

    /** Manual check: set SCHEMATIC_FILE to try a real file. */
    @Test
    @EnabledIfEnvironmentVariable(named = "SCHEMATIC_FILE", matches = ".+")
    void realFile() throws IOException {
        for (final String file : System.getenv("SCHEMATIC_FILE").split(";")) {
            final long start = System.nanoTime();
            final LoadedSchematic loaded = SchematicReader.read(Path.of(file), DataFixers.getDataFixer());
            final Schematic s = loaded.schematic();
            System.out.printf("REAL size=%s blocks=%d blockEntities=%d entities=%d unknown=%s ms=%d%n", s.getSize(), s.countBlocks(),
                    s.getBlockEntities().size(), s.getEntities().size(), loaded.unknownBlocks(), (System.nanoTime() - start) / 1_000_000);
            assertTrue(s.countBlocks() > 0);
        }
    }
}
