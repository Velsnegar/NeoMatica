package com.github.lunatrius.schematica.client;

import com.github.lunatrius.schematica.client.render.SchematicView;
import com.github.lunatrius.schematica.schematic.PrintRules;
import com.github.lunatrius.schematica.schematic.Schematic;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.fml.loading.FMLPaths;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The items a schematic needs, how far the player is with them, and the player's own marks. */
public final class Materials {
    public enum Mark {
        /** Not shown in the list, but still needed. */
        HIDDEN,
        /** Not placed by the printer and not needed. */
        IGNORED,
        /** Collected, because the player says so. */
        CHECKED
    }

    /** The marks by name, because another version of the mod may know others. */
    private static final JsonStore<TreeMap<String, TreeSet<String>>> STORE = new JsonStore<>(
            FMLPaths.CONFIGDIR.get().resolve("schematica-materials.json"), new TypeToken<>() {});

    private final String name;
    private final Map<Item, Integer> required = new HashMap<>();
    private Map<Item, Integer> placed = new HashMap<>();
    /** The next results, while they are being counted. */
    @Nullable
    private Map<Item, Integer> counting;
    private int column;
    private final EnumMap<Mark, TreeSet<String>> marks = new EnumMap<>(Mark.class);

    Materials(final String name, final Schematic schematic) {
        this.name = name;
        update(schematic);

        final Map<String, TreeSet<String>> saved = STORE.read().get(name);
        for (final Mark mark : Mark.values()) {
            final TreeSet<String> items = saved == null ? null : saved.get(mark.name());
            this.marks.put(mark, items == null ? new TreeSet<>() : items);
        }
    }

    /** For a schematic whose blocks were exchanged. */
    void update(final Schematic schematic) {
        this.required.clear();
        this.placed = new HashMap<>();
        this.counting = null;
        schematic.countStates().forEach((state, amount) -> PrintRules.cost(state).forEach((item, count) -> this.required.merge(item, count * amount, Integer::sum)));
    }

    public Set<Item> getItems() {
        return this.required.keySet();
    }

    public int getRequired(final Item item) {
        return this.required.getOrDefault(item, 0);
    }

    /** As of the last complete count. */
    public int getPlaced(final Item item) {
        return this.placed.getOrDefault(item, 0);
    }

    /** In the inventory and in the supply chests. */
    public int getAvailable(final Item item) {
        return countInInventory(Minecraft.getInstance().player, item) + Supplies.count(item);
    }

    public int getMissing(final Item item) {
        return Math.max(0, getRequired(item) - getPlaced(item) - getAvailable(item));
    }

    public static int countInInventory(final Player player, final Item item) {
        int count = 0;
        for (final ItemStack stack : player.getInventory().items) {
            if (isUsable(stack, item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Named, filled or enchanted items are not building material. */
    public static boolean isUsable(final ItemStack stack, final Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty();
    }

    /** Begins to look for what is already placed. The last results stay until the new ones are complete. */
    public void startCounting() {
        this.counting = new HashMap<>();
        this.column = 0;
    }

    public boolean isCounting() {
        return this.counting != null;
    }

    /** Looks at every block, so it stops when the time is up. Returns true when it completed the results. */
    public boolean continueCounting(final Placement placement, final long nanos) {
        if (this.counting == null) {
            return false;
        }
        if (!placement.isHere()) {
            this.counting = null; // the last results are still the best guess
            return false;
        }
        final long deadline = System.nanoTime() + nanos;
        final Level level = Minecraft.getInstance().level;
        final Schematic schematic = placement.getSchematic();
        final BlockPos origin = placement.getOrigin();
        final int width = schematic.getWidth();
        final BlockPos.MutableBlockPos local = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos world = new BlockPos.MutableBlockPos();
        for (; this.column < width * schematic.getLength(); this.column++) {
            if (System.nanoTime() > deadline) {
                return false;
            }
            local.set(this.column % width, 0, this.column / width);
            world.setWithOffset(local, origin);
            if (!Chunks.isLoaded(level, world.getX() >> 4, world.getZ() >> 4)) {
                continue; // too far away to know
            }
            final LevelChunk chunk = level.getChunk(world.getX() >> 4, world.getZ() >> 4);
            for (int y = 0; y < schematic.getHeight(); y++) {
                final BlockState expected = schematic.getBlockState(local.setY(y));
                if (expected.isAir()) {
                    continue;
                }
                final BlockState actual = chunk.getBlockState(world.setY(origin.getY() + y));
                if (expected == actual || PrintRules.distance(PrintRules.target(expected), actual) == 0) {
                    PrintRules.cost(expected).forEach((item, count) -> this.counting.merge(item, count, Integer::sum));
                }
            }
        }
        this.placed = this.counting;
        this.counting = null;
        return true;
    }

    public boolean has(final Mark mark, final Item item) {
        return this.marks.get(mark).contains(BuiltInRegistries.ITEM.getKey(item).toString());
    }

    public void toggle(final Mark mark, final Item item) {
        final String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (!this.marks.get(mark).remove(id)) {
            this.marks.get(mark).add(id);
        }
        STORE.change(all -> {
            final TreeMap<String, TreeSet<String>> saved = all.get(this.name) == null ? new TreeMap<>() : all.get(this.name);
            this.marks.forEach((key, items) -> saved.put(key.name(), items));
            all.put(this.name, saved);
        });
    }
}
