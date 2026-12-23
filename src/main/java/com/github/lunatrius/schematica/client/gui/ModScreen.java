package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.client.KeyBindings;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.schematic.Schematic;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The window of the mod. Every tab is a screen of its own with the same frame. It stays at the left, so that the
 * building can be seen while its options change.
 */
public abstract class ModScreen extends Screen {
    public enum Tab {
        LOAD(Items.CHEST, KeyBindings.LOAD, LoadScreen::new, false),
        POSITION(Items.COMPASS, KeyBindings.CONTROL, ControlScreen::new, true),
        PRINT(Items.BRICKS, KeyBindings.PRINTER_TOGGLE, PrintScreen::new, true),
        MATERIALS(Items.HOPPER, KeyBindings.MATERIALS, MaterialsScreen::new, true),
        CHESTS(Items.BARREL, KeyBindings.CHESTS, ChestsScreen::new, false),
        SWAP(Items.PISTON, KeyBindings.SWAP, SwapScreen::new, true),
        SAVE(Items.WRITABLE_BOOK, KeyBindings.SAVE, SaveScreen::new, false);

        private final ItemStack icon;
        private final KeyMapping key;
        private final Supplier<ModScreen> screen;
        /** Useless without a schematic. */
        private final boolean needsSchematic;

        Tab(final Item icon, final KeyMapping key, final Supplier<ModScreen> screen, final boolean needsSchematic) {
            this.icon = new ItemStack(icon);
            this.key = key;
            this.screen = screen;
            this.needsSchematic = needsSchematic;
        }

        Component title() {
            return Component.translatable("schematica.tab." + name().toLowerCase(Locale.ROOT));
        }

        public ModScreen open() {
            return this.screen.get();
        }
    }

    private static final int TAB_HEIGHT = 32;
    private static final int STATUS_HEIGHT = 15;
    static final int GAP = 4;

    final Tab tab;
    final Placement placement = ClientSchematic.get();
    private WindowFrame frame;
    @Nullable
    private WindowFrame.Grip grip;
    /** The window and the mouse when the drag began. */
    private WindowFrame dragFrame;
    private double dragX;
    private double dragY;
    private long lastBarClick;
    /** The area for the content of the tab. */
    int x;
    int y;
    int w;
    int h;
    /** Set while the fields are filled by the program, so that they do not write back. */
    private boolean updating;

    ModScreen(final Tab tab) {
        super(tab.title());
        this.tab = tab;
    }

