package com.github.lunatrius.schematica.schematic;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CommandRemoverTest {
    @Test
    void findsNestedCommands() throws CommandSyntaxException {
        final CompoundTag tag = TagParser.parseTag("{id:\"minecraft:command_block\",Command:\"say 1\",auto:1b,"
                + "Passengers:[{id:\"minecraft:command_block_minecart\",Command:\"say 2\"},{id:\"minecraft:pig\"}]}");
        assertEquals(2, CommandRemover.removeFrom(tag));
        assertFalse(tag.toString().contains("say"));
        assertEquals("minecraft:command_block", tag.getString("id"));
        assertEquals(0, CommandRemover.removeFrom(tag));
    }
}
