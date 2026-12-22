package com.github.lunatrius.schematica.client;

import net.minecraft.network.chat.Component;

public enum LayerMode {
    ALL("schematica.gui.all"),
    SINGLE_LAYER("schematica.gui.layers"),
    ALL_BELOW("schematica.gui.below");

    private final Component name;

    LayerMode(final String key) {
        this.name = Component.translatable(key);
    }

    public Component getName() {
        return this.name;
    }

    public boolean shows(final int y, final int layer) {
        return switch (this) {
            case ALL -> true;
            case SINGLE_LAYER -> y == layer;
            case ALL_BELOW -> y <= layer;
        };
    }

    public LayerMode next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
