package com.github.lunatrius.schematica.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-world settings that let a server restrict its players. */
public final class ServerConfig {
    private static final String LANG = "schematica.config.";
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue PRINTER_ENABLED = BUILDER
            .comment("Allow players to use the printer.")
            .translation(LANG + "printerEnabled").define("printerEnabled", true);
    public static final ModConfigSpec.BooleanValue SAVE_ENABLED = BUILDER
            .comment("Allow players to save schematics.")
            .translation(LANG + "saveEnabled").define("saveEnabled", true);
    public static final ModConfigSpec.BooleanValue LOAD_ENABLED = BUILDER
            .comment("Allow players to load schematics.")
            .translation(LANG + "loadEnabled").define("loadEnabled", true);
    public static final ModConfigSpec.IntValue PLAYER_QUOTA_KILOBYTES = BUILDER
            .comment("Amount of storage provided per-player for schematics on the server.")
            .translation(LANG + "playerQuotaKilobytes").defineInRange("playerQuotaKilobytes", 8192, 0, Integer.MAX_VALUE);

    public static final ModConfigSpec.BooleanValue SUPPLY_ENABLED = BUILDER
            .comment("Allow players to link chests that supply the printer.")
            .translation(LANG + "supplyEnabled").define("supplyEnabled", true);
    public static final ModConfigSpec.IntValue SUPPLY_RANGE = BUILDER
            .comment("How far from a linked chest the printer can still use it, in blocks.")
            .translation(LANG + "supplyRange").defineInRange("supplyRange", 64, 4, 256);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ServerConfig() {}
}
