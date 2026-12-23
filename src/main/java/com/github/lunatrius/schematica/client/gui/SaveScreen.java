package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.AreaSelection;
import com.github.lunatrius.schematica.client.AreaSelection.Part;
import com.github.lunatrius.schematica.client.SchematicSaver;
import com.github.lunatrius.schematica.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fine-tunes the selected area and saves it. */
public class SaveScreen extends ModScreen {
    private static final Part[] CORNERS = { Part.CORNER_1, Part.CORNER_2 };
    private static final Component NAME = Component.translatable("schematica.gui.filename");
    private static final Component SAVE = Component.translatable("schematica.gui.save");
    private static final Component OVERWRITE = Component.translatable("schematica.gui.overwrite");

    private final List<EditBox> fields = new ArrayList<>();
    private EditBox name;
    private UiButton save;
    /** The existing file the player was asked about. */
    private String overwrite = "";
    /** Nothing was selected yet, so this screen starts with a single block. */
    private final boolean startedEmpty = AreaSelection.getCorner(Part.CORNER_1) == null && AreaSelection.getCorner(Part.CORNER_2) == null;

    public SaveScreen() {
        super(Tab.SAVE);
    }

    @Override
    void initContent() {
        final BlockPos feet = this.minecraft.player.blockPosition();
        for (final Part corner : CORNERS) {
            if (AreaSelection.getCorner(corner) == null) {
                AreaSelection.setCorner(corner, feet);
            }
        }

        this.fields.clear();
        for (final Part corner : CORNERS) {
            final int left = left(corner);
            for (final Direction.Axis axis : Direction.Axis.VALUES) {
                this.fields.add(numberField(left + 12, this.y + 25 + axis.ordinal() * 21, half() - 12, value -> {
                    final BlockPos pos = AreaSelection.getCorner(corner);
                    AreaSelection.setCorner(corner, pos.relative(axis, value - pos.get(axis)));
                }));
            }
            addRenderableWidget(new UiButton(left, this.y + 89, half(), 18, Component.translatable("schematica.gui.movehere"), () -> {
                AreaSelection.setCorner(corner, this.minecraft.player.blockPosition());
                updateFields();
            }));
        }

        final String oldName = this.name == null ? "" : this.name.getValue();
        final int labelWidth = this.font.width(NAME) + 6;
        this.name = addRenderableWidget(new EditBox(this.font, this.x + labelWidth, this.y + 128, this.w - labelWidth, 18, NAME));
        this.name.setMaxLength(100);
        this.name.setFilter(text -> text.chars().noneMatch(c -> c < ' ' || "\\/:*?\"<>|".indexOf(c) >= 0));
        this.save = addRenderableWidget(new UiButton(right(), bottom() - 20, half(), 20, SAVE, this::save).fill(Ui.GO));
        addRenderableWidget(new UiButton(this.x, bottom() - 20, half(), 20, Component.translatable("schematica.gui.clearselection"), () -> {
            onClose();
            AreaSelection.clear();
        }));
        this.name.setResponder(text -> updateSaveButton());
        this.name.setValue(oldName);
        updateSaveButton();
        updateFields();
        setInitialFocus(this.name);
    }

    private int half() {
        return (this.w - 8) / 2;
    }

    private int right() {
        return this.x + this.w - half();
    }

    private int left(final Part corner) {
        return corner == Part.CORNER_1 ? this.x : right();
    }

    private void updateSaveButton() {
        this.overwrite = "";
        this.save.setMessage(SAVE);
        this.save.fill(Ui.GO);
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
            this.save.fill(Ui.STOP);
            return;
        }
        onClose();
        SchematicSaver.save(box, path);
    }

    @Override
    public void removed() {
        super.removed();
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
    void renderContent(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        label(graphics, Component.translatable("schematica.gui.saveselection"), this.x, this.y, Ui.DIM);
        label(graphics, Component.translatable("schematica.gui.point.red"), left(Part.CORNER_1), this.y + 14, Ui.RED);
        label(graphics, Component.translatable("schematica.gui.point.blue"), left(Part.CORNER_2), this.y + 14, Ui.BLUE);
        for (final Part corner : CORNERS) {
            for (int i = 0; i < ControlScreen.AXES.length; i++) {
                graphics.drawString(this.font, ControlScreen.AXES[i], left(corner) + 1, this.y + 30 + i * 21, ControlScreen.AXIS_COLORS[i]);
            }
        }
        final BoundingBox box = AreaSelection.getBox();
        if (box != null) {
            label(graphics, Component.translatable("schematica.tool.size", box.getXSpan(), box.getYSpan(), box.getZSpan()), this.x, this.y + 113, Ui.TEXT);
        }
        label(graphics, NAME, this.x, this.y + 133, Ui.TEXT);
    }
}
