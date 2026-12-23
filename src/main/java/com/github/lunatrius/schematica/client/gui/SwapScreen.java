package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.schematic.BlockSwaps;
import com.github.lunatrius.schematica.schematic.BlockSwaps.Source;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;

import java.util.List;
import java.util.Locale;

/** Every kind of block in the schematic, each with the block that takes its place. */
public class SwapScreen extends ModScreen {
    private static boolean onlyMissing;

    private final List<Source> sources = this.placement == null ? List.of() : BlockSwaps.list(this.placement.getOriginal());
    private final boolean anyMissing = this.sources.stream().anyMatch(source -> source.block() == null);
    private EditBox search;
    private SourceList list;
    /** Kept while a block is being chosen. */
    private String searchText = "";
    private double scroll;

    public SwapScreen() {
        super(Tab.SWAP);
    }

    static ItemStack icon(final Block block) {
        if (block instanceof LiquidBlock) {
            return new ItemStack(block == Blocks.LAVA ? Items.LAVA_BUCKET : Items.WATER_BUCKET);
        }
        return new ItemStack(block.asItem());
    }

    private boolean isFiltered() {
        return onlyMissing && this.anyMissing;
    }

    @Override
    void initContent() {
        if (this.list != null) {
            this.scroll = this.list.getScrollAmount();
        }
        this.search = addRenderableWidget(new EditBox(this.font, this.x, this.y, this.anyMissing ? this.w - 128 : this.w, 16, Component.translatable("schematica.gui.search")));
        this.search.setHint(Component.translatable("schematica.gui.search").withColor(Ui.FAINT));
        this.search.setValue(this.searchText);
        this.search.setResponder(text -> {
            this.searchText = text;
            this.list.fill();
            this.list.setScrollAmount(0);
        });
        if (this.anyMissing) {
            addRenderableWidget(new ToggleRow(this.x + this.w - 122, this.y + 2, 122, Component.translatable("schematica.gui.onlymissing"), this::isFiltered, () -> {
                onlyMissing = !onlyMissing;
                this.list.fill();
                this.list.setScrollAmount(0);
            }));
        }
        this.list = addRenderableWidget(new SourceList(this.x, this.y + 20, this.w, this.h - 33));
        this.list.fill();
        this.list.setScrollAmount(this.scroll);
    }

    @Override
    void renderContent(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        final long missing = this.sources.stream().filter(source -> source.block() == null && !this.placement.getSwaps().containsKey(source.id())).count();
        Ui.text(graphics, this.font, missing > 0 ? Component.translatable("schematica.gui.missingkinds", missing) : Component.translatable("schematica.gui.swaphint"),
                this.x, bottom() - 9, this.w, missing > 0 ? Ui.YELLOW : Ui.DIM);
        if (this.list.children().isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.nothingfound"), this.x + this.w / 2, this.y + this.h / 2, Ui.DIM);
        }
    }

    private void choose(final Source source) {
        this.minecraft.setScreen(new BlockPickerScreen(this, source, target -> this.placement.swap(source.id(), target)));
    }

    static Component name(final Source source) {
        if (source.block() != null) {
            return source.block().getName();
        }
        // There is no translation without the mod, so make its id readable.
        final String words = source.id().substring(source.id().indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
        return Component.literal(words.isEmpty() ? source.id() : Character.toUpperCase(words.charAt(0)) + words.substring(1));
    }

    private final class SourceList extends UiList<Row> {
        SourceList(final int x, final int y, final int width, final int height) {
            super(x, y, width, height, 24);
        }

        void fill() {
            final String wanted = SwapScreen.this.searchText.strip().toLowerCase(Locale.ROOT);
            replaceEntries(SwapScreen.this.sources.stream()
                    .filter(source -> !isFiltered() || source.block() == null)
                    .filter(source -> source.id().contains(wanted) || name(source).getString().toLowerCase(Locale.ROOT).contains(wanted))
                    .map(Row::new).toList());
            clampScrollAmount();
        }
    }

    private final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final Source source;
        private final ItemStack icon;
        private final UiButton target;
        private final UiButton reset;

        Row(final Source source) {
            this.source = source;
            this.icon = source.block() == null ? ItemStack.EMPTY : icon(source.block());
            this.target = new TargetButton(this);
            this.reset = new UiButton(0, 0, 16, 18, Component.translatable("schematica.gui.keeporiginal"), () -> SwapScreen.this.placement.swap(source.id(), null))
                    .glyph(Ui.CROSS, Ui.RED).tooltip(Component.translatable("schematica.gui.keeporiginal"));
        }

        @Override
        public void render(final GuiGraphics graphics, final int index, final int top, final int left, final int width, final int height,
                final int mouseX, final int mouseY, final boolean hovering, final float partialTick) {
            final var font = SwapScreen.this.font;
            final boolean missing = this.source.block() == null;
            if (this.icon.isEmpty()) {
                graphics.drawCenteredString(font, "?", left + 9, top + 6, missing ? Ui.RED : Ui.DIM);
            } else {
                graphics.renderItem(this.icon, left + 1, top + 2);
            }
            final int middle = left + width * 45 / 100;
            Ui.text(graphics, font, name(this.source), left + 21, top + 1, middle - left - 24, missing ? Ui.RED : Ui.TEXT);
            final String mod = missing && this.source.id().contains(":") ? "  " + this.source.id().substring(0, this.source.id().indexOf(':')) : "";
            Ui.text(graphics, font, Component.literal("x " + Ui.number(this.source.count()) + mod), left + 21, top + 11, middle - left - 24, Ui.DIM);

            final boolean swapped = SwapScreen.this.placement.getSwaps().containsKey(this.source.id());
            Ui.glyph(graphics, Ui.ARROW, middle, top + 7, 0xFF000000 | (swapped ? Ui.GREEN : Ui.FAINT));
            this.target.setPosition(middle + 12, top + 1);
            this.target.setWidth(left + width - 18 - this.target.getX());
            this.target.render(graphics, mouseX, mouseY, partialTick);
            this.reset.visible = swapped;
            this.reset.setPosition(left + width - 16, top + 1);
            this.reset.render(graphics, mouseX, mouseY, partialTick);
            if (hovering && mouseX < middle) {
                setTooltipForNextRenderPass(Component.empty().append(name(this.source)).append("\n")
                        .append(Component.literal(this.source.id()).withColor(Ui.DIM)));
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.target, this.reset);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.target, this.reset);
        }
    }

    private final class TargetButton extends UiButton {
        private final Row row;

        TargetButton(final Row row) {
            super(0, 0, 100, 18, Component.translatable("schematica.gui.choose"), () -> choose(row.source));
            this.row = row;
        }

        @Override
        void renderFace(final GuiGraphics graphics) {
            final Block target = SwapScreen.this.placement.getSwaps().get(this.row.source.id());
            final var font = SwapScreen.this.font;
            if (target == null) {
                Ui.text(graphics, font, Component.translatable(this.row.source.block() == null ? "schematica.gui.leftout" : "schematica.gui.choose"),
                        getX() + 5, getY() + 5, getWidth() - 8, Ui.DIM);
            } else if (target.defaultBlockState().isAir()) {
                Ui.text(graphics, font, Component.translatable("schematica.gui.leaveout"), getX() + 5, getY() + 5, getWidth() - 8, Ui.YELLOW);
            } else {
                graphics.renderItem(icon(target), getX() + 2, getY() + 1);
                Ui.text(graphics, font, target.getName(), getX() + 20, getY() + 5, getWidth() - 23, Ui.GREEN);
            }
        }
    }
}
