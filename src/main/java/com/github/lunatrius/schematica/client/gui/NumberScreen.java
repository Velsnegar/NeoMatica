package com.github.lunatrius.schematica.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;

/** A screen over the world with number fields. */
abstract class NumberScreen extends Screen {
    static final Component[] AXES = {
            Component.translatable("schematica.gui.x"), Component.translatable("schematica.gui.y"), Component.translatable("schematica.gui.z") };
    /** Set while the fields are filled by the program, so that they do not write back. */
    private boolean updating;

    NumberScreen(final Component title) {
        super(title);
    }

    /** Fills all fields with the current values. */
    abstract void fillFields();

    final void updateFields() {
        this.updating = true;
        fillFields();
        this.updating = false;
    }

    boolean canStep(final EditBox box) {
        return true;
    }

    /** A number with - and + buttons; Shift changes it by 10 and Ctrl by 100. */
    final EditBox numberField(final int x, final int y, final int width, final IntConsumer onChange) {
        final EditBox box = addRenderableWidget(new EditBox(this.font, x + 17, y, width - 34, 20, Component.empty()));
        box.setMaxLength(9);
        box.setFilter(text -> text.matches("-?\\d*"));
        box.setResponder(text -> {
            if (!this.updating && text.matches("-?\\d+")) {
                onChange.accept(Integer.parseInt(text));
            }
        });
        addRenderableWidget(Button.builder(Component.literal("-"), button -> step(box, -1)).bounds(x, y, 16, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), button -> step(box, 1)).bounds(x + width - 16, y, 16, 20).build());
        return box;
    }

    private void step(final EditBox box, final int direction) {
        if (canStep(box) && box.getValue().matches("-?\\d+")) {
            final int amount = hasControlDown() ? 100 : hasShiftDown() ? 10 : 1;
            box.setValue(String.valueOf(Integer.parseInt(box.getValue()) + direction * amount));
            updateFields();
        }
    }

    /** Keeps the world sharp behind the screen, so that changes can be seen. */
    @Override
    public void renderBackground(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
