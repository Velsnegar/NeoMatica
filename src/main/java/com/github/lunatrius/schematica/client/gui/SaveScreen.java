package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.AreaSelection;
import com.github.lunatrius.schematica.client.AreaSelection.Part;
import com.github.lunatrius.schematica.client.SchematicSaver;
import com.github.lunatrius.schematica.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fine-tunes the selected area and saves it. */
public class SaveScreen extends NumberScreen {
    private static final Part[] CORNERS = { Part.CORNER_1, Part.CORNER_2 };
    private static final Component NAME = Component.translatable("schematica.gui.filename");
    private static final Component SAVE = Component.translatable("schematica.gui.save");
    private static final Component OVERWRITE = Component.translatable("schematica.gui.overwrite").withColor(0xFF5555);

    private final List<EditBox> fields = new ArrayList<>();
    private EditBox name;
    private Button save;
    /** The existing file the player was asked about. */
    private String overwrite = "";
    /** Nothing was selected yet, so this screen starts with a single block. */
    private final boolean startedEmpty = AreaSelection.getCorner(Part.CORNER_1) == null && AreaSelection.getCorner(Part.CORNER_2) == null;

    public SaveScreen() {
        super(Component.translatable("schematica.gui.saveselection"));
    }

    @Override
    protected void init() {
        final BlockPos feet = this.minecraft.player.blockPosition();
        for (final Part corner : CORNERS) {
            if (AreaSelection.getCorner(corner) == null) {
                AreaSelection.setCorner(corner, feet);
            }
        }

        this.fields.clear();
        final int y = this.height / 2 - 75;
        for (final Part corner : CORNERS) {
            final int x = left(corner);
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.movehere"), button -> {
                AreaSelection.setCorner(corner, this.minecraft.player.blockPosition());
                updateFields();
            }).bounds(x, y + 72, 120, 20).build());
            for (final Direction.Axis axis : Direction.Axis.VALUES) {
                this.fields.add(numberField(x, y + axis.ordinal() * 24, 120, value -> {
                    final BlockPos pos = AreaSelection.getCorner(corner);
                    AreaSelection.setCorner(corner, pos.relative(axis, value - pos.get(axis)));
                }));
            }
        }

        addRenderableWidget(Button.builder(Component.translatable("schematica.gui.clear"), button -> {
            onClose();
            AreaSelection.clear();
        }).bounds(left(Part.CORNER_2) + 60, y + 94, 60, 20).build());

        final String oldName = this.name == null ? "" : this.name.getValue();
        this.name = addRenderableWidget(new EditBox(this.font, this.width / 2 - 70, y + 116, 200, 20, NAME));
        this.name.setMaxLength(100);
        this.name.setFilter(text -> text.chars().noneMatch(c -> c < ' ' || "\\/:*?\"<>|".indexOf(c) >= 0));
        this.save = addRenderableWidget(Button.builder(SAVE, button -> save()).bounds(this.width / 2 - 130, y + 142, 128, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).bounds(this.width / 2 + 2, y + 142, 128, 20).build());
        this.name.setResponder(text -> updateSaveButton());
        this.name.setValue(oldName);
        updateSaveButton();
        updateFields();
        setInitialFocus(this.name);
    }

    private int left(final Part corner) {
        return this.width / 2 + (corner == Part.CORNER_1 ? -126 : 14);
    }

    private void updateSaveButton() {
        this.overwrite = "";
        this.save.setMessage(SAVE);
        this.save.active = SchematicSaver.isSaveAllowed() && !fileName().isEmpty();
    }

    private String fileName() {
        final String text = this.name.getValue().strip();
        if (text.isEmpty() || text.toLowerCase(Locale.ROOT).endsWith(".nbt")) {
            return text;
        }
        return text + ".nbt";
    }

    private void save() {
        final String fileName = fileName();
        final BoundingBox box = AreaSelection.getBox();
        if (fileName.isEmpty() || box == null) {
            return;
        }
        final Path path = ClientConfig.getSchematicDirectory().resolve(fileName);
        if (Files.exists(path) && !this.overwrite.equals(fileName)) {
            this.overwrite = fileName;
            this.save.setMessage(OVERWRITE);
            return;
        }
        onClose();
        SchematicSaver.save(box, path);
    }

    @Override
    public void removed() {
        // Just looking at this screen must not leave a selection behind.
        final BoundingBox box = AreaSelection.getBox();
        if (this.startedEmpty && box != null && box.getXSpan() == 1 && box.getYSpan() == 1 && box.getZSpan() == 1) {
            AreaSelection.clear();
        }
    }

    @Override
    void fillFields() {
        for (int i = 0; i < this.fields.size(); i++) {
            this.fields.get(i).setValue(String.valueOf(AreaSelection.getCorner(CORNERS[i / 3]).get(Direction.Axis.VALUES[i % 3])));
        }
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        final int y = this.height / 2 - 75;
        graphics.drawCenteredString(this.font, this.title, this.width / 2, y - 28, 0xFFFFFF);
        graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.point.red"), left(Part.CORNER_1) + 60, y - 12, 0xFF5555);
        graphics.drawCenteredString(this.font, Component.translatable("schematica.gui.point.blue"), left(Part.CORNER_2) + 60, y - 12, 0x7777FF);
        for (final Part corner : CORNERS) {
            for (int i = 0; i < AXES.length; i++) {
                graphics.drawString(this.font, AXES[i], left(corner) - 12, y + i * 24 + 6, 0xFFFFFF);
            }
        }
        final BoundingBox box = AreaSelection.getBox();
        if (box != null) {
            graphics.drawCenteredString(this.font, Component.translatable("schematica.tool.size",
                    box.getXSpan(), box.getYSpan(), box.getZSpan()), this.width / 2, y + 100, 0xFFFFFF);
        }
        graphics.drawString(this.font, NAME, this.width / 2 - 130, y + 122, 0xFFFFFF);
    }
}
