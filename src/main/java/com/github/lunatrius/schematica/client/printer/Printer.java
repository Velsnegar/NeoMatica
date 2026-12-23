package com.github.lunatrius.schematica.client.printer;

import com.github.lunatrius.schematica.client.Chunks;
import com.github.lunatrius.schematica.client.ClientSchematic;
import com.github.lunatrius.schematica.client.Materials;
import com.github.lunatrius.schematica.client.Placement;
import com.github.lunatrius.schematica.client.Supplies;
import com.github.lunatrius.schematica.client.printer.PlacementSolver.Look;
import com.github.lunatrius.schematica.client.printer.PlacementSolver.Solution;
import com.github.lunatrius.schematica.config.ClientConfig;
import com.github.lunatrius.schematica.config.ServerConfig;
import com.github.lunatrius.schematica.mixin.SignEditScreenAccessor;
import com.github.lunatrius.schematica.schematic.BlockComparison;
import com.github.lunatrius.schematica.schematic.PrintRules;
import com.github.lunatrius.schematica.schematic.ReplaceMode;
import com.github.lunatrius.schematica.schematic.Schematic;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.ScreenEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Places the blocks of the schematic by clicking like a player. In survival it works from the bottom up and starts a
 * layer only when the one below is finished.
 */
public final class Printer {
    private static final int SCAN_INTERVAL = 5;
    /** Layers with more blocks than this per tick are looked at less often. */
    private static final int BLOCKS_PER_SCAN_TICK = 2000;
    private static final long SCAN_NANOS = 15_000_000;
    /** After this long, try again what could not be placed; its neighbours may have changed. */
    private static final int UNSOLVED_TICKS = 600;
    private static final int MAX_ATTEMPTS_PER_TICK = 12;

    private enum Status {
        DONE,
        /** Can be placed now, so the layer has to wait for it. */
        READY,
        /** Another block has to be broken here first. The layer waits for this too. */
        DIG,
        /** Could be placed, but the player does not have the item and wants to go on without it. */
        NO_ITEM,
        /** Needs a neighbour that is not there yet. */
        UNSUPPORTED,
        /** Something else is in the way, or the printer does not know how. */
        PROBLEM,
        IGNORED;

        boolean isWork() {
            return this == READY || this == DIG;
        }
    }

    private static boolean enabled;
    private static int tick;
    private static int layer;
    private static int recheckedLayer;
    /** Results of the last scan of the current layer. */
    private static int remaining;
    private static int problems;
    private static int skipped;
    private static final Map<Item, Integer> MISSING = new HashMap<>();
    /** What the player has, looked up once per tick. */
    private static final Map<Item, Integer> AVAILABLE = new HashMap<>();
    @Nullable
    private static BlockPos nearest;

    private static final Map<BlockPos, Integer> RETRY_AT = new HashMap<>();
    private static final Map<BlockPos, Integer> UNSOLVED_UNTIL = new HashMap<>();
    /** Text for signs whose editor the server is about to open. */
    private static final Map<BlockPos, SignText> SIGNS = new HashMap<>();
    /** When the editor has not opened by then, the server refused the sign. */
    private static final int SIGN_TICKS = 100;

    private record SignText(String[] lines, int until) {}

    private static int nextSwapSlot;
    /** How often a block that was in the wrong state has been broken, to give up when that does not help. */
    private static final Map<BlockPos, Integer> MENDED = new HashMap<>();
    private static final int MAX_MENDS = 2;
    /** Breaking and placing take turns. */
    private static int digAt;
    private static BlockPos lastDug = BlockPos.ZERO;
    private static final int SETTLE_TICKS = 5;
    /** The server tells only after a moment what is in the supply chests. */
    private static final int WARM_UP_TICKS = 40;
    private static int startedAt;
    /** Ran out of time on the way up through layers that are already finished, so it goes on with the next tick. */
    private static boolean climbing;
    /** While the whole schematic is looked at once more before the print ends: the next layer, and what is left so far. */
    private static boolean verifying;
    private static int verifiedLayers;
    private static int left;

    private Printer() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static int getLayer() {
        return layer;
    }

