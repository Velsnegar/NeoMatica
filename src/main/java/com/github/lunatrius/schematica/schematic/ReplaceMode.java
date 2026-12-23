package com.github.lunatrius.schematica.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.TranslatableEnum;

import java.util.Locale;

/** What printing may do to blocks that are already there. The same choices as Create's schematicannon. */
public enum ReplaceMode implements TranslatableEnum {
    /** Solid blocks stay. */
    KEEP_SOLID,
    /** Solid blocks only make way for solid blocks. */
    SOLID_WITH_SOLID,
    /** Solid blocks make way for any block. */
    SOLID_WITH_ANY,
    /** Also clears what is there where the schematic has air. */
    SOLID_WITH_EMPTY;

    public enum Decision {
        /** Already right, or not the business of the printer. */
        NOTHING,
        PLACE,
        /** Take away the block that is there, then place. */
        REPLACE,
        /** Take away the block that is there. */
        REMOVE,
        /** Something is in the way and has to stay. */
        BLOCKED
    }

    /** @param protect never touch blocks with data, such as chests and machines */
    public Decision decide(final BlockGetter level, final BlockPos pos, final BlockState expected, final BlockState current, final boolean protect) {
        if (expected.isAir()) {
            if (this != SOLID_WITH_EMPTY || current.isAir()) {
                return Decision.NOTHING;
            }
            return protect && current.hasBlockEntity() ? Decision.BLOCKED : Decision.REMOVE;
        }
        if (BlockComparison.matches(expected, current)) {
            return Decision.NOTHING;
        }
        if (current.isAir()) {
            return Decision.PLACE;
        }
        if (protect && current.hasBlockEntity()) {
            return Decision.BLOCKED;
        }
        if (current.canBeReplaced()) {
            return Decision.PLACE;
        }
        final boolean allowed = switch (this) {
            case KEEP_SOLID -> !isSolid(level, pos, current);
            case SOLID_WITH_SOLID -> !isSolid(level, pos, current) || isSolid(level, pos, expected);
            case SOLID_WITH_ANY, SOLID_WITH_EMPTY -> true;
        };
        return allowed ? Decision.REPLACE : Decision.BLOCKED;
    }

    /** Something to stand on or to bump into, unlike torches, flowers or rails. */
    private static boolean isSolid(final BlockGetter level, final BlockPos pos, final BlockState state) {
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    private String key() {
        return "schematica.replace." + name().toLowerCase(Locale.ROOT);
    }

    @Override
    public Component getTranslatedName() {
        return Component.translatable(key());
    }

    public Component getDescription() {
        return Component.translatable(key() + ".description");
    }
}
