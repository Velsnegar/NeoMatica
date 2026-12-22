package com.github.lunatrius.schematica.schematic;

import com.mojang.datafixers.DataFixer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Reads schematic files. The format is chosen by content, as in the original mod, not by file extension. */
public final class SchematicReader {
    private static final long MAX_NBT_BYTES = 1L << 30;

    private SchematicReader() {}

    public static boolean isSchematicFile(final Path path) {
        final String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".schematic") || name.endsWith(".nbt");
    }

    public static LoadedSchematic read(final Path path, final DataFixer fixer) throws IOException {
        return read(readTag(path), fixer);
    }

    static LoadedSchematic read(final CompoundTag tag, final DataFixer fixer) throws IOException {
        if (tag.contains("Materials", Tag.TAG_STRING)) {
            final String materials = tag.getString("Materials");
            if (!materials.equals("Alpha")) {
                throw new UnsupportedFormatException(materials);
            }
            return LegacySchematicFormat.read(tag, fixer);
        }
        if (tag.contains("size", Tag.TAG_LIST) && tag.contains("blocks", Tag.TAG_LIST)) {
            return StructureFormat.read(tag, fixer);
        }
        throw new UnsupportedFormatException("unknown");
    }

    private static CompoundTag readTag(final Path path) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(path))) {
            in.mark(2);
            final boolean gzip = in.read() == 0x1f && in.read() == 0x8b;
            in.reset();
            final NbtAccounter accounter = NbtAccounter.create(MAX_NBT_BYTES);
            return gzip ? NbtIo.readCompressed(in, accounter) : NbtIo.read(new DataInputStream(in), accounter);
        }
    }
}
