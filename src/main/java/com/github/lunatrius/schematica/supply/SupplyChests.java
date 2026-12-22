package com.github.lunatrius.schematica.supply;

import com.github.lunatrius.schematica.config.ServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server side of the supply chests. A chest can only be linked by a player who could open it right then; after that the
 * server moves items from it on request while the player stays in range.
 */
final class SupplyChests {
    private static final int MAX_CHESTS = 64;
    private static final int MIN_TICKS_BETWEEN_REQUESTS = 4;
    private static final String TAG = "schematica:supply_chests";
    private static final Map<ServerPlayer, Integer> LAST_REQUEST = new WeakHashMap<>();

    private SupplyChests() {}

    static void toggle(final ServerPlayer player, final BlockPos clicked) {
        final ServerLevel level = player.serverLevel();
        if (!isAllowed(player) || !player.canInteractWithBlock(clicked, 1) || !level.isLoaded(clicked)) {
            return;
        }
        final BlockPos pos = mainHalf(level, clicked);
        final List<BlockPos> chests = load(player);
        if (chests.remove(pos)) {
            save(player, chests);
            tell(player, Component.translatable("schematica.message.supplyUnlinked", chests.size()));
        } else if (handler(level, pos) == null) {
            tell(player, Component.translatable("schematica.message.supplyNotContainer"));
        } else if (chests.size() >= MAX_CHESTS) {
            tell(player, Component.translatable("schematica.message.supplyTooMany", MAX_CHESTS));
        } else if (mayOpen(player, level, clicked)) {
            chests.add(pos);
            save(player, chests);
            tell(player, Component.translatable("schematica.message.supplyLinked", chests.size()));
        }
        sendStatus(player);
    }

    static void query(final ServerPlayer player) {
        if (isAllowed(player) && !isTooSoon(player)) {
            sendStatus(player);
        }
    }

    static void take(final ServerPlayer player, final Item item) {
        if (!isAllowed(player) || isTooSoon(player)) {
            return;
        }
        for (final BlockPos pos : inRange(player)) {
            final IItemHandler handler = handler(player.serverLevel(), pos);
            for (int slot = 0; handler != null && slot < handler.getSlots(); slot++) {
                final ItemStack found = handler.getStackInSlot(slot);
                if (!isPlain(found, item)) {
                    continue;
                }
                if (player.getInventory().getFreeSlot() == -1 && player.getInventory().getSlotWithRemainingSpace(found) == -1) {
                    tell(player, Component.translatable("schematica.message.supplyInventoryFull"));
                    return;
                }
                final ItemStack taken = handler.extractItem(slot, found.getMaxStackSize(), false);
                if (taken.isEmpty()) {
                    continue;
                }
                player.getInventory().add(taken); // leaves what does not fit
                final ItemStack rest = ItemHandlerHelper.insertItemStacked(handler, taken, false);
                if (!rest.isEmpty()) {
                    player.drop(rest, false);
                }
                sendStatus(player);
                return;
            }
        }
        sendStatus(player);
    }

    private static void sendStatus(final ServerPlayer player) {
        final Map<Item, Integer> items = new HashMap<>();
        for (final BlockPos pos : inRange(player)) {
            final IItemHandler handler = handler(player.serverLevel(), pos);
            for (int slot = 0; handler != null && slot < handler.getSlots(); slot++) {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && isPlain(stack, stack.getItem())) {
                    items.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }
        PacketDistributor.sendToPlayer(player, new SupplyNetwork.Status(load(player), items));
    }

    /** Named, filled or enchanted items are not building material. */
    private static boolean isPlain(final ItemStack stack, final Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty();
    }

    private static boolean isAllowed(final ServerPlayer player) {
        return ServerConfig.SUPPLY_ENABLED.get() && player.isAlive() && !player.isSpectator();
    }

    private static boolean isTooSoon(final ServerPlayer player) {
        final Integer last = LAST_REQUEST.get(player);
        if (last != null && player.tickCount >= last && player.tickCount - last < MIN_TICKS_BETWEEN_REQUESTS) {
            return true;
        }
        LAST_REQUEST.put(player, player.tickCount);
        return false;
    }

    /** The same checks as for a real click, which protection mods can refuse. */
    private static boolean mayOpen(final ServerPlayer player, final ServerLevel level, final BlockPos pos) {
        return !player.server.isUnderSpawnProtection(level, pos, player) && level.mayInteract(player, pos)
                && !(level.getBlockEntity(pos) instanceof BaseContainerBlockEntity container && !container.canOpen(player))
                && !CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                        new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)).isCanceled();
    }

    private static List<BlockPos> inRange(final ServerPlayer player) {
        final double range = ServerConfig.SUPPLY_RANGE.get();
        return load(player).stream().filter(pos -> player.serverLevel().isLoaded(pos)
                && pos.distToCenterSqr(player.position()) <= range * range && player.serverLevel().mayInteract(player, pos)).toList();
    }

    @Nullable
    private static IItemHandler handler(final ServerLevel level, final BlockPos pos) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
    }

    /** Both halves of a double chest open the same inventory, so only one of them is kept. */
    private static BlockPos mainHalf(final ServerLevel level, final BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            final BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            return other.compareTo(pos) < 0 ? other : pos;
        }
        return pos;
    }

    /** Kept with the player, separately for each dimension, and also after death. */
    private static CompoundTag storage(final ServerPlayer player) {
        final CompoundTag data = player.getPersistentData();
        final CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        final CompoundTag chests = persisted.getCompound(TAG);
        persisted.put(TAG, chests);
        return chests;
    }

    private static List<BlockPos> load(final ServerPlayer player) {
        final List<BlockPos> chests = new ArrayList<>();
        for (final long pos : storage(player).getLongArray(player.level().dimension().location().toString())) {
            chests.add(BlockPos.of(pos));
        }
        return chests;
    }

    private static void save(final ServerPlayer player, final List<BlockPos> chests) {
        storage(player).put(player.level().dimension().location().toString(),
                new LongArrayTag(chests.stream().mapToLong(BlockPos::asLong).toArray()));
    }

    private static void tell(final ServerPlayer player, final Component message) {
        player.displayClientMessage(message, true);
    }
}
