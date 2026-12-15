package dev.itemrace.common;

import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.Set;

/** Items that are technically obtainable but make for terrible race targets. Edit freely. */
public final class ItemFilter {
    public static final Set<String> BANNED = Set.of(
            "minecraft:dragon_egg", "minecraft:elytra", "minecraft:enchanted_golden_apple",
            "minecraft:nether_star", "minecraft:beacon", "minecraft:totem_of_undying",
            "minecraft:heavy_core", "minecraft:mace", "minecraft:trial_key", "minecraft:ominous_trial_key",
            "minecraft:echo_shard", "minecraft:recovery_compass", "minecraft:wither_skeleton_skull",
            "minecraft:dragon_head", "minecraft:conduit", "minecraft:heart_of_the_sea");

    public static final Set<String> CREATIVE_ONLY = Set.of(
            "air", "bedrock", "barrier", "light", "command_block", "chain_command_block", "repeating_command_block",
            "command_block_minecart", "structure_block", "structure_void", "jigsaw", "debug_stick", "knowledge_book",
            "end_portal_frame", "spawner", "trial_spawner", "vault", "reinforced_deepslate", "budding_amethyst",
            "petrified_oak_slab", "frogspawn", "farmland", "dirt_path", "written_book", "filled_map", "test_block",
            "test_instance_block", "player_head", "end_gateway", "nether_portal", "end_portal");

    private ItemFilter() {}

    public static boolean banned(Item item) {
        if (item == Items.AIR) return true;
        Identifier id = Registries.ITEM.getId(item);
        String p = id.getPath();
        return BANNED.contains(id.toString()) || CREATIVE_ONLY.contains(p) || p.startsWith("infested_") || p.startsWith("music_disc_") || p.startsWith("netherite_")
                || p.endsWith("_smithing_template") || p.endsWith("_spawn_egg");
    }
}
