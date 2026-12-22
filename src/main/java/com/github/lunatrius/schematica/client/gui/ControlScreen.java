package com.github.lunatrius.schematica.client.gui;

import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.client.LayerMode;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.client.printer.Printer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Moves the loaded schematic and chooses which layers are shown. */
public class ControlScreen extends NumberScreen {
    private static final Component NO_SCHEMATIC = Component.translatable("schematica.gui.noschematic");

    private final Placement placement = ClientSchematic.get();
    private final List<EditBox> position = new ArrayList<>();
    private EditBox layer;

    public ControlScreen() {
        super(Component.translatable("schematica.gui.moveschematic"));
    }

    private int top() {
        return this.height / 2 - 95;
    }

    @Override
    protected void init() {
        this.position.clear();
        final int x = this.width / 2 - 70;
        final int y = top();
        if (this.placement != null) {
            for (final Direction.Axis axis : Direction.Axis.VALUES) {
                this.position.add(numberField(x, y + axis.ordinal() * 24, 140, value -> {
                    final BlockPos origin = this.placement.getOrigin();
                    this.placement.setOrigin(origin.relative(axis, value - origin.get(axis)));
                }));
            }
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.movehere"), button -> {
                this.placement.moveTo(this.minecraft.player);
                updateFields();
            }).bounds(x, y + 76, 140, 20).build());

            addRenderableWidget(Button.builder(this.placement.getLayerMode().getName(), button -> {
                this.placement.setLayerMode(this.placement.getLayerMode().next());
                button.setMessage(this.placement.getLayerMode().getName());
                updateFields();
            }).bounds(x, y + 100, 68, 20).build());
            this.layer = numberField(x + 72, y + 100, 68, this.placement::setLayer);

            addRenderableWidget(Button.builder(visibilityText(), button -> {
                this.placement.toggleVisible();
                button.setMessage(visibilityText());
            }).bounds(x, y + 124, 68, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.unload"), button -> {
                ClientSchematic.unload();
                onClose();
            }).bounds(x + 72, y + 124, 68, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.rotate"), button -> {
                this.placement.rotate();
                updateFields();
            }).bounds(x, y + 148, 68, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.flip"), button -> this.placement.mirror(this.minecraft.player))
                    .bounds(x + 72, y + 148, 68, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.materials"), button -> this.minecraft.setScreen(new MaterialsScreen()))
                    .bounds(x, y + 172, 68, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("schematica.gui.printer"), button -> {
                onClose();
                Printer.toggle();
            }).bounds(x + 72, y + 172, 68, 20).build());
            updateFields();
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(x, y + 196, 140, 20).build());
    }

    private Component visibilityText() {
        return Component.translatable(this.placement.isVisible() ? "schematica.gui.hide" : "schematica.gui.show");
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
        this.layer.setValue(String.valueOf(this.placement.getLayer()));
        this.layer.setEditable(this.placement.getLayerMode() != LayerMode.ALL);
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        final int y = top();
        graphics.drawCenteredString(this.font, this.title, this.width / 2, y - 16, 0xFFFFFF);
        if (this.placement == null) {
            graphics.drawCenteredString(this.font, NO_SCHEMATIC, this.width / 2, y + 60, 0xA0A0A0);
            return;
        }
        for (int i = 0; i < AXES.length; i++) {
            graphics.drawString(this.font, AXES[i], this.width / 2 - 84, y + i * 24 + 6, 0xFFFFFF);
        }
    }
}