    public static void toggle() {
        final LocalPlayer player = Minecraft.getInstance().player;
        final Placement placement = ClientSchematic.get();
        if (CreativePaste.isRunning()) {
            CreativePaste.cancel();
        } else if (enabled) {
            stop();
            player.displayClientMessage(Component.translatable("schematica.message.togglePrinter", Component.translatable("schematica.gui.off")), true);
        } else if (placement == null) {
            player.displayClientMessage(Component.translatable("schematica.gui.noschematic"), true);
        } else if (!placement.isHere()) {
            player.displayClientMessage(Component.translatable("schematica.message.otherDimension").withStyle(ChatFormatting.YELLOW), false);
        } else if (ServerConfig.SPEC.isLoaded() && !ServerConfig.PRINTER_ENABLED.get()) {
            player.displayClientMessage(Component.translatable("schematica.message.printerDisabled").withStyle(ChatFormatting.RED), true);
        } else if (CreativePaste.isPossible()) {
            CreativePaste.start(placement);
        } else {
            enabled = true;
            startedAt = tick;
            Supplies.query();
            player.displayClientMessage(Component.translatable("schematica.message.togglePrinter", Component.translatable("schematica.gui.on")), true);
        }
    }

    public static void stop() {
        enabled = false;
        Digger.stop();
        restart();
    }

    /** Not part of stop(), because the editor of the last sign opens a moment after the print has ended. */
    public static void forgetSigns() {
        SIGNS.clear();
    }

    /** Begins again with the lowest layer, for example because the schematic was moved. */
    public static void restart() {
        verifying = false;
        climbing = false;
        layer = 0;
        recheckedLayer = 0;
        remaining = 0;
        problems = 0;
        skipped = 0;
        nearest = null;
        MISSING.clear();
        RETRY_AT.clear();
        UNSOLVED_UNTIL.clear();
        MENDED.clear();
    }

    public static void onTick() {
        tick++;
        AVAILABLE.clear();
        Digger.onTick();
        final Minecraft minecraft = Minecraft.getInstance();
        final Placement placement = ClientSchematic.get();
        final LocalPlayer player = minecraft.player;
        SIGNS.values().removeIf(sign -> tick > sign.until);
        if (enabled && placement != null && player != null && minecraft.level != null) {
            final boolean here = placement.isHere();
            if (!here || !player.isAlive()) {
                stop();
                player.displayClientMessage(Component.translatable(here ? "schematica.message.printerStoppedDeath" : "schematica.message.printerStoppedDimension")
                        .withStyle(ChatFormatting.YELLOW), false);
            }
        }
        if (!enabled || placement == null || player == null || minecraft.level == null || !player.isAlive() || player.isSpectator()) {
            Digger.stop();
            return;
        }
        if (tick % 40 == 0) {
            Supplies.query();
        }
        final boolean layered = !player.getAbilities().instabuild && ClientConfig.LAYER_BY_LAYER.get();
        final Schematic schematic = placement.getSchematic();
        if (verifying) {
            verify(minecraft.level, player, placement);
        } else if (climbing || tick % Math.max(SCAN_INTERVAL, schematic.getWidth() * schematic.getLength() / BLOCKS_PER_SCAN_TICK) == 0) {
            if (layered) {
                updateLayer(minecraft.level, player, placement);
            } else {
                layer = placement.getSchematic().getHeight() - 1;
            }
        }
        if (enabled && !dig(minecraft, player, placement) && tick % (ClientConfig.PLACE_DELAY.get() + 1) == 0) {
            placeInReach(minecraft.level, player, placement, player.getAbilities().instabuild && ClientConfig.PLACE_INSTANTLY.get());
        }
    }

