package com.github.lunatrius.schematica.schematic;

import java.util.Map;

/**
 * @param unknownBlocks blocks that do not exist in this game, with how many of each were replaced by air
 */
public record LoadedSchematic(Schematic schematic, Map<String, Integer> unknownBlocks) {
    public int unknownBlockCount() {
        return this.unknownBlocks.values().stream().mapToInt(Integer::intValue).sum();
    }
}
