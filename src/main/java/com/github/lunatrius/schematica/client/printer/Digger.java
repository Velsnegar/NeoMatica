package com.github.lunatrius.schematica.client.printer;

import com.github.lunatrius.schematica.mixin.MultiPlayerGameModeAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;

/** Breaks blocks for the printer the way a player does, with the best tool in the inventory. */
public final class Digger {
    /** Half a minute. What takes longer needs a better tool. */
    private static final float MAX_TICKS = 600;

    private record Tool(int slot, float ticks) {}

    @Nullable
    private static BlockPos target;
    @Nullable
    private static BlockState state;
    private static int toolSlot;
    /** What the player held before. */
    private static int oldSlot;
    private static final Map<BlockState, Tool> TOOLS = new IdentityHashMap<>();

    private Digger() {}

    public static boolean isDigging() {
        return target != null;
    }

    /** The inventory may have changed. */
    static void onTick() {
        TOOLS.clear();
    }

    static boolean canBreak(final ClientLevel level, final LocalPlayer player, final BlockPos pos, final BlockState current) {
        final float hardness = current.getDestroySpeed(level, pos);
        return hardness >= 0 && (player.getAbilities().instabuild || hardness == 0 || tool(level, player, pos, current).ticks <= MAX_TICKS);
    }

    static void start(final LocalPlayer player, final BlockPos pos) {
        final Minecraft minecraft = Minecraft.getInstance();
        final BlockState current = minecraft.level.getBlockState(pos);
        oldSlot = player.getInventory().selected;
        toolSlot = player.getAbilities().instabuild ? oldSlot : Printer.bringToHotbar(player, tool(minecraft.level, player, pos, current).slot);
        if (toolSlot == -1) {
            return;
        }
        player.getInventory().selected = toolSlot;
        state = current;
        // Set afterwards, because the game first has to stop whatever it was breaking.
        final boolean started = minecraft.gameMode.startDestroyBlock(pos, side(player, pos));
        ((MultiPlayerGameModeAccessor) minecraft.gameMode).schematica$setDestroyDelay(0);
        target = pos;
        player.swing(InteractionHand.MAIN_HAND);
        if (!started || minecraft.level.getBlockState(pos) != current) {
            stop();
        }
    }

    /** Returns true if the block is gone. */
    static boolean proceed(final LocalPlayer player) {
        final Minecraft minecraft = Minecraft.getInstance();
        final MultiPlayerGameMode gameMode = minecraft.gameMode;
        if (target == null || minecraft.level.getBlockState(target) != state || !player.canInteractWithBlock(target, 0)) {
            stop();
            return false;
        }
        player.getInventory().selected = toolSlot;
        final boolean working = gameMode.continueDestroyBlock(target, side(player, target));
        player.swing(InteractionHand.MAIN_HAND);
        final boolean gone = minecraft.level.getBlockState(target) != state;
        if (gone || !working) {
            stop();
        }
        return gone;
    }

    static void stop() {
        if (target == null) {
            return;
        }
        target = null;
        state = null;
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode != null && minecraft.player != null && minecraft.level != null) {
            minecraft.gameMode.stopDestroyBlock();
            minecraft.player.getInventory().selected = oldSlot;
        }
    }

    private static Direction side(final LocalPlayer player, final BlockPos pos) {
        final Vec3 way = player.getEyePosition().subtract(Vec3.atCenterOf(pos));
        return Direction.getNearest(way.x, way.y, way.z);
    }

    private static Tool tool(final ClientLevel level, final LocalPlayer player, final BlockPos pos, final BlockState current) {
        return TOOLS.computeIfAbsent(current, key -> {
            final Inventory inventory = player.getInventory();
            final var efficiency = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.EFFICIENCY);
            final float hardness = current.getDestroySpeed(level, pos);
            Tool best = new Tool(inventory.selected, Float.MAX_VALUE);
            for (int i = 0; i < inventory.items.size(); i++) {
                // The held item first, so that it stays when others are no better.
                final int slot = i == 0 ? inventory.selected : i <= inventory.selected ? i - 1 : i;
                final ItemStack stack = inventory.getItem(slot);
                if (stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= 1) {
                    continue; // spare a tool that is about to break
                }
                float speed = stack.getDestroySpeed(current);
                final int enchantment = speed > 1 ? stack.getEnchantmentLevel(efficiency) : 0;
                if (enchantment > 0) {
                    speed += enchantment * enchantment + 1;
                }
                final boolean drops = !current.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(current);
                final float ticks = hardness * (drops ? 30 : 100) / speed;
                if (ticks < best.ticks) {
                    best = new Tool(slot, ticks);
                }
            }
            return best;
        });
    }
}
