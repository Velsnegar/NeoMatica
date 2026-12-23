package com.github.lunatrius.schematica.schematic;

import com.mojang.datafixers.DataFixer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/** The vanilla structure block format (.nbt). */
final class StructureFormat {
    /** What vanilla assumes for structures without a version. */
    private static final int DEFAULT_DATA_VERSION = 500;

    private StructureFormat() {}

    static LoadedSchematic read(final CompoundTag original, final DataFixer fixer) throws IOException {
        final CompoundTag tag = DataFixTypes.STRUCTURE.updateToCurrentVersion(fixer, original,
                NbtUtils.getDataVersion(original, DEFAULT_DATA_VERSION));

        final ListTag size = tag.getList("size", Tag.TAG_INT);
        final Schematic schematic = new Schematic(size.getInt(0), size.getInt(1), size.getInt(2));
        schematic.setAuthor(tag.getString("author"));

        // "palettes" holds random variants of the same structure; like vanilla's first choice, use the first one.
        final ListTag palette = tag.contains("palettes", Tag.TAG_LIST)
                ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        final BlockState[] states = new BlockState[palette.size()];
        final CompoundTag[] unknownEntries = new CompoundTag[palette.size()];
        for (int i = 0; i < states.length; i++) {
            final CompoundTag entry = palette.getCompound(i);
            states[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
            final ResourceLocation id = ResourceLocation.tryParse(entry.getString("Name"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                unknownEntries[i] = entry;
            }
        }

        final Map<String, Integer> unknown = new TreeMap<>();
        final ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            final CompoundTag block = blocks.getCompound(i);
            final int state = block.getInt("state");
            if (state < 0 || state >= states.length) {
                throw new IOException("Block state " + state + " is not in the palette");
            }
            final ListTag posTag = block.getList("pos", Tag.TAG_INT);
            final BlockPos pos = new BlockPos(posTag.getInt(0), posTag.getInt(1), posTag.getInt(2));
            schematic.setBlockState(pos, states[state]);
            if (unknownEntries[state] != null) {
                unknown.merge(unknownEntries[state].getString("Name"), 1, Integer::sum);
                schematic.setUnknownBlock(pos, unknownEntries[state]);
            } else if (block.contains("nbt", Tag.TAG_COMPOUND)) {
                final CompoundTag blockEntity = block.getCompound("nbt");
                blockEntity.putInt("x", pos.getX());
                blockEntity.putInt("y", pos.getY());
                blockEntity.putInt("z", pos.getZ());
                schematic.setBlockEntity(pos, blockEntity);
            }
        }

        final ListTag entities = tag.getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            final CompoundTag entity = entities.getCompound(i).getCompound("nbt");
            entity.put("Pos", entities.getCompound(i).getList("pos", Tag.TAG_DOUBLE));
            schematic.addEntity(entity);
        }
        return new LoadedSchematic(schematic, unknown);
    }
}
