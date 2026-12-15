package dev.itemrace.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.itemrace.common.Hint;
import dev.itemrace.common.ItemFilter;
import dev.itemrace.common.Fmt;
import dev.itemrace.common.RaceSnapshot;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.*;

/**
 * Client-only mode: purely visual, never talks to the server, so it is safe on public servers.
 * Solo style: timer counts up (RTA + IGT), item is detected from the local inventory.
 */
public final class ClientRace {
    /** Client-only mode cannot see recipes or loot tables (the server never sends them), so it uses a curated survival list. */
    private static final String[] POOL = {
            "coal", "raw_iron", "raw_copper", "raw_gold", "iron_ingot", "gold_ingot", "copper_ingot", "diamond", "emerald",
            "lapis_lazuli", "redstone", "quartz", "obsidian", "gravel", "flint", "sand", "clay_ball", "string", "feather",
            "bone", "gunpowder", "ender_pearl", "blaze_rod", "slime_ball", "leather", "ink_sac", "apple", "sweet_berries",
            "glow_berries", "cactus", "sugar_cane", "pumpkin", "melon_slice", "kelp", "honeycomb", "amethyst_shard",
            "nautilus_shell", "prismarine_shard", "ghast_tear", "rotten_flesh", "spider_eye", "glowstone_dust", "netherrack",
            "soul_sand", "cobweb", "bamboo", "crafting_table", "furnace", "chest", "barrel", "smoker", "blast_furnace",
            "stonecutter", "loom", "cartography_table", "fletching_table", "smithing_table", "grindstone", "composter",
            "lectern", "bookshelf", "enchanting_table", "anvil", "brewing_stand", "cauldron", "jukebox", "note_block",
            "hopper", "dropper", "dispenser", "piston", "sticky_piston", "observer", "comparator", "repeater", "daylight_detector",
            "tnt", "lever", "tripwire_hook", "rail", "powered_rail", "detector_rail", "activator_rail", "minecart",
            "oak_boat", "bucket", "water_bucket", "lava_bucket", "compass", "clock", "map", "shears", "flint_and_steel",
            "fishing_rod", "carrot_on_a_stick", "lead", "name_tag", "bow", "crossbow", "arrow", "shield", "spyglass",
            "wooden_pickaxe", "stone_pickaxe", "iron_pickaxe", "diamond_pickaxe", "iron_axe", "iron_shovel", "iron_hoe",
            "iron_sword", "diamond_sword", "iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots",
            "diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots", "golden_apple", "golden_carrot",
            "bread", "cake", "cookie", "pumpkin_pie", "mushroom_stew", "rabbit_stew", "bowl", "paper", "book", "bookshelf",
            "painting", "item_frame", "armor_stand", "bed", "white_bed", "ladder", "oak_sign", "oak_door", "iron_door",
            "iron_bars", "glass_pane", "glass_bottle", "brick", "bricks", "stone_bricks", "terracotta", "glowstone",
            "sea_lantern", "lantern", "torch", "campfire", "soul_campfire", "beacon_base_placeholder", "end_rod", "lightning_rod",
            "copper_block", "iron_block", "gold_block", "diamond_block", "emerald_block", "slime_block", "honey_block",
            "bone_block", "magma_block", "packed_ice", "blue_ice", "sponge", "hay_block", "scaffolding", "target",
            "tinted_glass", "spyglass", "bundle", "brush", "decorated_pot", "calibrated_sculk_sensor", "crafter"};

    private static boolean active;
    private static int round, total = 7;
    private static Integer limitSec = null; // null/-1 = counts up forever
    private static RaceSnapshot snap;
    private static Map<Item, Hint> hints;
    private static List<Item> items;
    private static final Set<Item> used = new HashSet<>();
    private static Item target;
    private static long nextAt;

    private ClientRace() {}

    public static RaceSnapshot snapshot() { return active ? snap : null; }

    public static void stop() { active = false; snap = null; }

    public static void start(MinecraftClient mc) {
        if (ItemRaceClient.server != null) {
            mc.player.sendMessage(Text.translatable("itemrace.server_active"), false);
            return;
        }
        ensurePool(mc);
        used.clear();
        round = 0;
        active = true;
        nextRound(mc);
    }