    /** Returns true while it is busy with a block. Then the hand is not free to place others. */
    private static boolean dig(final Minecraft minecraft, final LocalPlayer player, final Placement placement) {
        if (minecraft.options.keyAttack.isDown() && minecraft.screen == null || player.isUsingItem()) {
            Digger.stop(); // the player goes first
            return false;
        }
        if (Digger.isDigging()) {
            if (Digger.proceed(player)) {
                settle();
            }
            return true;
        }
        if (tick < digAt) {
            return false;
        }
        digAt = tick + ClientConfig.PLACE_DELAY.get() + 1;
        final Vec3 feet = player.position();
        final BlockPos pos = inReach(minecraft.level, player, placement, Status.DIG).stream()
                .filter(target -> {
                    // Do not make a hole that cannot be filled.
                    final Item item = itemInsteadOf(placement, target);
                    return item == Items.AIR || player.getAbilities().instabuild || available(placement, item) > 0;
                })
                // What the player stands on comes last.
                .min(Comparator.<BlockPos>comparingInt(target -> target.equals(player.getOnPos()) ? 1 : 0)
                        .thenComparingDouble(target -> target.distToCenterSqr(feet)))
                .orElse(null);
        if (pos == null) {
            return false;
        }
        final BlockState expected = PrintRules.target(placement.getSchematic().getBlockState(pos.subtract(placement.getOrigin())));
        if (minecraft.level.getBlockState(pos).is(expected.getBlock())) {
            MENDED.merge(pos, 1, Integer::sum);
        }

        lastDug = pos;
        Digger.start(player, pos);
        if (!Digger.isDigging()) {
            settle();
        }
        return true;
    }

    /** The server is a little behind, and what is placed next to a block it still sees there may come out wrong. */
    private static void settle() {
        for (final BlockPos near : BlockPos.betweenClosed(lastDug.offset(-1, -1, -1), lastDug.offset(1, 1, 1))) {
            RETRY_AT.merge(near.immutable(), tick + SETTLE_TICKS, Math::max);
            // What failed here may work now. Doors even look at the blocks beside their upper half.
            UNSOLVED_UNTIL.remove(near);
        }
    }

    /** What will be placed where a block has to be broken, or air for nothing. */
    private static Item itemInsteadOf(final Placement placement, final BlockPos pos) {
        final BlockState original = placement.getSchematic().getBlockState(pos.subtract(placement.getOrigin()));
        return PrintRules.cost(original).isEmpty() ? Items.AIR : nextItem(Blocks.AIR.defaultBlockState(), PrintRules.target(original));
    }

    private static int available(final Placement placement, final Item item) {
        return AVAILABLE.computeIfAbsent(item, placement.getMaterials()::getAvailable);
    }

    private static void updateLayer(final ClientLevel level, final LocalPlayer player, final Placement placement) {
        final int height = placement.getSchematic().getHeight();
        climbing = false;
        // Something below may have been broken, or can be placed now that its support is there.
        if (layer > 0) {
            recheckedLayer = (recheckedLayer + 1) % layer;
            if (hasReady(level, placement, recheckedLayer)) {
                layer = recheckedLayer;
            }
        }
        final long deadline = System.nanoTime() + SCAN_NANOS;
        final int before = layer;
        final boolean worked = remaining > 0;
        while (true) {
            scan(level, player, placement);
            if (remaining > 0) {
                break;
            }
            if (layer + 1 < height) {
                layer++;
                if (System.nanoTime() > deadline) {
                    climbing = true;
                    break;
                }
                continue;
            }
            verifying = true;
            verifiedLayers = 0;
            left = 0;
            verify(level, player, placement);
            return;
        }
        if (layer > before && worked) {
            player.displayClientMessage(Component.translatable("schematica.message.layerDone", before + 1), true);
        }
    }

    /** Spread over many ticks for large schematics. Goes back to printing when it finds something to do. */
    private static void verify(final ClientLevel level, final LocalPlayer player, final Placement placement) {
        final long deadline = System.nanoTime() + SCAN_NANOS;
        while (verifiedLayers < placement.getSchematic().getHeight()) {
            for (final BlockPos local : layer(placement, verifiedLayers, verifiedLayers)) {
                final Status status = classify(level, placement, local);
                if (status.isWork()) {
                    verifying = false;
                    layer = verifiedLayers;
                    scan(level, player, placement);
                    return;
                }
                if (status == Status.PROBLEM || status == Status.UNSUPPORTED || status == Status.NO_ITEM) {
                    left++;
                }
            }
            verifiedLayers++;
            if (System.nanoTime() > deadline) {
                return;
            }
        }
        verifying = false;
        if (tick - startedAt >= WARM_UP_TICKS) {
            finish(player);
        }
    }

