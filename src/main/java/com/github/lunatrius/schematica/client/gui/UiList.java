package com.github.lunatrius.schematica.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

/** A list inside the panel instead of across the whole screen. */
abstract class UiList<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
    UiList(final int x, final int y, final int width, final int height, final int itemHeight) {
        super(Minecraft.getInstance(), width, height, y, itemHeight);
        setX(x);
    }

    @Override
    public int getRowWidth() {
        return this.width - 14;
    }

    @Override
    public int getRowLeft() {
        return getX() + 3;
    }

    @Override
    protected int getScrollbarPosition() {
        return getRight() - 7;
    }

    @Override
    protected void renderListBackground(final GuiGraphics graphics) {
        Ui.box(graphics, getX(), getY(), getWidth(), getHeight(), Ui.INSET, Ui.LINE);
    }

    @Override
    protected void enableScissor(final GuiGraphics graphics) {
        graphics.enableScissor(getX() + 1, getY() + 1, getRight() - 1, getBottom() - 1);
    }

    @Override
    protected void renderListSeparators(final GuiGraphics graphics) {}
}
