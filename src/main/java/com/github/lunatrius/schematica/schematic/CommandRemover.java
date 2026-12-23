package com.github.lunatrius.schematica.schematic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/** Empties command blocks and command block minecarts, also those inside of other things such as spawners. */
public final class CommandRemover {
    private static final String COMMAND = "Command";

    private CommandRemover() {}

    /** Returns how many commands it removed. */
    public static int removeFrom(final Tag tag) {
        int removed = 0;
        if (tag instanceof CompoundTag compound) {
            if (!compound.getString(COMMAND).isEmpty()) {
                compound.remove(COMMAND);
                removed++;
            }
            for (final String key : List.copyOf(compound.getAllKeys())) {
                removed += removeFrom(compound.get(key));
            }
        } else if (tag instanceof ListTag list) {
            for (final Tag entry : list) {
                removed += removeFrom(entry);
            }
        }
        return removed;
    }
}
