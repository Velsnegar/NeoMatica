package com.github.lunatrius.schematica.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Writes the vanilla structure block format (.nbt). The blocks go straight to the file, because holding a tag for each
 * one takes hundreds of times the memory of the schematic itself.
 */
public final class SchematicWriter {
    /** About what still fits in the memory limit for reading a file. */
    public static final int MAX_BLOCKS = 3_000_000;

    private SchematicWriter() {}

    public static void write(final Schematic schematic, final Path path) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        // A failed save must not destroy the file it was going to replace.
        final Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                write(schematic, out);
            }
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void write(final Schematic schematic, final DataOutputStream out) throws IOException {
        header(out, Tag.TAG_COMPOUND, "");
        header(out, Tag.TAG_INT, "DataVersion");
        out.writeInt(SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        header(out, Tag.TAG_STRING, "author");
        out.writeUTF(schematic.getAuthor());
        ints(out, "size", schematic.getSize());

        final Map<BlockState, Integer> palette = new LinkedHashMap<>();
        int count = 0;
        final Iterable<BlockPos> positions = BlockPos.betweenClosed(0, 0, 0,
                schematic.getWidth() - 1, schematic.getHeight() - 1, schematic.getLength() - 1);
        for (final BlockPos pos : positions) {
            final BlockState state = schematic.getBlockState(pos);
            if (!state.isAir()) {
                palette.putIfAbsent(state, palette.size());
                count++;
            }
        }
        list(out, "palette", Tag.TAG_COMPOUND, palette.size());
        for (final BlockState state : palette.keySet()) {
            NbtUtils.writeBlockState(state).write(out);
        }

        list(out, "blocks", Tag.TAG_COMPOUND, count);
        for (final BlockPos pos : positions) {
            final BlockState state = schematic.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            ints(out, "pos", pos);
            header(out, Tag.TAG_INT, "state");
            out.writeInt(palette.get(state));
            final CompoundTag blockEntity = schematic.getBlockEntities().get(pos);
            if (blockEntity != null) {
                final CompoundTag tag = blockEntity.copy();
                tag.remove("x");
                tag.remove("y");
                tag.remove("z");
                header(out, Tag.TAG_COMPOUND, "nbt");
                tag.write(out);
            }
            out.writeByte(Tag.TAG_END);
        }

        list(out, "entities", Tag.TAG_COMPOUND, schematic.getEntities().size());
        for (final CompoundTag entity : schematic.getEntities()) {
            final ListTag pos = entity.getList("Pos", Tag.TAG_DOUBLE);
            header(out, Tag.TAG_LIST, "pos");
            pos.write(out);
            ints(out, "blockPos", BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)));
            header(out, Tag.TAG_COMPOUND, "nbt");
            entity.write(out);
            out.writeByte(Tag.TAG_END);
        }
        out.writeByte(Tag.TAG_END);
    }

    private static void header(final DataOutputStream out, final int type, final String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }

    private static void list(final DataOutputStream out, final String name, final int type, final int size) throws IOException {
        header(out, Tag.TAG_LIST, name);
        out.writeByte(type);
        out.writeInt(size);
    }

    private static void ints(final DataOutputStream out, final String name, final Vec3i values) throws IOException {
        list(out, name, Tag.TAG_INT, 3);
        out.writeInt(values.getX());
        out.writeInt(values.getY());
        out.writeInt(values.getZ());
    }
}