    @Override
    protected final void init() {
        this.frame = new WindowFrame(this.width, this.height);
        this.x = this.frame.x + 8;
        this.y = this.frame.y + TAB_HEIGHT + STATUS_HEIGHT + 6;
        this.w = this.frame.width - 16;
        this.h = this.frame.y + this.frame.height - 7 - this.y;

        final Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final int from = this.frame.x + 1 + (this.frame.width - 2) * i / tabs.length;
            final int to = this.frame.x + 1 + (this.frame.width - 2) * (i + 1) / tabs.length;
            addRenderableWidget(new TabButton(from, this.frame.y + 1, to - from, tabs[i]));
        }
        addRenderableWidget(new UiButton(this.x + this.w - 9, barTop() + 1, 13, 13, Component.translatable("schematica.gui.close"),
                () -> this.minecraft.setScreen(null)).glyph(Ui.CROSS, Ui.DIM));
        if (this.tab.needsSchematic && this.placement == null) {
            addRenderableWidget(new UiButton(this.x + this.w / 2 - 70, this.y + this.h / 2, 140, 20, Component.translatable("schematica.gui.loadfirst"),
                    () -> this.minecraft.setScreen(Tab.LOAD.open())).fill(Ui.GO));
        } else {
            initContent();
        }
    }

    private int barTop() {
        return this.frame.y + TAB_HEIGHT;
    }

    /** Also called again while the window changes its size, so it must keep what the player entered. */
    abstract void initContent();

    /** Texts and pictures of the tab, on top of the panel. */
    void renderContent(final GuiGraphics graphics, final int mouseX, final int mouseY) {}

    final int bottom() {
        return this.y + this.h;
    }

    final void label(final GuiGraphics graphics, final Component text, final int left, final int top, final int color) {
        graphics.drawString(this.font, text, left, top, color);
    }

    @Override
    public final void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (this.placement == null) {
            graphics.drawString(this.font, Component.translatable("schematica.gui.noschematic"), this.x, barTop() + 4, Ui.DIM);
            if (this.tab.needsSchematic) {
                graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.needsschematic"), this.x + this.w / 2, this.y + this.h / 2 - 16, Ui.DIM);
                return;
            }
        } else {
            final Schematic schematic = this.placement.getSchematic();
            final String size = schematic.getWidth() + " x " + schematic.getHeight() + " x " + schematic.getLength();
            graphics.drawString(this.font, size, this.x + this.w - 14 - this.font.width(size), barTop() + 4, Ui.DIM);
            Ui.text(graphics, this.font, Component.literal(this.placement.getName()), this.x, barTop() + 4, this.w - this.font.width(size) - 22, Ui.BLUE);
        }
        renderContent(graphics, mouseX, mouseY);
    }

    /** Only the panel, so that the world stays sharp behind it and changes can be seen. */
    @Override
    public final void renderBackground(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        final WindowFrame.Grip active = this.grip != null ? this.grip : gripAt(mouseX, mouseY);
        WindowFrame.showCursor(active);
        final int left = this.frame.x;
        final int right = left + this.frame.width;
        final int bottom = this.frame.y + this.frame.height;
        Ui.box(graphics, left, this.frame.y, this.frame.width, this.frame.height, Ui.PANEL, active != null && !active.move() ? Ui.ACCENT : Ui.EDGE);
        final int line = barTop();
        graphics.fill(left + 1, this.frame.y + 1, right - 1, line, Ui.HEADER);
        graphics.fill(left + 1, line, right - 1, line + STATUS_HEIGHT, active != null && active.move() ? Ui.BUTTON_OFF : Ui.INSET);
        graphics.fill(left + 1, line + STATUS_HEIGHT, right - 1, line + STATUS_HEIGHT + 1, Ui.LINE);
        // The corner that everybody pulls at.
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j <= i; j++) {
                graphics.fill(right - 3 - j * 2, bottom - 7 + i * 2, right - 2 - j * 2, bottom - 6 + i * 2, 0xFF000000 | Ui.DIM);
            }
        }
    }

    @Nullable
    private WindowFrame.Grip gripAt(final double mouseX, final double mouseY) {
        final WindowFrame.Grip found = this.frame.gripAt(mouseX, mouseY, barTop(), barTop() + STATUS_HEIGHT);
        // The button to close is on the bar.
        return found != null && found.move() && mouseX >= this.x + this.w - 10 ? null : found;
    }

    @Override
    public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
        final WindowFrame.Grip found = button == 0 ? gripAt(mouseX, mouseY) : null;
        if (found == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        final long now = Util.getMillis();
        if (found.move() && now - this.lastBarClick < 300) {
            WindowFrame.reset();
            rebuildWidgets();
            return true;
        }
        this.lastBarClick = found.move() ? now : 0;
        this.grip = found;
        this.dragFrame = this.frame;
        this.dragX = mouseX;
        this.dragY = mouseY;
        return true;
    }

    @Override
    public boolean mouseDragged(final double mouseX, final double mouseY, final int button, final double movedX, final double movedY) {
        if (this.grip == null) {
            return super.mouseDragged(mouseX, mouseY, button, movedX, movedY);
        }
        this.dragFrame.drag(this.grip, (int) Math.round(mouseX - this.dragX), (int) Math.round(mouseY - this.dragY));
        final WindowFrame next = new WindowFrame(this.width, this.height);
        if (next.x != this.frame.x || next.y != this.frame.y || next.width != this.frame.width || next.height != this.frame.height) {
            // Grabbing the bar again right after moving the window is no double click.
            this.lastBarClick = 0;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(final double mouseX, final double mouseY, final int button) {
        if (this.grip != null && button == 0) {
            this.grip = null;
            WindowFrame.save();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        WindowFrame.showCursor(null);
    }

    /** The key of a tab switches to it, or closes the window if it is already open. */
    @Override
    public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers) {
        if (!(getFocused() instanceof EditBox box && box.isFocused())) {
            for (final Tab other : Tab.values()) {
                if (!other.key.isUnbound() && other.key.matches(keyCode, scanCode)) {
                    if (other != this.tab) {
                        this.minecraft.setScreen(other.open());
                    } else {
                        onOwnKey();
                    }
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    void onOwnKey() {
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Fills all number fields with the current values. */
    void fillFields() {}

    final void updateFields() {
        this.updating = true;
        fillFields();
        this.updating = false;
    }

    /** A number with - and + buttons; Shift changes it by 10 and Ctrl by 100. */
    final EditBox numberField(final int left, final int top, final int width, final IntConsumer onChange) {
        final EditBox box = addRenderableWidget(new EditBox(this.font, left + 19, top, width - 38, 18, CommonComponents.EMPTY));
        box.setMaxLength(9);
        box.setFilter(text -> text.matches("-?\\d*"));
        box.setResponder(text -> {
            if (!this.updating && text.matches("-?\\d+")) {
                onChange.accept(Integer.parseInt(text));
            }
        });
        final Component hint = Component.translatable("schematica.gui.stephint");
        addRenderableWidget(new UiButton(left, top, 18, 18, Component.literal("-"), () -> step(box, -1)).tooltip(hint));
        addRenderableWidget(new UiButton(left + width - 18, top, 18, 18, Component.literal("+"), () -> step(box, 1)).tooltip(hint));
        return box;
    }

    boolean canStep(final EditBox box) {
        return true;
    }

    private void step(final EditBox box, final int direction) {
        if (canStep(box) && box.getValue().matches("-?\\d+")) {
            final int amount = hasControlDown() ? 100 : hasShiftDown() ? 10 : 1;
            box.setValue(String.valueOf(Integer.parseInt(box.getValue()) + direction * amount));
            updateFields();
        }
    }

    private final class TabButton extends UiButton {
        private final Tab target;

        TabButton(final int x, final int y, final int width, final Tab target) {
            super(x, y, width, TAB_HEIGHT - 1, target.title(), () -> {
                if (target != ModScreen.this.tab) {
                    ModScreen.this.minecraft.setScreen(target.open());
                }
            });
            this.target = target;
            if (!target.key.isUnbound()) {
                tooltip(Component.translatable("schematica.gui.tabkey", target.title(), target.key.getTranslatedKeyMessage()));
            }
        }

        @Override
        protected void renderWidget(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
            final boolean current = this.target == ModScreen.this.tab;
            if (current || isHoveredOrFocused()) {
                graphics.fill(getX(), getY(), getRight(), getBottom(), current ? Ui.INSET : 0x30FFFFFF);
            }
            if (current) {
                graphics.fill(getX(), getY(), getRight(), getY() + 2, Ui.ACCENT);
            }
            graphics.renderItem(this.target.icon, getX() + getWidth() / 2 - 8, getY() + 4);
            final var font = Minecraft.getInstance().font;
            renderScrollingString(graphics, font, getMessage(), getX() + 1, getY() + 20, getRight() - 1, getBottom(), 0xFF000000 | (current ? Ui.TEXT : Ui.DIM));
        }
    }
}
