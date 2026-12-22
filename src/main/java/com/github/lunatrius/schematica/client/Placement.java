package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.client.printer.Printer;
import com.github.lunatrius.schematica.client.render.SchematicRenderer;
import com.github.lunatrius.schematica.schematic.Schematic;
import com.github.lunatrius.schematica.schematic.SchematicTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** A schematic placed in the world, with how much of it is shown. */
public final class Placement {
    private final Materials materials;
    private Schematic schematic;
    private BlockPos origin = BlockPos.ZERO;
    private LayerMode layerMode = LayerMode.ALL;
    private int layer;
    private boolean visible = true;
    /** An odd number of quarter turns so far. */
    private boolean sideways;

    Placement(final String name, final Schematic schematic) {
        this.schematic = schematic;
        this.materials = new Materials(name, schematic);
    }

    public Schematic getSchematic() {
        return this.schematic;
    }

    public Materials getMaterials() {
        return this.materials;
    }

    public BlockPos getOrigin() {
        return this.origin;
    }

    public LayerMode getLayerMode() {
        return this.layerMode;
    }

    public int getLayer() {
        return this.layer;
    }

    public boolean isVisible() {
        return this.visible;
    }

    public boolean showsLayer(final int localY) {
        return this.layerMode.shows(localY, this.layer);
    }

    public void setOrigin(final BlockPos origin) {
        if (!origin.equals(this.origin)) {
            this.origin = origin.immutable();
            SchematicRenderer.refresh();
            Printer.restart();
        }
    }

    /** A quarter turn clockwise around its own centre. */
    public void rotate() {
        final int difference = this.schematic.getWidth() - this.schematic.getLength();
        // Rounded so that the second turn takes back exactly what the first one moved.
        final int shift = this.sideways ? -Math.floorDiv(-difference, 2) : Math.floorDiv(difference, 2);
        this.sideways = !this.sideways;
        this.origin = this.origin.offset(shift, 0, -shift);
        replace(SchematicTransform.rotate(this.schematic));
    }

    /** Swaps left and right as seen by the player. */
    public void mirror(final Player player) {
        replace(SchematicTransform.mirror(this.schematic, player.getDirection().getClockWise().getAxis()));
    }

    private void replace(final Schematic transformed) {
        this.schematic = transformed;
        SchematicRenderer.rebuild();
        Printer.restart();
    }

    public void setLayerMode(final LayerMode layerMode) {
        this.layerMode = layerMode;
        SchematicRenderer.refresh();
    }

    public void setLayer(final int layer) {
        final int clamped = Mth.clamp(layer, 0, this.schematic.getHeight() - 1);
        if (clamped != this.layer) {
            this.layer = clamped;
            SchematicRenderer.refresh();
        }
    }

    public void toggleVisible() {
        this.visible = !this.visible;
    }

    /** Puts the nearest corner next to the player, in the quarter they are looking at. */
    public void moveTo(final Player player) {
        final BlockPos feet = player.blockPosition();
        final int width = this.schematic.getWidth();
        final int length = this.schematic.getLength();
        setOrigin(switch (Mth.floor(player.getYRot() / 90) & 3) {
            case 0 -> feet.offset(-width, 0, 1);
            case 1 -> feet.offset(-width, 0, -length);
            case 2 -> feet.offset(1, 0, -length);
            default -> feet.offset(1, 0, 1);
        });
    }
}