    private static void finish(final LocalPlayer player) {
        stop();
        player.displayClientMessage(left == 0 ? Component.translatable("schematica.message.printDone").withStyle(ChatFormatting.GREEN)
                : Component.translatable("schematica.message.printDoneExcept", left).withStyle(ChatFormatting.YELLOW), false);
    }

    private static Iterable<BlockPos> layer(final Placement placement, final int from, final int to) {
        return BlockPos.betweenClosed(0, from, 0, placement.getSchematic().getWidth() - 1, to, placement.getSchematic().getLength() - 1);
    }

    private static boolean hasReady(final ClientLevel level, final Placement placement, final int y) {
        for (final BlockPos local : layer(placement, y, y)) {
            if (classify(level, placement, local).isWork()) {
                return true;
            }
        }
        return false;
    }

    private static void scan(final ClientLevel level, final LocalPlayer player, final Placement placement) {
        remaining = 0;
        problems = 0;
        skipped = 0;
        nearest = null;
        MISSING.clear();
        double distance = Double.MAX_VALUE;
        for (final BlockPos local : layer(placement, layer, layer)) {
            final Status status = classify(level, placement, local);
            if (status == Status.PROBLEM) {
                problems++;
            } else if (status == Status.NO_ITEM) {
                skipped++;
            } else if (status.isWork()) {
                remaining++;
                final BlockPos pos = local.offset(placement.getOrigin());
                final Item item = status == Status.DIG ? itemInsteadOf(placement, pos)
                        : nextItem(level.getBlockState(pos), PrintRules.target(placement.getSchematic().getBlockState(local)));
                MISSING.merge(item, 1, Integer::sum);
                if (pos.distToCenterSqr(player.position()) < distance) {
                    distance = pos.distToCenterSqr(player.position());
                    nearest = pos;
                }
            }
        }
        MISSING.entrySet().removeIf(entry -> {
            entry.setValue(entry.getValue() - placement.getMaterials().getAvailable(entry.getKey()));
            return entry.getValue() <= 0 || entry.getKey() == Items.AIR;
        });
    }

