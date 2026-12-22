package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.Schematica;
import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.config.ClientConfig;
import com.github.lunatrius.schematica.schematic.SchematicReader;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Lists the schematic folder and loads the chosen file. */
public class LoadScreen extends Screen {
    private static final Component FOLDER_INFO = Component.translatable("schematica.gui.folderInfo");
    private static final Component NO_SCHEMATIC = Component.translatable("schematica.gui.noschematic");

    private final Path root = ClientConfig.getSchematicDirectory();
    private Path directory = this.root;
    private FileList list;
    private Button loadButton;

    public LoadScreen() {
        super(Component.translatable("schematica.gui.title"));
    }

    @Override
    protected void init() {
        try {
            Files.createDirectories(this.root);
        } catch (final IOException e) {
            Schematica.LOGGER.error("Could not create the schematic directory {}", this.root, e);
        }

        this.list = addRenderableWidget(new FileList(this.minecraft, this.width, this.height - 68, 20));
        final int y = this.height - 40;
        addRenderableWidget(Button.builder(Component.translatable("schematica.gui.openFolder"),
                button -> Util.getPlatform().openPath(this.root)).bounds(this.width / 2 - 154, y, 140, 20).build());
        this.loadButton = addRenderableWidget(Button.builder(Component.translatable("schematica.gui.load"),
                button -> activate(this.list.getSelected())).bounds(this.width / 2 - 10, y, 80, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL,
                button -> onClose()).bounds(this.width / 2 + 74, y, 80, 20).build());
        refresh();
    }

    private void refresh() {
        this.list.show(this.directory);
        this.loadButton.active = false;
    }

    private void activate(@Nullable final FileEntry entry) {
        if (entry == null) {
            return;
        }
        if (entry.isDirectory) {
            this.directory = entry.path;
            refresh();
        } else {
            onClose();
            ClientSchematic.load(entry.path);
        }
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 6, 0xFFFFFF);
        graphics.drawCenteredString(this.font, FOLDER_INFO, this.width / 2, this.height - 14, 0x808080);
        if (this.list.children().isEmpty()) {
            graphics.drawCenteredString(this.font, NO_SCHEMATIC, this.width / 2, this.height / 2 - 20, 0xA0A0A0);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private class FileList extends ObjectSelectionList<FileEntry> {
        FileList(final Minecraft minecraft, final int width, final int height, final int y) {
            super(minecraft, width, height, y, 20);
        }

        @Override
        public int getRowWidth() {
            return 300;
        }

        @Override
        public void setSelected(@Nullable final FileEntry entry) {
            super.setSelected(entry);
            LoadScreen.this.loadButton.active = entry != null;
        }

        void show(final Path directory) {
            clearEntries();
            super.setSelected(null);
            setScrollAmount(0);
            if (!directory.equals(LoadScreen.this.root)) {
                addEntry(new FileEntry(directory.getParent(), "..", true));
            }
            try (Stream<Path> stream = Files.list(directory)) {
                final List<Path> paths = stream
                        .sorted(Comparator.comparing((Path path) -> path.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                        .toList();
                paths.stream().filter(Files::isDirectory)
                        .forEach(path -> addEntry(new FileEntry(path, path.getFileName() + "/", true)));
                paths.stream().filter(path -> Files.isRegularFile(path) && SchematicReader.isSchematicFile(path))
                        .forEach(path -> addEntry(new FileEntry(path, path.getFileName().toString(), false)));
            } catch (final IOException e) {
                Schematica.LOGGER.error("Could not list {}", directory, e);
            }
        }
    }

    private class FileEntry extends ObjectSelectionList.Entry<FileEntry> {
        private final Path path;
        private final String label;
        private final boolean isDirectory;
        private final ItemStack icon;
        private long lastClick;

        FileEntry(final Path path, final String label, final boolean isDirectory) {
            this.path = path;
            this.label = label;
            this.isDirectory = isDirectory;
            this.icon = new ItemStack(isDirectory ? Items.CHEST : Items.GRASS_BLOCK);
        }

        @Override
        public Component getNarration() {
            return Component.literal(this.label);
        }

        @Override
        public void render(final GuiGraphics graphics, final int index, final int top, final int left, final int width, final int height,
                final int mouseX, final int mouseY, final boolean hovering, final float partialTick) {
            graphics.renderItem(this.icon, left + 2, top);
            graphics.drawString(LoadScreen.this.font, LoadScreen.this.font.plainSubstrByWidth(this.label, width - 28), left + 24, top + 4, 0xFFFFFF);
        }

        @Override
        public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
            final long now = Util.getMillis();
            if (this.isDirectory || now - this.lastClick < 250) {
                activate(this);
            }
            this.lastClick = now;
            return true;
        }
    }
}
