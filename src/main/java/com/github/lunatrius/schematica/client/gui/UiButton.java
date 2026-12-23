package com.github.lunatrius.schematica.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.function.BooleanSupplier;

/** A flat button that can show a small picture and whether it is the chosen one. */
class UiButton extends AbstractButton {
    private final Runnable action;
    private int fill = Ui.BUTTON;
    private BooleanSupplier selected = () -> false;
    @Nullable
    private String[] glyph;
    private int glyphColor = 0xFFFFFFFF;

    UiButton(final int x, final int y, final int width, final int height, final Component message, final Runnable action) {
        super(x, y, width, height, message);
        this.action = action;
    }

    UiButton fill(final int color) {
        this.fill = color;
        return this;
    }

    UiButton selectedIf(final BooleanSupplier condition) {
        this.selected = condition;
        return this;
    }

    UiButton tooltip(final Component text) {
        setTooltip(Tooltip.create(text));
        return this;
    }

    /** Shown instead of the text, which is still read out. */
    UiButton glyph(final String[] picture, final int color) {
        this.glyph = picture;
        this.glyphColor = 0xFF000000 | color;
        return this;
    }

    final boolean isSelected() {
        return this.selected.getAsBoolean();
    }

    @Override
    public void onPress() {
        this.action.run();
    }

    @Override
    protected void renderWidget(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        final boolean chosen = isSelected();
        final boolean lit = this.active && isHoveredOrFocused();
        final int color = !this.active ? Ui.BUTTON_OFF : chosen ? 0xFF2A5B8F : this.fill != Ui.BUTTON ? this.fill : lit ? Ui.BUTTON_HOVER : Ui.BUTTON;
        Ui.box(graphics, getX(), getY(), getWidth(), getHeight(), color, chosen ? Ui.ACCENT : lit ? 0xFF9DB4DA : Ui.EDGE);
        if (this.active && !chosen) {
            graphics.fill(getX() + 1, getY() + 1, getRight() - 1, getY() + 2, 0x28FFFFFF);
        }
        renderFace(graphics);
    }

    void renderFace(final GuiGraphics graphics) {
        if (this.glyph != null) {
            Ui.glyph(graphics, this.glyph, getX() + (getWidth() - this.glyph[0].length()) / 2, getY() + (getHeight() - this.glyph.length) / 2,
                    this.active ? this.glyphColor : 0xFF000000 | Ui.FAINT);
        } else {
            renderScrollingString(graphics, Minecraft.getInstance().font, 3, 0xFF000000 | (this.active ? Ui.TEXT : Ui.FAINT));
        }
    }

    @Override
    protected void updateWidgetNarration(final NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
