package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.client.LayerMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Moves the loaded schematic and chooses which layers are shown. */
public class ControlScreen extends ModScreen {
    static final String[] AXES = { "X", "Y", "Z" };
    static final int[] AXIS_COLORS = { Ui.RED, Ui.GREEN, Ui.BLUE };

    private final List<EditBox> position = new ArrayList<>();
    private EditBox layer;

    public ControlScreen() {
        super(Tab.POSITION);
    }

    private int half() {
        return (this.w - 8) / 2;
    }

    private int right() {
        return this.x + this.w - half();
    }

    private int layersTop() {
        return this.y + 104;
    }

    @Override
    void initContent() {
        this.position.clear();
        for (final Direction.Axis axis : Direction.Axis.VALUES) {
            this.position.add(numberField(this.x + 12, this.y + 12 + axis.ordinal() * 21, half() - 12, value -> {
                final BlockPos origin = this.placement.getOrigin();
                this.placement.setOrigin(origin.relative(axis, value - origin.get(axis)));
            }));
        }
        addRenderableWidget(new UiButton(this.x, this.y + 76, half(), 20, Component.translatable("schematica.gui.movehere"), () -> {
            this.placement.moveTo(this.minecraft.player);
            updateFields();
        }));

        final int right = right();
        addRenderableWidget(new UiButton(right, this.y + 12, half(), 18, Component.translatable("schematica.gui.rotate"), () -> {
            this.placement.rotate();
            updateFields();
        }));
        final int quarter = (half() - GAP) / 2;
        addRenderableWidget(new UiButton(right, this.y + 33, quarter, 18, Component.translatable("schematica.gui.flip"),
                () -> this.placement.mirror(this.minecraft.player)));
        addRenderableWidget(new UiButton(right + half() - quarter, this.y + 33, quarter, 18, Component.translatable("schematica.gui.turnover"),
                () -> this.placement.mirror(Direction.Axis.Y)).tooltip(Component.translatable("schematica.gui.turnover.tooltip")));
        final UiButton[] visibility = new UiButton[1];
        visibility[0] = addRenderableWidget(new UiButton(right, this.y + 54, half(), 18, visibilityText(), () -> {
            this.placement.toggleVisible();
            visibility[0].setMessage(visibilityText());
        }));
        addRenderableWidget(new UiButton(right, this.y + 76, half(), 20, Component.translatable("schematica.gui.unload"), () -> {
            ClientSchematic.unload();
            onClose();
        }).fill(Ui.STOP));

        final LayerMode[] modes = LayerMode.values();
        final int width = (this.w - (modes.length - 1) * GAP) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            final LayerMode mode = modes[i];
            addRenderableWidget(new UiButton(this.x + i * (width + GAP), layersTop() + 12, width, 18, mode.getName(), () -> {
                this.placement.setLayerMode(mode);
                updateFields();
            }).selectedIf(() -> this.placement.getLayerMode() == mode));
        }
        this.layer = numberField(this.x + 60, layersTop() + 34, half() - 12, value -> this.placement.setLayer(value - 1));
        updateFields();
    }

    private Component visibilityText() {
        return Component.translatable(this.placement.isVisible() ? "schematica.gui.hidepreview" : "schematica.gui.showpreview");
    }

    @Override
    boolean canStep(final EditBox box) {
        return box != this.layer || this.placement.getLayerMode() != LayerMode.ALL;
    }

    @Override
    void fillFields() {
        for (final Direction.Axis axis : Direction.Axis.VALUES) {
            this.position.get(axis.ordinal()).setValue(String.valueOf(this.placement.getOrigin().get(axis)));
        }
        this.layer.setValue(String.valueOf(this.placement.getLayer() + 1));
        this.layer.setEditable(this.placement.getLayerMode() != LayerMode.ALL);
    }

    @Override
    void renderContent(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        label(graphics, Component.translatable("schematica.gui.position"), this.x, this.y, Ui.DIM);
        label(graphics, Component.translatable("schematica.gui.operations"), right(), this.y, Ui.DIM);
        for (int i = 0; i < AXES.length; i++) {
            graphics.drawString(this.font, AXES[i], this.x + 1, this.y + 17 + i * 21, AXIS_COLORS[i]);
        }
        Ui.text(graphics, this.font, Component.translatable("schematica.gui.layersection"), this.x, layersTop(), this.w, Ui.DIM);
        final boolean all = this.placement.getLayerMode() == LayerMode.ALL;
        label(graphics, Component.translatable("schematica.gui.layernumber"), this.x, layersTop() + 39, all ? Ui.FAINT : Ui.TEXT);
        label(graphics, Component.translatable("schematica.gui.of", this.placement.getSchematic().getHeight()), this.x + 54 + half(), layersTop() + 39, all ? Ui.FAINT : Ui.DIM);
    }
}
