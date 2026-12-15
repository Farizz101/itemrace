package dev.itemrace.common;

import net.minecraft.item.ItemStack;
import net.minecraft.recipe.display.FurnaceRecipeDisplay;
import net.minecraft.recipe.display.RecipeDisplay;
import net.minecraft.recipe.display.ShapedCraftingRecipeDisplay;
import net.minecraft.recipe.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.recipe.display.SlotDisplay;
import net.minecraft.registry.Registries;
import net.minecraft.util.context.ContextParameterMap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * How to obtain an item. kind = craft | block | mob | none.
 * craft: station label + 9 slots (each "id" or "id|id|..." alternatives, "" = empty).
 * block / mob: arg = translation key.
 */
public record Hint(String kind, String station, List<String> slots, String arg) {

    public static Hint none() { return new Hint("none", "", List.of(), ""); }

    public void applyTo(RaceSnapshot s) {
        s.hintKind = kind; s.station = station; s.slots = new ArrayList<>(slots); s.hintArg = arg;
    }

    /** Converts a (1.21.2+) recipe display into a hint, or null if unsupported. */
    public static Hint fromDisplay(RecipeDisplay d, ContextParameterMap ctx) {
        List<String> slots = new ArrayList<>(Collections.nCopies(9, ""));
        String station = station(d.craftingStation(), ctx);
        if (d instanceof ShapedCraftingRecipeDisplay s) {
            int w = Math.max(1, s.width());
            List<SlotDisplay> ing = s.ingredients();
            for (int i = 0; i < ing.size(); i++) {
                int x = i % w, y = i / w;
                if (x < 3 && y < 3) slots.set(y * 3 + x, alts(ing.get(i), ctx));
            }
            return new Hint("craft", station, slots, "");
        }
        if (d instanceof ShapelessCraftingRecipeDisplay s) {
            List<SlotDisplay> ing = s.ingredients();
            for (int i = 0; i < Math.min(9, ing.size()); i++) slots.set(i, alts(ing.get(i), ctx));
            return new Hint("craft", station, slots, "");
        }
        if (d instanceof FurnaceRecipeDisplay f) {
            slots.set(4, alts(f.ingredient(), ctx));
            return new Hint("craft", station, slots, "");
        }
        return null;
    }

    private static String station(SlotDisplay sd, ContextParameterMap ctx) {
        try {
            ItemStack st = sd.getFirst(ctx);
            if (!st.isEmpty()) return Registries.ITEM.getId(st.getItem()).getPath().replace('_', ' ');
        } catch (Exception ignored) {}
        return "crafting table";
    }

    private static String alts(SlotDisplay sd, ContextParameterMap ctx) {
        Set<String> out = new LinkedHashSet<>();
        try {
            for (ItemStack s : sd.getStacks(ctx)) {
                if (s.isEmpty()) continue;
                out.add(Registries.ITEM.getId(s.getItem()).toString());
                if (out.size() >= 8) break;
            }
        } catch (Exception ignored) {}
        return String.join("|", out);
    }
}