    private static void ensurePool(MinecraftClient mc) {
        if (hints != null) return;
        hints = new LinkedHashMap<>();
        for (String id : POOL) {
            Item it = Registries.ITEM.get(Identifier.of("minecraft", id));
            if (it != Items.AIR) hints.put(it, Hint.none());
        }
        items = new ArrayList<>();
        for (Item i : hints.keySet()) if (!ItemFilter.banned(i)) items.add(i);
    }

    private static void nextRound(MinecraftClient mc) {
        round++;
        if (round > total) {
            mc.player.sendMessage(Text.translatable("itemrace.done"), false);
            stop();
            return;
        }
        List<Item> pool = new ArrayList<>(items);
        pool.removeAll(used);
        Collections.shuffle(pool);
        RaceSnapshot s = new RaceSnapshot();
        s.solo = true; s.phase = RaceSnapshot.VOTING; s.round = round; s.totalRounds = total;
        for (int i = 0; i < Math.min(5, pool.size()); i++) s.options.add(Registries.ITEM.getId(pool.get(i)).toString());
        snap = s;
    }

    public static void pick(String id) {
        if (!active || snap == null || !snap.options.contains(id)) return;
        Item item = Registries.ITEM.get(Identifier.of(id));
        target = item;
        used.add(item);
        RaceSnapshot s = new RaceSnapshot();
        s.solo = true; s.phase = RaceSnapshot.RACING; s.round = round; s.totalRounds = total;
        s.target = id;
        s.limitTicks = (limitSec == null || limitSec < 0) ? -1 : limitSec * 20;
        s.recvTick = ItemRaceClient.runTicks;
        s.recvNanos = System.nanoTime();
        hints.getOrDefault(item, Hint.none()).applyTo(s);
        snap = s;
    }

    public static void tick(MinecraftClient mc) {
        if (!active || snap == null || mc.player == null) return;
        if (snap.phase == RaceSnapshot.RACING) {
            long elapsed = ItemRaceClient.runTicks - snap.recvTick;
            if (has(mc.player, target)) finish(mc, false, elapsed);
            else if (snap.limitTicks >= 0 && elapsed >= snap.limitTicks) finish(mc, true, elapsed);
        } else if (snap.phase == RaceSnapshot.ROUND_END && ItemRaceClient.runTicks >= nextAt) {
            nextRound(mc);
        }
    }

    private static boolean has(PlayerEntity p, Item item) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isOf(item)) return true;
        return p.currentScreenHandler != null && p.currentScreenHandler.getCursorStack().isOf(item);
    }

    private static void finish(MinecraftClient mc, boolean failed, long elapsed) {
        long rta = (System.nanoTime() - snap.recvNanos) / 1_000_000L;
        snap.phase = RaceSnapshot.ROUND_END;
        snap.timerTicks = (int) elapsed;
        snap.rtaMillis = rta;
        snap.board = new ArrayList<>(List.of(new RaceSnapshot.Entry(mc.player.getName().getString(), 0,
                failed ? RaceSnapshot.ST_FAILED : RaceSnapshot.ST_DONE, rta, elapsed * 50L, 0)));
        nextAt = ItemRaceClient.runTicks + 80;
        mc.player.sendMessage(Text.literal(failed ? "Time's up!" : "Got it!  RTA " + Fmt.ms(rta) + "  IGT " + Fmt.ms(elapsed * 50L)), false);
    }

    public static void registerCommands(CommandDispatcher<FabricClientCommandSource> d, CommandRegistryAccess ra) {
        d.register(ClientCommandManager.literal("irc")
                .then(ClientCommandManager.literal("start").executes(c -> { start(MinecraftClient.getInstance()); return 1; }))
                .then(ClientCommandManager.literal("vote").executes(c -> { ItemRaceClient.requestOpenVote(); return 1; }))
                .then(ClientCommandManager.literal("stop").executes(c -> { stop(); return 1; }))
                .then(ClientCommandManager.literal("rounds").then(ClientCommandManager.argument("n", IntegerArgumentType.integer(1, 100))
                        .executes(c -> { total = IntegerArgumentType.getInteger(c, "n"); return 1; })))
                .then(ClientCommandManager.literal("time")
                        .then(ClientCommandManager.literal("infinite").executes(c -> { limitSec = null; return 1; }))
                        .then(ClientCommandManager.argument("minutes", DoubleArgumentType.doubleArg(0.1, 600))
                                .executes(c -> { limitSec = (int) Math.round(DoubleArgumentType.getDouble(c, "minutes") * 60); return 1; }))));
    }
}
