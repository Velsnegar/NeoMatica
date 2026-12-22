package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.client.Materials;
import com.github.lunatrius.schematica.client.Materials.Mark;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.client.Supplies;
import com.github.lunatrius.schematica.config.ClientConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** What the schematic needs and what is still to be collected. */
public class MaterialsScreen extends Screen {
    private static final int REFRESH_TICKS = 20;

    private enum Sort {
        MISSING("schematica.gui.materialmissing"), NAME("schematica.gui.materialname"), AMOUNT("schematica.gui.materialamount");

        final Component title;

        Sort(final String key) {
            this.title = Component.translatable(key);
        }

        static Sort current() {
            for (final Sort sort : values()) {
                if (sort.name().equalsIgnoreCase(ClientConfig.SORT_TYPE.get())) {
                    return sort;
                }
            }
            return MISSING;
        }
    }

    private static boolean showHidden;
    private static boolean showCollected = true;

    private final Placement placement = ClientSchematic.get();
    private ItemList list;
    private int ticks;

    public MaterialsScreen() {
        super(Component.translatable("schematica.gui.materials"));
    }

    @Override
    protected void init() {
        if (this.placement != null) {
            this.placement.getMaterials().countPlaced(this.placement);
            Supplies.query();
        }
        this.list = addRenderableWidget(new ItemList(this.minecraft, this.width, this.height - 84, 32));
        final int x = this.width / 2;
        addRenderableWidget(Button.builder(sortText(), button -> {
            ClientConfig.SORT_TYPE.set(Sort.values()[(Sort.current().ordinal() + 1) % Sort.values().length].name().toLowerCase(Locale.ROOT));
            ClientConfig.SORT_TYPE.save();
            button.setMessage(sortText());
            this.list.fill();
        }).bounds(x - 154, this.height - 48, 100, 20).build());
        addRenderableWidget(Button.builder(toggleText("schematica.gui.materialhidden", showHidden), button -> {
            showHidden = !showHidden;
            button.setMessage(toggleText("schematica.gui.materialhidden", showHidden));
            this.list.fill();
        }).bounds(x - 50, this.height - 48, 100, 20).build());
        addRenderableWidget(Button.builder(toggleText("schematica.gui.materialcollected", showCollected), button -> {
            showCollected = !showCollected;
            button.setMessage(toggleText("schematica.gui.materialcollected", showCollected));
            this.list.fill();
        }).bounds(x + 54, this.height - 48, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("schematica.gui.materialdump"), button -> dump())
                .bounds(x - 154, this.height - 24, 152, 20).build()).active = this.placement != null;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(x + 2, this.height - 24, 152, 20).build());
        this.list.fill();
    }

    private static Component sortText() {
        return Component.translatable("schematica.gui.materialsort", Sort.current().title);
    }

    private static Component toggleText(final String key, final boolean on) {
        return Component.translatable(key, Component.translatable(on ? "schematica.gui.on" : "schematica.gui.off"));
    }

    @Override
    public void tick() {
        // Counting looks at every block, so do it less often for huge schematics.
        if (this.placement != null && ++this.ticks % REFRESH_TICKS == 0) {
            Supplies.query();
            final long volume = (long) this.placement.getSchematic().getWidth() * this.placement.getSchematic().getHeight() * this.placement.getSchematic().getLength();
            if (this.ticks % (REFRESH_TICKS * (1 + volume / 500_000)) == 0) {
                this.placement.getMaterials().countPlaced(this.placement);
            }
        }
    }

    private void dump() {
        final Materials materials = this.placement.getMaterials();
        final String text = materials.getItems().stream().sorted(Comparator.comparing(item -> item.getDescription().getString()))
                .map(item -> materials.getRequired(item) + " x " + item.getDescription().getString()
                        + " (" + Component.translatable("schematica.gui.materialmissing").getString() + ": " + materials.getMissing(item) + ")")
                .collect(Collectors.joining("\n", "", "\n"));
        final Path file = this.minecraft.gameDirectory.toPath().resolve("schematica-materials.txt");
        try {
            Files.writeString(file, text);
            Util.getPlatform().openPath(file);
        } catch (final IOException e) {
            Schematica.LOGGER.error("Cannot write {}", file, e);
        }
    }

    private static boolean isCollected(final Materials materials, final Item item) {
        return materials.getMissing(item) == 0 || materials.has(Mark.CHECKED, item);
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 6, 0xFFFFFF);
        if (this.placement == null) {
            graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.noschematic"), this.width / 2, this.height / 2 - 20, 0xA0A0A0);
            return;
        }
        final Materials materials = this.placement.getMaterials();
        final List<Item> needed = materials.getItems().stream().filter(item -> !materials.has(Mark.IGNORED, item)).toList();
        final long collected = needed.stream().filter(item -> isCollected(materials, item)).count();
        graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.materialprogress", collected, needed.size()),
                this.width / 2, 18, collected == needed.size() ? 0x55FF55 : 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private class ItemList extends ContainerObjectSelectionList<ItemEntry> {
        ItemList(final Minecraft minecraft, final int width, final int height, final int y) {
            super(minecraft, width, height, y, 22);
        }

        void fill() {
            if (MaterialsScreen.this.placement == null) {
                return;
            }
            final Materials materials = MaterialsScreen.this.placement.getMaterials();
            final Comparator<Item> byName = Comparator.comparing(item -> item.getDescription().getString());
            final Comparator<Item> order = switch (Sort.current()) {
                case NAME -> byName;
                case AMOUNT -> Comparator.<Item>comparingInt(materials::getRequired).reversed().thenComparing(byName);
                case MISSING -> Comparator.<Item>comparingInt(item -> materials.has(Mark.CHECKED, item) || materials.has(Mark.IGNORED, item) ? 0 : materials.getMissing(item))
                        .reversed().thenComparing(byName);
            };
            replaceEntries(materials.getItems().stream()
                    .filter(item -> showHidden || !materials.has(Mark.HIDDEN, item))
                    .filter(item -> showCollected || !isCollected(materials, item))
                    .sorted(order).map(item -> new ItemEntry(materials, item)).toList());
            clampScrollAmount();
        }

        @Override
        public int getRowWidth() {
            return Math.min(this.width - 30, 400);
        }

        @Override
        protected int getScrollbarPosition() {
            return getRowRight() + 6;
        }
    }

    private class ItemEntry extends ContainerObjectSelectionList.Entry<ItemEntry> {
        private final Materials materials;
        private final Item item;
        private final ItemStack stack;
        private final Button check;
        private final Button hide;
        private final Button ignore;

        ItemEntry(final Materials materials, final Item item) {
            this.materials = materials;
            this.item = item;
            this.stack = new ItemStack(item);
            this.check = Button.builder(Component.empty(), button -> toggle(Mark.CHECKED)).size(16, 16).build();
            this.hide = Button.builder(Component.translatable(materials.has(Mark.HIDDEN, item) ? "schematica.gui.show" : "schematica.gui.hide"),
                    button -> toggle(Mark.HIDDEN)).size(48, 18).build();
            this.ignore = Button.builder(Component.translatable(materials.has(Mark.IGNORED, item) ? "schematica.gui.materialuse" : "schematica.gui.materialignore"),
                    button -> toggle(Mark.IGNORED)).size(48, 18).build();
        }

        private void toggle(final Mark mark) {
            this.materials.toggle(mark, this.item);
            MaterialsScreen.this.list.fill();
        }

        @Override
        public void render(final GuiGraphics graphics, final int index, final int top, final int left, final int width, final int height,
                final int mouseX, final int mouseY, final boolean hovering, final float partialTick) {
            final boolean ignored = this.materials.has(Mark.IGNORED, this.item);
            final boolean complete = this.materials.getMissing(this.item) == 0;
            final boolean checked = this.materials.has(Mark.CHECKED, this.item);
            // Green: counted by the mod. Yellow: ticked by the player.
            this.check.setMessage(Component.literal(complete || checked ? "\u2714" : "").withColor(complete ? 0x55FF55 : 0xFFFF55));
            this.check.active = !complete && !ignored;
            this.check.setPosition(left, top + 1);
            this.check.render(graphics, mouseX, mouseY, partialTick);
            graphics.renderItem(this.stack, left + 20, top + 1);

            final int right = left + width - 100;
            this.hide.setPosition(right, top);
            this.hide.render(graphics, mouseX, mouseY, partialTick);
            this.ignore.setPosition(right + 50, top);
            this.ignore.render(graphics, mouseX, mouseY, partialTick);

            final int required = this.materials.getRequired(this.item);
            final int have = this.materials.getPlaced(this.item) + this.materials.getAvailable(this.item);
            final String amount = Math.min(have, required) + " / " + required;
            final var font = MaterialsScreen.this.font;
            final int color = ignored ? 0x707070 : complete ? 0x55FF55 : checked ? 0xFFFF55 : 0xFFFFFF;
            graphics.drawString(font, amount, right - 6 - font.width(amount), top + 5, color);
            final Component name = this.item.getDescription();
            final int space = right - 12 - font.width(amount) - (left + 42);
            graphics.drawString(font, font.width(name) <= space ? name.getString() : font.plainSubstrByWidth(name.getString(), space - 6) + "...",
                    left + 42, top + 5, color);

            if (mouseX >= left + 18 && mouseX < right - 4 && mouseY >= top && mouseY < top + height) {
                setTooltipForNextRenderPass(Component.translatable("schematica.gui.materialdetails", name, this.materials.getPlaced(this.item),
                        Materials.countInInventory(MaterialsScreen.this.minecraft.player, this.item), Supplies.count(this.item), this.materials.getMissing(this.item)));
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.check, this.hide, this.ignore);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.check, this.hide, this.ignore);
        }
    }
}
