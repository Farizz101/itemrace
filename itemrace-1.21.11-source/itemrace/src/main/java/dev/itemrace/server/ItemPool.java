package dev.itemrace.server;

import dev.itemrace.common.Hint;
import dev.itemrace.common.ItemFilter;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.loot.context.LootWorldContext;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.display.RecipeDisplay;
import net.minecraft.recipe.display.SlotDisplayContexts;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.context.ContextParameterMap;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/**
 * Builds the list of items that are provably obtainable in survival:
 *  - every recipe display (crafting, smelting, ...) of the loaded data packs,
 *  - every block drop, simulated through the real block loot tables,
 *  - a small table of well known mob drops.
 * Anything without a source is never offered.
 */
public final class ItemPool {
    private static final String[] PRIORITY = {"block", "mob", "craft", "self"};

    /** {item, mob} pairs. Missing items/mobs are skipped silently. */
    private static final String[][] MOB_DROPS = {
            {"bone", "skeleton"}, {"arrow", "skeleton"}, {"string", "spider"}, {"spider_eye", "spider"},
            {"gunpowder", "creeper"}, {"ender_pearl", "enderman"}, {"blaze_rod", "blaze"}, {"ghast_tear", "ghast"},
            {"slime_ball", "slime"}, {"rotten_flesh", "zombie"}, {"leather", "cow"}, {"beef", "cow"},
            {"porkchop", "pig"}, {"chicken", "chicken"}, {"feather", "chicken"}, {"egg", "chicken"},
            {"mutton", "sheep"}, {"white_wool", "sheep"}, {"rabbit", "rabbit"}, {"rabbit_hide", "rabbit"},
            {"ink_sac", "squid"}, {"glow_ink_sac", "glow_squid"}, {"phantom_membrane", "phantom"},
            {"shulker_shell", "shulker"}, {"magma_cream", "magma_cube"}, {"prismarine_shard", "guardian"},
            {"prismarine_crystals", "guardian"}, {"nautilus_shell", "drowned"}, {"cod", "cod"},
            {"salmon", "salmon"}, {"pufferfish", "pufferfish"}, {"tropical_fish", "tropical_fish"},
            {"breeze_rod", "breeze"}, {"gold_nugget", "zombified_piglin"}, {"wither_skeleton_skull", "wither_skeleton"}};

    private final Map<Item, Map<String, Hint>> found = new LinkedHashMap<>();
    private List<Item> items = List.of();

    private ItemPool() {}

    public static ItemPool build(MinecraftServer server) {
        ItemPool pool = new ItemPool();
        ServerWorld world = server.getOverworld();

        // ---- recipes (via recipe displays) ----
        try {
            ContextParameterMap ctx = SlotDisplayContexts.createParameters(world);
            for (RecipeEntry<?> e : server.getRecipeManager().values()) {
                try {
                    for (RecipeDisplay d : e.value().getDisplays()) {
                        Hint h = Hint.fromDisplay(d, ctx);
                        if (h == null) continue;
                        for (ItemStack out : d.result().getStacks(ctx)) {
                            if (!out.isEmpty()) pool.add(out.getItem(), "craft", h);
                        }
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}

        // ---- blocks: simulate the real loot tables of every block state ----
        ItemStack pick = new ItemStack(Items.NETHERITE_PICKAXE);
        ItemStack shears = new ItemStack(Items.SHEARS);
        for (Block b : Registries.BLOCK) {
            Hint h = new Hint("block", "", List.of(), b.getTranslationKey());
            for (BlockState st : b.getStateManager().getStates()) {
                boolean def = st == b.getDefaultState();
                for (ItemStack tool : new ItemStack[]{pick, shears}) {
                    int tries = (tool == pick && def) ? 6 : 1; // rare drops (flint, saplings, ...)
                    for (int i = 0; i < tries; i++) {
                        try {
                            LootWorldContext.Builder pb = new LootWorldContext.Builder(world)
                                    .add(LootContextParameters.ORIGIN, Vec3d.ZERO)
                                    .add(LootContextParameters.TOOL, tool);
                            for (ItemStack d : st.getDroppedStacks(pb)) {
                                if (d.isEmpty()) continue;
                                Item di = d.getItem();
                                if (di == b.asItem()) { pool.add(di, "self", h); continue; }
                                // e.g. piston_head "dropping" a piston is a technicality
                                if (b.asItem() == Items.AIR && di instanceof BlockItem) continue;
                                pool.add(di, "block", h);
                            }
                        } catch (Exception ignored) {}
                    }
                }
            }
        }

        // ---- well known mob drops ----
        for (String[] md : MOB_DROPS) {
            Item it = Registries.ITEM.get(Identifier.of("minecraft", md[0]));
            if (it == Items.AIR) continue;
            pool.add(it, "mob", new Hint("mob", "", List.of(), "entity.minecraft." + md[1]));
        }

        List<Item> list = new ArrayList<>();
        for (Item i : pool.found.keySet()) if (!ItemFilter.banned(i)) list.add(i);
        pool.items = list;
        return pool;
    }

    private void add(Item item, String key, Hint h) {
        if (item == Items.AIR) return;
        found.computeIfAbsent(item, k -> new LinkedHashMap<>()).putIfAbsent(key, h);
    }

    public int size() { return items.size(); }

    public Hint hintFor(Item item) {
        Map<String, Hint> m = found.get(item);
        if (m == null) return Hint.none();
        for (String k : PRIORITY) if (m.containsKey(k)) return m.get(k);
        return Hint.none();
    }

    public List<Item> pick(int n, Collection<Item> exclude) {
        List<Item> l = new ArrayList<>(items);
        l.removeAll(exclude);
        Collections.shuffle(l);
        return new ArrayList<>(l.subList(0, Math.min(n, l.size())));
    }
}
