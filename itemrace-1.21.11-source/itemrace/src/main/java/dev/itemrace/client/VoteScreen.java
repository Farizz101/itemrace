package dev.itemrace.client;

import dev.itemrace.common.Fmt;
import dev.itemrace.common.RaceSnapshot;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class VoteScreen extends Screen {
    private final Supplier<RaceSnapshot> snap;
    private final Consumer<String> picker;
    private final boolean multi;
    private String selected = "";
    private int cw, ch = 104, gap = 8, left, top;

    public VoteScreen(Supplier<RaceSnapshot> snap, Consumer<String> picker, boolean multi) {
        super(Text.translatable("itemrace.vote.title"));
        this.snap = snap; this.picker = picker; this.multi = multi;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        cw = Math.max(60, Math.min(88, (width - 60) / 5 - gap));
        left = (width - (5 * cw + 4 * gap)) / 2;
        top = height / 2 - ch / 2 - 10;
        if (multi) {
            addDrawableChild(ButtonWidget.builder(Text.translatable("itemrace.ready"), b -> picker.accept(""))
                    .dimensions(width / 2 - 55, height - 34, 110, 20).build());
        }
    }

    @Override
    public void tick() {
        RaceSnapshot s = snap.get();
        if (s == null || s.phase != RaceSnapshot.VOTING) close();
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        RaceSnapshot s = snap.get();
        if (s == null) return;

        // title
        String badge = "ROUND " + s.round + " / " + s.totalRounds;
        int bw = textRenderer.getWidth(badge) + 8;
        int ty = top - 46;
        c.getMatrices().pushMatrix();
        c.getMatrices().scale(2f, 2f);
        c.drawCenteredTextWithShadow(textRenderer, Text.literal("PICK YOUR ITEM").formatted(net.minecraft.util.Formatting.BOLD), width / 4 + 16, ty / 2, 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        int bx = width / 2 - 110;
        c.fill(bx - bw - 6, ty + 2, bx - 6, ty + 14, 0xFFFFC72C);
        c.drawText(textRenderer, badge, bx - bw - 2, ty + 4, 0xFF111111, false);
        if (s.voteTotalTicks > 0) {
            long l = Math.max(0, s.timerTicks - (ItemRaceClient.runTicks - s.recvTick));
            c.drawText(textRenderer, Fmt.clock(l), width / 2 + 88, ty + 4, 0xFFFFC72C, true);
        }
        c.drawCenteredTextWithShadow(textRenderer, multi
                ? "Your pick goes into the roulette. Picks stay hidden until everyone is in."
                : "Pick the item you want to race for.", width / 2, top - 20, 0xFFAAAAAA);

        // cards
        String mine = s.myVote.isEmpty() ? selected : s.myVote;
        for (int i = 0; i < s.options.size(); i++) {
            int x = left + i * (cw + gap), y = top;
            boolean hover = mx >= x && mx < x + cw && my >= y && my < y + ch;
            boolean sel = s.options.get(i).equals(mine);
            c.fill(x - 1, y - 1, x + cw + 1, y + ch + 1, sel ? 0xFFFFC72C : hover ? 0xFF6B7683 : 0xFF2B323B);
            c.fill(x, y, x + cw, y + ch, 0xE0141A20);
            ItemStack st = ItemRaceHud.stack(s.options.get(i));
            c.getMatrices().pushMatrix();
            c.getMatrices().translate(x + cw / 2f - 24, y + 14);
            c.getMatrices().scale(3f, 3f);
            c.drawItem(st, 0, 0);
            c.getMatrices().popMatrix();
            List<OrderedText> lines = textRenderer.wrapLines(st.getName(), cw - 6);
            for (int l = 0; l < Math.min(3, lines.size()); l++) {
                OrderedText o = lines.get(l);
                c.drawText(textRenderer, o, x + (cw - textRenderer.getWidth(o)) / 2, y + 72 + l * 10, 0xFFFFFFFF, false);
            }
        }

        // locked-in list
        if (multi) {
            int locked = 0;
            for (RaceSnapshot.Entry e : s.board) if (e.status() == RaceSnapshot.ST_LOCKED) locked++;
            String hd = locked + " / " + s.board.size() + " LOCKED IN";
            c.drawCenteredTextWithShadow(textRenderer, hd, width / 2, top + ch + 14, 0xFF9AA4AF);
            int x = left, y = top + ch + 30;
            for (RaceSnapshot.Entry e : s.board) {
                String t = e.name() + (e.status() == RaceSnapshot.ST_LOCKED ? " ✔" : " ...");
                int w = textRenderer.getWidth(t) + 16;
                if (x + w > left + 5 * cw + 4 * gap) { x = left; y += 14; }
                c.fill(x, y + 1, x + 5, y + 8, ItemRaceHud.color(e.color()));
                c.drawText(textRenderer, t, x + 8, y, 0xFFCCD3DA, false);
                x += w + 6;
            }
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x(), my = click.y();
        RaceSnapshot s = snap.get();
        if (click.button() == 0 && s != null) {
            for (int i = 0; i < s.options.size(); i++) {
                int x = left + i * (cw + gap);
                if (mx >= x && mx < x + cw && my >= top && my < top + ch) {
                    selected = s.options.get(i);
                    picker.accept(selected);
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }
}
