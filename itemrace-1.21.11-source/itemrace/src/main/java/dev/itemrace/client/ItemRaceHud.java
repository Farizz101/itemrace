package dev.itemrace.client;

import dev.itemrace.common.Fmt;
import dev.itemrace.common.RaceSnapshot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class ItemRaceHud {
    private static final int[] COLORS = {0xFF4F8CFF, 0xFFFF5A7A, 0xFF3DDC97, 0xFFB07CFF, 0xFFFF9442,
            0xFF2BD9E0, 0xFFF2E04B, 0xFFFF66C4, 0xFF3B82F6};
    private static final int BG = 0xD0101419, SLOT = 0xFF222A33, YEL = 0xFFFFC72C;

    private ItemRaceHud() {}

    public static int color(int i) { return COLORS[Math.floorMod(i, COLORS.length)]; }

    public static ItemStack stack(String id) {
        Identifier ident = Identifier.tryParse(id);
        return ident == null ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(ident));
    }

    public static void render(DrawContext c, RenderTickCounter tc) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        RaceSnapshot s = ItemRaceClient.current();
        if (s == null || s.phase == RaceSnapshot.IDLE) return;
        TextRenderer tr = mc.textRenderer;
        left(c, tr, mc, s);
        if (!s.solo || s.phase == RaceSnapshot.FINISHED) right(c, tr, mc, s);
    }

    // -------------------------------------------------------------- left panel
    private static int header(DrawContext c, TextRenderer tr, int x, int y, int w, String t) {
        c.fill(x, y, x + w, y + 12, YEL);
        c.drawText(tr, Text.literal(t).formatted(Formatting.BOLD), x + 4, y + 2, 0xFF111111, false);
        return y + 12;
    }

    private static void left(DrawContext c, TextRenderer tr, MinecraftClient mc, RaceSnapshot s) {
        int x = 6, y = 6, w = 132;
        String rnd = s.round + " / " + s.totalRounds;
        if (s.phase == RaceSnapshot.FINISHED) { header(c, tr, x, y, w, "ITEM RACE COMPLETE"); return; }
        if (s.phase == RaceSnapshot.VOTING) {
            y = header(c, tr, x, y, w, "PICK YOUR ITEM · ROUND " + rnd);
            c.fill(x, y, x + w, y + 24, BG);
            long left = Math.max(0, s.timerTicks - (ItemRaceClient.runTicks - s.recvTick));
            if (s.voteTotalTicks > 0) c.drawText(tr, Fmt.clock(left) + "  TIME LEFT", x + 4, y + 3, 0xFFFFFFFF, true);
            c.drawText(tr, "Reopen the menu: /irc vote", x + 4, y + 13, 0xFFAAAAAA, false);
            return;
        }
        if (s.target.isEmpty()) return;
        y = header(c, tr, x, y, w, "TARGET · ROUND " + rnd);

        ItemStack st = stack(s.target);
        c.fill(x, y, x + w, y + 22, BG);
        c.drawItem(st, x + 3, y + 3);
        c.drawText(tr, Text.literal(tr.trimToWidth(st.getName().getString(), w - 28)).formatted(Formatting.BOLD), x + 24, y + 7, 0xFFFFFFFF, true);
        y += 22;

        List<String> lines = timerLines(s, mc);
        c.fill(x, y, x + w, y + 4 + lines.size() * 11, BG);
        for (int i = 0; i < lines.size(); i++) c.drawText(tr, lines.get(i), x + 4, y + 3 + i * 11, 0xFFFFFFFF, true);
        y += 4 + lines.size() * 11 + 2;

        if (s.hintKind.equals("craft")) {
            y = header(c, tr, x, y, w, "RECIPE · " + s.station.toUpperCase());
            c.fill(x, y, x + w, y + 60, BG);
            int sec = (int) (ItemRaceClient.runTicks / 20);
            for (int i = 0; i < 9 && i < s.slots.size(); i++) {
                int sx = x + 4 + (i % 3) * 18, sy = y + 3 + (i / 3) * 18;
                c.fill(sx, sy, sx + 17, sy + 17, SLOT);
                String[] alts = s.slots.get(i).isEmpty() ? new String[0] : s.slots.get(i).split("\\|");
                if (alts.length > 0) c.drawItem(stack(alts[sec % alts.length]), sx + 1, sy + 1);
            }
            c.drawText(tr, "→", x + 64, y + 24, 0xFFFFFFFF, true);
            c.drawItem(st, x + 80, y + 20);
        } else {
            y = header(c, tr, x, y, w, "HOW TO GET");
            Text t = switch (s.hintKind) {
                case "block" -> Text.translatable("itemrace.hint.block", Text.translatable(s.hintArg));
                case "mob" -> Text.translatable("itemrace.hint.mob", Text.translatable(s.hintArg));
                case "loot" -> Text.translatable("itemrace.hint.loot", s.hintArg);
                default -> Text.translatable("itemrace.hint.none");
            };
            List<OrderedText> wrapped = tr.wrapLines(t, w - 8);
            c.fill(x, y, x + w, y + 6 + wrapped.size() * 10, BG);
            for (int i = 0; i < wrapped.size(); i++) c.drawText(tr, wrapped.get(i), x + 4, y + 4 + i * 10, 0xFFFFFFFF, true);
        }
    }

    private static RaceSnapshot.Entry me(RaceSnapshot s, MinecraftClient mc) {
        String n = mc.player.getName().getString();
        for (RaceSnapshot.Entry e : s.board) if (e.name().equals(n)) return e;
        return null;
    }

    private static List<String> timerLines(RaceSnapshot s, MinecraftClient mc) {
        List<String> out = new ArrayList<>();
        boolean racing = s.phase == RaceSnapshot.RACING;
        long since = ItemRaceClient.runTicks - s.recvTick;
        long igt = racing ? s.timerTicks + since : s.timerTicks;
        long rta = racing ? s.rtaMillis + (System.nanoTime() - s.recvNanos) / 1_000_000L : s.rtaMillis;
        RaceSnapshot.Entry me = me(s, mc);
        if (s.solo) {
            if (me != null && me.status() == RaceSnapshot.ST_DONE) { rta = me.millis(); igt = me.igtMillis() / 50; }
            out.add("[ RTA ] " + Fmt.ms(rta));
            out.add("[ IGT ] " + Fmt.ms(igt * 50));
            if (s.limitTicks >= 0) out.add(Fmt.clock(s.limitTicks - igt) + "  TIME LEFT");
        } else if (me != null && me.status() == RaceSnapshot.ST_DONE) {
            out.add(Fmt.ms(me.millis()) + "  DONE");
        } else if (s.limitTicks >= 0) {
            out.add(Fmt.clock(s.limitTicks - igt) + "  TIME LEFT");
        } else {
            out.add(Fmt.clock(igt) + "  ELAPSED");
        }
        return out;
    }

    // -------------------------------------------------------------- leaderboard
    private static void right(DrawContext c, TextRenderer tr, MinecraftClient mc, RaceSnapshot s) {
        int w = 150, x = c.getScaledWindowWidth() - w - 6, y = 6;
        int total = s.board.size(), done = 0;
        for (RaceSnapshot.Entry e : s.board) {
            if (e.status() == RaceSnapshot.ST_DONE || e.status() == RaceSnapshot.ST_LOCKED) done++;
        }
        String title = switch (s.phase) {
            case RaceSnapshot.VOTING -> "LOCKED IN " + done + " / " + total;
            case RaceSnapshot.FINISHED -> "FINAL STANDINGS";
            default -> "FINISHED " + done + " / " + total;
        };
        y = header(c, tr, x, y, w, title);
        int rank = 0;
        for (int i = 0; i < Math.min(16, s.board.size()); i++) {
            RaceSnapshot.Entry e = s.board.get(i);
            c.fill(x, y, x + w, y + 14, BG);
            boolean ranked = s.phase == RaceSnapshot.FINISHED || e.status() == RaceSnapshot.ST_DONE;
            if (ranked) rank++;
            int rankBg = !ranked ? 0 : rank == 1 ? 0xFFFFC72C : rank == 2 ? 0xFFC0C6CC : rank == 3 ? 0xFFCD7F32 : 0xFF3A424C;
            if (ranked) c.fill(x, y, x + 12, y + 14, rankBg);
            c.drawText(tr, ranked ? String.valueOf(rank) : "-", x + (ranked ? 4 : 4), y + 3, ranked ? 0xFF111111 : 0xFF888888, false);
            c.fill(x + 15, y + 2, x + 17, y + 12, color(e.color()));
            boolean self = e.name().equals(mc.player.getName().getString());
            c.drawText(tr, tr.trimToWidth(e.name(), 70), x + 21, y + 3, self ? 0xFFFFE680 : 0xFFFFFFFF, true);
            String right;
            int col = 0xFF9AA4AF;
            switch (s.phase) {
                case RaceSnapshot.FINISHED -> { right = e.score() + " pts"; col = 0xFFFFFFFF; }
                case RaceSnapshot.VOTING -> right = e.status() == RaceSnapshot.ST_LOCKED ? "locked" : "...";
                default -> {
                    if (e.status() == RaceSnapshot.ST_DONE) { right = Fmt.ms(e.millis()); col = 0xFFFFFFFF; }
                    else if (e.status() == RaceSnapshot.ST_FAILED) right = "failed";
                    else right = "racing";
                }
            }
            c.drawText(tr, right, x + w - 4 - tr.getWidth(right), y + 3, col, false);
            y += 15;
        }
    }
}
