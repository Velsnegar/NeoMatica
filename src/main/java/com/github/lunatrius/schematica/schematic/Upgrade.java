package com.github.lunatrius.schematica.schematic;

import com.github.lunatrius.schematica.Schematica;
import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;

/** Brings single tags from older game versions up to date, with the game's own rules. */
final class Upgrade {
    /** Minecraft 1.13.2, for files that do not tell their version. */
    static final int DEFAULT_VERSION = 1631;

    private Upgrade() {}

    static int currentVersion() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    @Nullable
    static CompoundTag toCurrent(final DataFixer fixer, final DSL.TypeReference type, final CompoundTag tag, final int from) {
        return update(fixer, type, tag, from, currentVersion());
    }

    /** One broken chest should not make the whole schematic unreadable, so failures only skip the tag. */
    @Nullable
    static CompoundTag update(final DataFixer fixer, final DSL.TypeReference type, final CompoundTag tag, final int from, final int to) {
        final String id = tag.getString("id");
        if (id.indexOf(':') >= 0 && !id.startsWith("minecraft:")) {
            return tag.copy(); // the game knows no rules for mods, and would only fill the log with errors
        }
        try {
            return (CompoundTag) fixer.update(type, new Dynamic<Tag>(NbtOps.INSTANCE, tag.copy()), from, to).getValue();
        } catch (final RuntimeException e) {
            Schematica.LOGGER.error("Skipping {} that could not be upgraded: {}", type.typeName(), tag.getString("id"), e);
            return null;
        }
    }
}
