package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.printer.CreativePaste;
import com.github.lunatrius.schematica.client.printer.PrintEstimate;
import com.github.lunatrius.schematica.client.printer.Printer;
import com.github.lunatrius.schematica.config.ClientConfig;
import com.github.lunatrius.schematica.schematic.ReplaceMode;
import com.github.lunatrius.schematica.schematic.ReplaceMode.Decision;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;

/** What the printer may do, what that means here, and the button to start it. */
public class PrintScreen extends ModScreen {
    private static final int RECOUNT_TICKS = 40;
    private static final ItemStack WORLD = new ItemStack(Items.STONE);
    private static final ItemStack SOLID = new ItemStack(Items.BRICKS);
    private static final ItemStack LOOSE = new ItemStack(Items.POPPY);

    /** The last complete one, shown while the next one is counting. */
    private PrintEstimate estimate;
    private PrintEstimate next;
    private int ticks;
    private UiButton start;

    public PrintScreen() {
        super(Tab.PRINT);
    }

    @Override
    void initContent() {
        final ReplaceMode[] modes = ReplaceMode.values();
        final int width = (this.w - (modes.length - 1) * GAP) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            addRenderableWidget(new ModeButton(this.x + i * (width + GAP), this.y + 11, width, modes[i]));
        }
        addToggle(0, "protectBlockEntities", ClientConfig.PROTECT_BLOCK_ENTITIES);
        addToggle(1, "skipMissing", ClientConfig.SKIP_MISSING);
        addToggle(2, "layerByLayer", ClientConfig.LAYER_BY_LAYER);
        this.start = addRenderableWidget(new UiButton(this.x, bottom() - 20, this.w, 20, Component.empty(), this::startOrStop));
        updateStart();
        if (this.estimate == null && this.next == null) {
            recount();
        }
    }

    private void addToggle(final int row, final String option, final ModConfigSpec.BooleanValue value) {
        final UiButton toggle = new ToggleRow(this.x, this.y + 62 + row * 14, this.w, Component.translatable("schematica.config." + option), value::get, () -> {
            value.set(!value.get());
            value.save();
            onOptionChanged();
        });
        addRenderableWidget(toggle.tooltip(Component.translatable("schematica.config." + option + ".tooltip")));
    }

    private void onOptionChanged() {
        Printer.restart();
        this.estimate = null;
        recount();
    }

    private void recount() {
        this.next = new PrintEstimate(this.placement);
        proceed(20_000_000);
    }

    private void proceed(final long nanos) {
        if (this.next != null && this.next.proceed(nanos)) {
            this.estimate = this.next;
            this.next = null;
            this.ticks = 0;
        }
    }

    private static boolean isRunning() {
        return Printer.isEnabled() || CreativePaste.isRunning();
    }

    private void startOrStop() {
        final boolean wasRunning = isRunning();
        Printer.toggle();
        if (!wasRunning && isRunning()) {
            onClose();
        }
    }

    /** The key opens this tab, and pressed again it starts to print. */
    @Override
    void onOwnKey() {
        if (this.placement == null) {
            onClose();
        } else {
            startOrStop();
        }
    }

    private void updateStart() {
        final boolean running = isRunning();
        this.start.setMessage(Component.translatable(running ? "schematica.gui.stopprint" : "schematica.gui.startprint"));
        this.start.fill(running ? Ui.STOP : Ui.GO);
    }

    @Override
    public void tick() {
        if (this.placement == null) {
            return;
        }
        updateStart();
        if (this.next != null) {
            proceed(10_000_000);
        } else if (++this.ticks >= RECOUNT_TICKS && !CreativePaste.isRunning()) {
            this.next = new PrintEstimate(this.placement);
        }
    }

    @Override
    void renderContent(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        label(graphics, Component.translatable("schematica.gui.existingblocks"), this.x, this.y, Ui.DIM);
        final ReplaceMode mode = ClientConfig.REPLACE_MODE.get();
        graphics.drawWordWrap(this.font, mode.getDescription(), this.x, this.y + 39, this.w, 0xFF000000 | (mode == ReplaceMode.SOLID_WITH_EMPTY ? Ui.YELLOW : 0xD5DDEB));

        final int top = this.y + 107;
        final int width = (this.w - 3 * GAP) / 4;
        cell(graphics, 0, top, width, "place", Decision.PLACE, Ui.GREEN);
        cell(graphics, 1, top, width, "replace", Decision.REPLACE, Ui.YELLOW);
        cell(graphics, 2, top, width, "remove", Decision.REMOVE, Ui.RED);
        cell(graphics, 3, top, width, "blocked", Decision.BLOCKED, Ui.DIM);

        final int line = top + 27;
        if (CreativePaste.isRunning()) {
            Ui.box(graphics, this.x, line, this.w, 9, Ui.INSET, Ui.LINE);
            graphics.fill(this.x + 1, line + 1, this.x + 1 + Math.round((this.w - 2) * CreativePaste.getProgress()), line + 8, Ui.ACCENT);
        } else {
            final boolean partial = this.estimate != null && this.estimate.isPartial();
            Ui.text(graphics, this.font, Component.translatable(partial ? "schematica.gui.partial"
                    : CreativePaste.isPossible() ? "schematica.gui.creativeprint" : "schematica.gui.survivalprint"), this.x, line, this.w, partial ? Ui.YELLOW : Ui.DIM);
        }
    }

    private void cell(final GuiGraphics graphics, final int index, final int top, final int width, final String key, final Decision decision, final int color) {
        final int left = this.x + index * (width + GAP);
        Ui.box(graphics, left, top, width, 24, Ui.INSET, Ui.LINE);
        final int count = this.estimate == null ? -1 : this.estimate.get(decision);
        graphics.drawCenteredString(this.font, count < 0 ? "..." : Ui.number(count), left + width / 2, top + 3, count <= 0 ? Ui.FAINT : color);
        graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.estimate." + key), left + width / 2, top + 13, Ui.DIM);
    }

    /** Shows what becomes of a block that is already there. */
    private final class ModeButton extends UiButton {
        private final ReplaceMode mode;

        ModeButton(final int x, final int y, final int width, final ReplaceMode mode) {
            super(x, y, width, 24, mode.getTranslatedName(), () -> {
                ClientConfig.REPLACE_MODE.set(mode);
                ClientConfig.REPLACE_MODE.save();
                onOptionChanged();
            });
            this.mode = mode;
            selectedIf(() -> ClientConfig.REPLACE_MODE.get() == mode);
            tooltip(mode.getTranslatedName());
        }

        @Override
        void renderFace(final GuiGraphics graphics) {
            final int left = getX() + getWidth() / 2 - 25;
            final int top = getY() + 4;
            graphics.renderItem(WORLD, left, top);
            if (this.mode == ReplaceMode.KEEP_SOLID) {
                Ui.glyph(graphics, Ui.CROSS, left + 21, top + 5, 0xFF000000 | Ui.RED);
            } else {
                Ui.glyph(graphics, Ui.ARROW, left + 21, top + 5, 0xFFFFFFFF);
            }
            switch (this.mode) {
                case KEEP_SOLID, SOLID_WITH_SOLID -> graphics.renderItem(SOLID, left + 34, top);
                case SOLID_WITH_ANY -> {
                    graphics.renderItem(SOLID, left + 31, top);
                    graphics.renderItem(LOOSE, left + 39, top);
                }
                case SOLID_WITH_EMPTY -> {
                    for (int i = 0; i < 14; i += 4) {
                        final int color = 0xFFB9C6DC;
                        graphics.fill(left + 35 + i, top + 1, left + 37 + i, top + 2, color);
                        graphics.fill(left + 35 + i, top + 14, left + 37 + i, top + 15, color);
                        graphics.fill(left + 35, top + 1 + i, left + 36, top + 3 + i, color);
                        graphics.fill(left + 48, top + 1 + i, left + 49, top + 3 + i, color);
                    }
                }
            }
        }
    }
}