    private static Status classify(final ClientLevel level, final Placement placement, final BlockPos local) {
        final BlockState original = placement.getSchematic().getBlockState(local);
        final ReplaceMode mode = ClientConfig.REPLACE_MODE.get();
        if (original.isAir() && mode != ReplaceMode.SOLID_WITH_EMPTY || !placement.showsLayer(local.getY())) {
            return Status.DONE;
        }
        final BlockPos pos = local.offset(placement.getOrigin());
        final BlockState current = level.getBlockState(pos);
        final Map<Item, Integer> cost = PrintRules.cost(original);
        if (cost.isEmpty()) {
            // Air, liquids, and halves that come with the other half. These only need the space.
            final boolean inTheWay = !current.isAir() && !(current.getBlock() instanceof LiquidBlock) && !current.is(original.getBlock())
                    && (original.isAir() || !current.canBeReplaced());
            return inTheWay && mayBreak(level, pos, original, current) ? classifyBreaking(level, pos, current) : Status.DONE;
        }
        final BlockState expected = PrintRules.target(original);
        if (BlockComparison.matches(original, current) || PrintRules.distance(expected, current) == 0
                || expected.is(Blocks.DIRT) && current.is(Blocks.GRASS_BLOCK)) { // grass spreads by itself
            return Status.DONE;
        }
        for (final Item item : cost.keySet()) {
            if (placement.getMaterials().has(Materials.Mark.IGNORED, item)) {
                return Status.IGNORED;
            }
        }
        if (!Chunks.isLoaded(level, pos.getX() >> 4, pos.getZ() >> 4)) {
            return Status.READY; // too far away to know
        }
        if (UNSOLVED_UNTIL.getOrDefault(pos, 0) > tick || level.isOutsideBuildHeight(pos)) {
            return Status.PROBLEM;
        }
        if (current.is(expected.getBlock()) && !PrintRules.isMisplaced(expected, current)
                || expected.getBlock() instanceof FlowerPotBlock && current.is(Blocks.FLOWER_POT)) {
            return readyWith(placement, nextItem(current, expected), Status.READY);
        }
        final boolean free = current.canBeReplaced() && !current.is(expected.getBlock());
        if (!free && (!mayBreak(level, pos, expected, current) || current.is(expected.getBlock()) && MENDED.getOrDefault(pos, 0) >= MAX_MENDS)) {
            return Status.PROBLEM;
        }
        if (!expected.canSurvive(level, pos) || expected.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))
                || ClientConfig.PLACE_ADJACENT.get() && !hasNeighbour(level, pos) || losesSupport(level, placement, pos, expected)) {
            return Status.UNSUPPORTED;
        }
        return readyWith(placement, nextItem(Blocks.AIR.defaultBlockState(), expected), free ? Status.READY : classifyBreaking(level, pos, current));
    }

    /** Whether the block it would hold on to is going to be broken. */
    private static boolean losesSupport(final ClientLevel level, final Placement placement, final BlockPos pos, final BlockState expected) {
        final Direction side = PrintRules.support(expected);
        if (side == null) {
            return false;
        }
        final BlockPos support = pos.relative(side);
        final BlockPos local = support.subtract(placement.getOrigin());
        final BlockState wanted = placement.getSchematic().getBlockState(local);
        final BlockState current = level.getBlockState(support);
        return placement.getSchematic().isInside(local) && placement.showsLayer(local.getY()) && !current.is(wanted.getBlock())
                && !current.is(PrintRules.target(wanted).getBlock()) && mayBreak(level, support, wanted, current);
    }

    private static Status readyWith(final Placement placement, final Item item, final Status status) {
        final boolean without = status.isWork() && ClientConfig.SKIP_MISSING.get() && item != Items.AIR
                && !Minecraft.getInstance().player.getAbilities().instabuild && available(placement, item) == 0;
        return without ? Status.NO_ITEM : status;
    }

    private static boolean mayBreak(final ClientLevel level, final BlockPos pos, final BlockState expected, final BlockState current) {
        final ReplaceMode.Decision decision = ClientConfig.REPLACE_MODE.get().decide(level, pos, expected, current, ClientConfig.PROTECT_BLOCK_ENTITIES.get());
        return decision == ReplaceMode.Decision.REPLACE || decision == ReplaceMode.Decision.REMOVE || decision == ReplaceMode.Decision.PLACE;
    }

    private static Status classifyBreaking(final ClientLevel level, final BlockPos pos, final BlockState current) {
        return Digger.canBreak(level, Minecraft.getInstance().player, pos, current) ? Status.DIG : Status.PROBLEM;
    }

    private static boolean hasNeighbour(final ClientLevel level, final BlockPos pos) {
        for (final Direction direction : Direction.values()) {
            if (!level.getBlockState(pos.relative(direction)).canBeReplaced()) {
                return true;
            }
        }
        return false;
    }

    /** The item for the next click, or air if the block only has to be used. */
    private static Item nextItem(final BlockState current, final BlockState expected) {
        if (expected.getBlock() instanceof FlowerPotBlock pot) {
            return current.is(Blocks.FLOWER_POT) ? pot.getPotted().asItem() : Items.FLOWER_POT;
        }
        return isUsedToChange(expected, current) ? Items.AIR : expected.getBlock().asItem();
    }

    private static boolean isUsedToChange(final BlockState expected, final BlockState current) {
        if (!current.is(expected.getBlock())) {
            return false;
        }
        return switch (expected.getBlock()) {
            case final DoorBlock door -> door.type().canOpenByHand();
            case final TrapDoorBlock trapDoor -> !expected.is(Blocks.IRON_TRAPDOOR);
            case final FenceGateBlock gate -> true;
            case final RepeaterBlock repeater -> true;
            case final ComparatorBlock comparator -> true;
            case final LeverBlock lever -> true;
            case final DaylightDetectorBlock detector -> true;
            case final NoteBlock note -> true;
            default -> false;
        };
    }

    private static List<BlockPos> inReach(final ClientLevel level, final LocalPlayer player, final Placement placement, final Status wanted) {
        final Vec3 eye = player.getEyePosition();
        final double range = ClientConfig.PLACE_DISTANCE.get();
        final List<BlockPos> targets = new ArrayList<>();
        for (final BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(eye.subtract(range, range, range)), BlockPos.containing(eye.add(range, range, range)))) {
            final BlockPos local = pos.subtract(placement.getOrigin());
            if (placement.getSchematic().isInside(local) && local.getY() <= layer && RETRY_AT.getOrDefault(pos, 0) <= tick
                    && pos.distToCenterSqr(eye) <= range * range && player.canInteractWithBlock(pos, 0)
                    && classify(level, placement, local) == wanted) {
                targets.add(pos.immutable());
            }
        }
        return targets;
    }

    private static void placeInReach(final ClientLevel level, final LocalPlayer player, final Placement placement, final boolean all) {
        final Vec3 eye = player.getEyePosition();
        final List<BlockPos> targets = inReach(level, player, placement, Status.READY);
        targets.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(pos -> pos.distToCenterSqr(eye)));

        final int selected = player.getInventory().selected;
        boolean turned = false;
        int attempts = 0;
        for (final BlockPos pos : targets) {
            if (!all && attempts >= MAX_ATTEMPTS_PER_TICK) {
                break;
            }
            final BlockPos local = pos.subtract(placement.getOrigin());
            // Earlier clicks of this tick may have changed things.
            if (all && classify(level, placement, local) != Status.READY) {
                continue;
            }
            final BlockState expected = PrintRules.target(placement.getSchematic().getBlockState(local));
            final Item item = nextItem(level.getBlockState(pos), expected);
            if (item == Items.AIR && player.isSecondaryUseActive()) {
                continue; // sneaking places blocks instead of using them
            }
            if (item != Items.AIR && !hold(player, item)) {
                Supplies.take(item);
                continue;
            }
            attempts++;
            final Solution solution = solve(level, player, pos, expected, item);
            if (solution == null) {
                continue;
            }
            turned |= look(player, solution.look());
            if (expected.getBlock() instanceof SignBlock) {
                rememberSign(level, placement, local, pos, expected);
            }
            final boolean clicked = Minecraft.getInstance().gameMode.useItemOn(player, InteractionHand.MAIN_HAND, solution.hit()).consumesAction();
            RETRY_AT.put(pos, tick + Math.max(1, ClientConfig.TIMEOUT.get()));
            if (clicked && !all) {
                break;
            }
        }
        player.getInventory().selected = selected;
        if (turned) {
            look(player, new Look(player.getYRot(), player.getXRot()));
        }
    }

    @Nullable
    private static Solution solve(final ClientLevel level, final LocalPlayer player, final BlockPos pos, final BlockState expected, final Item item) {
        final BlockHitResult centre = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        final Look current = new Look(player.getYRot(), player.getXRot());
        if (item == Items.AIR) {
            // An opened gate swings away from the player, so stand on the right side of it.
            return new Solution(expected.getBlock() instanceof FenceGateBlock ? new Look(expected.getValue(FenceGateBlock.FACING).toYRot(), 0) : current, centre);
        }
        if (level.getBlockState(pos).is(Blocks.FLOWER_POT)) {
            return new Solution(current, centre);
        }
        final BlockState wanted = expected.getBlock() instanceof FlowerPotBlock ? Blocks.FLOWER_POT.defaultBlockState() : expected;
        final Solution solution = PlacementSolver.solve(player, pos, wanted, player.getMainHandItem());
        if (solution == null) {
            if (level.isUnobstructed(wanted, pos, CollisionContext.of(player))) {
                UNSOLVED_UNTIL.put(pos, tick + UNSOLVED_TICKS);
            } else {
                RETRY_AT.put(pos, tick + 10); // someone stands there
            }
        }
        return solution;
    }

    /** Tells the server where the player looks, without turning the player's own view. */
    private static boolean look(final LocalPlayer player, final Look look) {
        player.connection.send(new ServerboundMovePlayerPacket.Rot(look.yaw(), look.pitch(), player.onGround()));
        return true;
    }

    /** Selects the item, fetching it into the hotbar if needed. */
    private static boolean hold(final LocalPlayer player, final Item item) {
        final Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (Materials.isUsable(inventory.getItem(slot), item)) {
                inventory.selected = slot;
                return true;
            }
        }
        final Minecraft minecraft = Minecraft.getInstance();
        if (player.getAbilities().instabuild) {
            final int target = swapSlot(inventory);
            if (target == -1) {
                return false;
            }
            inventory.setItem(target, new ItemStack(item));
            minecraft.gameMode.handleCreativeModeItemAdd(inventory.getItem(target), 36 + target);
            inventory.selected = target;
            return true;
        }
        for (int slot = Inventory.getSelectionSize(); slot < inventory.items.size(); slot++) {
            if (Materials.isUsable(inventory.getItem(slot), item)) {
                final int target = bringToHotbar(player, slot);
                if (target == -1) {
                    return false;
                }
                inventory.selected = target;
                return true;
            }
        }
        return false;
    }

    /** Returns the hotbar slot where the item is now, or -1 if there is no slot for it. */
    static int bringToHotbar(final LocalPlayer player, final int slot) {
        if (Inventory.isHotbarSlot(slot)) {
            return slot;
        }
        final int target = player.containerMenu == player.inventoryMenu ? swapSlot(player.getInventory()) : -1;
        if (target != -1) {
            Minecraft.getInstance().gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, target, ClickType.SWAP, player);
        }
        return target;
    }

    /** An empty hotbar slot, or else the next one the player allows to be used. */
    private static int swapSlot(final Inventory inventory) {
        final int size = Inventory.getSelectionSize();
        for (int slot = 0; slot < size; slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        for (int i = 0; i < size; i++) {
            nextSwapSlot = (nextSwapSlot + 1) % size;
            if (ClientConfig.SWAP_SLOTS.get(nextSwapSlot).get()) {
                return nextSwapSlot;
            }
        }
        return -1;
    }

    private static void rememberSign(final ClientLevel level, final Placement placement, final BlockPos local, final BlockPos pos, final BlockState state) {
        final String[] lines = { "", "", "", "" };
        final CompoundTag tag = placement.getSchematic().getBlockEntities().get(local);
        final BlockEntity blockEntity = tag == null ? null : BlockEntity.loadStatic(pos, state, tag, level.registryAccess());
        if (blockEntity instanceof SignBlockEntity sign) {
            for (int i = 0; i < lines.length; i++) {
                lines[i] = sign.getFrontText().getMessage(i, false).getString();
            }
        }
        SIGNS.put(pos.immutable(), new SignText(lines, tick + SIGN_TICKS));
    }

    /** Fills in signs placed by the printer instead of asking the player for the text. */
    public static void onScreenOpening(final ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof AbstractSignEditScreen screen) {
            final BlockPos pos = ((SignEditScreenAccessor) screen).schematica$getSign().getBlockPos();
            final SignText sign = SIGNS.remove(pos);
            if (sign != null) {
                final String[] lines = sign.lines;
                Minecraft.getInstance().getConnection().send(new ServerboundSignUpdatePacket(pos, true, lines[0], lines[1], lines[2], lines[3]));
                event.setCanceled(true);
            }
        }
    }

    /** What the player should know while the printer runs. */
    public static List<Component> describe() {
        final List<Component> lines = new ArrayList<>();
        final Placement placement = ClientSchematic.get();
        final LocalPlayer player = Minecraft.getInstance().player;
        if (!enabled || placement == null || player == null) {
            return lines;
        }
        if (player.getAbilities().instabuild || !ClientConfig.LAYER_BY_LAYER.get()) {
            lines.add(Component.translatable("schematica.message.togglePrinter", Component.translatable("schematica.gui.on")).withStyle(ChatFormatting.AQUA));
            return lines;
        }
        lines.add(Component.translatable("schematica.printer.layer", layer + 1, placement.getSchematic().getHeight(), remaining).withStyle(ChatFormatting.AQUA));
        MISSING.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(5)
                .forEach(entry -> lines.add(Component.translatable("schematica.printer.missing", entry.getValue(), entry.getKey().getDescription()).withStyle(ChatFormatting.RED)));
        if (nearest != null && nearest.distToCenterSqr(player.getEyePosition()) > Math.pow(ClientConfig.PLACE_DISTANCE.get(), 2)) {
            lines.add(Component.translatable("schematica.printer.nearest", nearest.toShortString()).withStyle(ChatFormatting.YELLOW));
        }
        if (skipped > 0) {
            lines.add(Component.translatable("schematica.printer.skipped", skipped).withStyle(ChatFormatting.YELLOW));
        }
        if (problems > 0) {
            lines.add(Component.translatable("schematica.printer.problems", problems).withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }
}
