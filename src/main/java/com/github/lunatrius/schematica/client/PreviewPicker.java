package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.client.render.SchematicView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Like the vanilla pick block, but for blocks of the preview. */
final class PreviewPicker {
    /** With its own key the preview can be picked from much further than real blocks. */
    private static final double KEY_RANGE = 64;

    private PreviewPicker() {}

    static void pickFar() {
        final BlockHitResult hit = clipPreview(KEY_RANGE);
        if (hit != null) {
            pick(hit);
        }
    }

    /** For the normal pick key: only takes over if the preview is in reach and nothing real is in front of it. */
    static boolean pickIfInFront() {
        final LocalPlayer player = Minecraft.getInstance().player;
        final BlockHitResult hit = clipPreview(player.blockInteractionRange());
        if (hit == null) {
            return false;
        }
        final Vec3 eye = player.getEyePosition();
        final HitResult real = Minecraft.getInstance().hitResult;
        if (real != null && real.getType() != HitResult.Type.MISS
                && real.getLocation().distanceTo(eye) <= hit.getLocation().distanceTo(eye) + 1.0E-3) {
            return false;
        }
        pick(hit);
        return true;
    }

    @Nullable
    private static BlockHitResult clipPreview(final double range) {
        final Minecraft minecraft = Minecraft.getInstance();
        final Placement placement = ClientSchematic.get();
        if (placement == null || !placement.isVisible() || !placement.isHere() || minecraft.level == null || minecraft.player == null) {
            return null;
        }
        final BlockHitResult hit = clip(new SchematicView(minecraft.level, placement), minecraft.player, range);
        return hit.getType() == HitResult.Type.MISS ? null : hit;
    }

    private static BlockHitResult clip(final BlockGetter level, final LocalPlayer player, final double range) {
        final Vec3 eye = player.getEyePosition();
        return level.clip(new ClipContext(eye, eye.add(player.getViewVector(1).scale(range)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }

    private static void pick(final BlockHitResult hit) {
        final Minecraft minecraft = Minecraft.getInstance();
        final LocalPlayer player = minecraft.player;
        final SchematicView view = new SchematicView(minecraft.level, ClientSchematic.get());
        final ItemStack stack = view.getBlockState(hit.getBlockPos()).getCloneItemStack(hit, minecraft.level, hit.getBlockPos(), player);
        if (stack.isEmpty() || minecraft.gameMode == null) {
            return;
        }
        final Inventory inventory = player.getInventory();
        if (player.getAbilities().instabuild) {
            inventory.setPickedItem(stack);
            minecraft.gameMode.handleCreativeModeItemAdd(player.getItemInHand(InteractionHand.MAIN_HAND), 36 + inventory.selected);
            return;
        }
        final int slot = inventory.findSlotMatchingItem(stack);
        if (Inventory.isHotbarSlot(slot)) {
            inventory.selected = slot;
        } else if (slot != -1) {
            minecraft.gameMode.handlePickItem(slot);
        } else {
            player.displayClientMessage(Component.translatable("schematica.message.pickMissing", stack.getHoverName()), true);
        }
    }
}
