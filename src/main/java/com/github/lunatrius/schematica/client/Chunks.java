package com.github.lunatrius.schematica.client;

import net.minecraft.world.level.Level;

public final class Chunks {
    private Chunks() {}

    /** Whether the client knows what is there. {@code Level.hasChunk} always says yes on the client. */
    public static boolean isLoaded(final Level level, final int chunkX, final int chunkZ) {
        return level.getChunkSource().hasChunk(chunkX, chunkZ);
    }
}
