package dev.itemrace.server;

import dev.itemrace.common.Fmt;
import dev.itemrace.common.Hint;
import dev.itemrace.common.Payloads;
import dev.itemrace.common.RaceSnapshot;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.DefaultPermissions;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.*;

/** Server side state machine: IDLE -> (VOTING -> RACING -> ROUND_END) x rounds -> FINISHED. */
public final class RaceManager {
    public static RaceManager INSTANCE;

    private static final class P {
        final UUID id; String name; final int color;
        int status = RaceSnapshot.ST_WAITING; long ticks, millis; int score; String vote;
        P(UUID id, String name, int color) { this.id = id; this.name = name; this.color = color; }
    }

    private final MinecraftServer server;
    private final Map<UUID, P> players = new LinkedHashMap<>();
    private final Set<Item> used = new HashSet<>();
    private final Random rng = new Random();
    private ItemPool pool;
    private boolean enabled;
    private int phase = RaceSnapshot.IDLE, round, phaseTicks, raceEndTicks;
    private long roundStartMs, raceEndRta;
    private Item target;
    private Hint hint = Hint.none();
    private List<Item> options = List.of();
    private boolean dirty;
    private UUID hostId; // first player to join an integrated (singleplayer / LAN) server

    // settings (commands)
    public int totalRounds = 7;
    public int voteSeconds = 60;
    /** null = default (20:00 in multiplayer, none in solo), -1 = infinite, else seconds. */
    public Integer limitSeconds = null;

    public RaceManager(MinecraftServer server) { this.server = server; }

    // ------------------------------------------------------------ permissions
    public static boolean canControl(ServerCommandSource s) {
        if (s.getPermissions().hasPermission(DefaultPermissions.GAMEMASTERS)) return true;
        return INSTANCE != null && s.getEntity() instanceof ServerPlayerEntity p && p.getUuid().equals(INSTANCE.hostId);
    }

    private boolean mayControl(ServerPlayerEntity p) {
        return p.getUuid().equals(hostId)
                || p.getCommandSource(server.getOverworld()).getPermissions().hasPermission(DefaultPermissions.GAMEMASTERS);
    }

    // ------------------------------------------------------------ events
    public void onJoin(ServerPlayerEntity p) {
        if (!server.isDedicated() && hostId == null) hostId = p.getUuid();
        if (enabled) {
            sync();
            dirty = true;
        } else if (mayControl(p) && ServerPlayNetworking.canSend(p, Payloads.Offer.ID)) {
            ServerPlayNetworking.send(p, new Payloads.Offer());
        }
    }

    public void onMode(ServerPlayerEntity p, boolean enable) {
        if (!mayControl(p)) return;
        if (enable) { if (!enabled) startFresh(); }
        else p.sendMessage(Text.literal("[ItemRace] Client-only mode. Press J (or /irc start) for a local race.").formatted(Formatting.GRAY), false);
    }

    public void onVote(ServerPlayerEntity sp, String id) {
        if (!enabled || phase != RaceSnapshot.VOTING) return;
        P p = players.get(sp.getUuid());
        if (p == null) return;
        if (!id.isEmpty()) {
            Identifier ident = Identifier.tryParse(id);
            if (ident == null || !options.contains(Registries.ITEM.get(ident))) return;
        }
        p.vote = id;
        p.status = RaceSnapshot.ST_LOCKED;
        dirty = true;
    }

    // ------------------------------------------------------------ control
    public void startFresh() {
        if (pool == null || !enabled) {
            say(Text.literal("[ItemRace] Building item pool...").formatted(Formatting.GRAY));
            pool = ItemPool.build(server);
            say(Text.literal("[ItemRace] " + pool.size() + " obtainable items found.").formatted(Formatting.GRAY));
        }
        enabled = true;
        used.clear();
        round = 0;
        sync();
        players.values().forEach(p -> p.score = 0);
        beginVoting();
    }

    public void stop() {
        enabled = false;
        phase = RaceSnapshot.IDLE;
        broadcast();
        players.clear();
    }

    public void skipRound() {
        if (enabled && phase == RaceSnapshot.RACING) endRound();
    }

    public String status() {
        return !enabled ? "Item race is off." :
                "Round " + round + "/" + totalRounds + ", phase " + phase + ", rounds=" + totalRounds
                        + ", vote=" + voteSeconds + "s, limit=" + (limitTicks() < 0 ? "infinite" : Fmt.clock(limitTicks()));
    }

    // ------------------------------------------------------------ tick
    public void tick() {
        if (!enabled) return;
        sync();
        phaseTicks++;
        switch (phase) {
            case RaceSnapshot.VOTING -> {
                if (allLocked() || phaseTicks >= voteSeconds * 20) resolveVote();
            }
            case RaceSnapshot.RACING -> tickRace();
            case RaceSnapshot.ROUND_END -> {
                if (phaseTicks >= 100) { if (round >= totalRounds) finish(); else beginVoting(); }
            }
            case RaceSnapshot.FINISHED -> {
                if (phaseTicks >= 600) stop();
            }
            default -> {}
        }
        if (enabled && (phaseTicks % 10 == 0 || dirty)) { dirty = false; broadcast(); }
    }

    private void sync() {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            P p = players.get(sp.getUuid());
            if (p == null) {
                p = new P(sp.getUuid(), sp.getName().getString(), players.size());
                if (phase == RaceSnapshot.RACING) p.status = RaceSnapshot.ST_RACING;
                players.put(sp.getUuid(), p);
                dirty = true;
            }
            p.name = sp.getName().getString();
        }
    }

    private List<ServerPlayerEntity> online() { return server.getPlayerManager().getPlayerList(); }

    private boolean isSolo() { return !server.isDedicated() && server.getCurrentPlayerCount() <= 1; }

    private int limitTicks() {
        if (limitSeconds == null) return isSolo() ? -1 : 20 * 60 * 20;
        return limitSeconds < 0 ? -1 : limitSeconds * 20;
    }

    // ------------------------------------------------------------ voting
    private void beginVoting() {
        round++;
        options = pool.pick(5, used);
        for (P p : players.values()) { p.vote = null; p.status = RaceSnapshot.ST_WAITING; }
        phase = RaceSnapshot.VOTING;
        phaseTicks = 0;
        dirty = true;
        say(Text.literal("[ItemRace] Round " + round + "/" + totalRounds + " - pick your item! (/irc vote)").formatted(Formatting.YELLOW));
    }

    private boolean allLocked() {
        for (ServerPlayerEntity sp : online()) {
            P p = players.get(sp.getUuid());
            if (p != null && p.vote == null) return false;
        }
        return true;
    }

    private void resolveVote() {
        Map<Item, Integer> tally = new HashMap<>();
        for (ServerPlayerEntity sp : online()) {
            P p = players.get(sp.getUuid());
            if (p == null || p.vote == null || p.vote.isEmpty()) continue;
            Identifier id = Identifier.tryParse(p.vote);
            if (id != null) tally.merge(Registries.ITEM.get(id), 1, Integer::sum);
        }
        Item chosen;
        if (tally.isEmpty()) {
            chosen = options.get(rng.nextInt(options.size()));
        } else {
            int max = Collections.max(tally.values());
            List<Item> top = tally.entrySet().stream().filter(e -> e.getValue() == max).map(Map.Entry::getKey).toList();
            chosen = top.get(rng.nextInt(top.size())); // ties -> random among the top
        }
        startRace(chosen);
    }

    // ------------------------------------------------------------ racing
    private void startRace(Item chosen) {
        target = chosen;
        used.add(chosen);
        hint = pool.hintFor(chosen);
        phase = RaceSnapshot.RACING;
        phaseTicks = 0;
        roundStartMs = System.currentTimeMillis();
        for (P p : players.values()) { p.status = RaceSnapshot.ST_RACING; p.ticks = 0; p.millis = 0; }
        dirty = true;
        say(Text.literal("[ItemRace] Target: ").formatted(Formatting.YELLOW)
                .append(new ItemStack(chosen).getName().copy().formatted(Formatting.WHITE, Formatting.BOLD)));
    }

    private void tickRace() {
        if (phaseTicks % 2 == 0) {
            for (ServerPlayerEntity sp : online()) {
                P p = players.get(sp.getUuid());
                if (p == null || p.status != RaceSnapshot.ST_RACING || !hasItem(sp, target)) continue;
                p.status = RaceSnapshot.ST_DONE;
                p.ticks = phaseTicks;
                p.millis = isSolo() ? System.currentTimeMillis() - roundStartMs : phaseTicks * 50L;
                dirty = true;
                say(Text.literal("[ItemRace] " + p.name + " got it in " + Fmt.ms(p.millis)).formatted(Formatting.GREEN));
            }
        }
        boolean allDone = true;
        for (ServerPlayerEntity sp : online()) {
            P p = players.get(sp.getUuid());
            if (p != null && p.status == RaceSnapshot.ST_RACING) { allDone = false; break; }
        }
        int limit = limitTicks();
        if (allDone || (limit >= 0 && phaseTicks >= limit)) endRound();
    }

    private static boolean hasItem(ServerPlayerEntity sp, Item item) {
        var inv = sp.getInventory();
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isOf(item)) return true;
        return sp.currentScreenHandler != null && sp.currentScreenHandler.getCursorStack().isOf(item);
    }

    private void endRound() {
        raceEndTicks = phaseTicks;
        raceEndRta = System.currentTimeMillis() - roundStartMs;
        for (P p : players.values()) if (p.status == RaceSnapshot.ST_RACING) p.status = RaceSnapshot.ST_FAILED;
        if (!isSolo()) {
            List<P> fin = new ArrayList<>();
            for (P p : players.values()) if (p.status == RaceSnapshot.ST_DONE) fin.add(p);
            fin.sort(Comparator.comparingLong(p -> p.ticks));
            for (int i = 0; i < fin.size(); i++) {
                if (i < 3) fin.get(i).score += 3 - i;
                if (i < 3) say(Text.literal("  #" + (i + 1) + " " + fin.get(i).name + "  " + Fmt.ms(fin.get(i).millis)).formatted(Formatting.GOLD));
            }
            if (fin.isEmpty()) say(Text.literal("  Nobody found it in time.").formatted(Formatting.RED));
        }
        phase = RaceSnapshot.ROUND_END;
        phaseTicks = 0;
        dirty = true;
    }

    private void finish() {
        phase = RaceSnapshot.FINISHED;
        phaseTicks = 0;
        dirty = true;
        if (!isSolo()) {
            List<P> l = new ArrayList<>(players.values());
            l.sort((a, b) -> Integer.compare(b.score, a.score));
            say(Text.literal("[ItemRace] Final standings:").formatted(Formatting.YELLOW));
            for (int i = 0; i < Math.min(3, l.size()); i++)
                say(Text.literal("  #" + (i + 1) + " " + l.get(i).name + " - " + l.get(i).score + " pts").formatted(Formatting.GOLD));
        } else {
            say(Text.literal("[ItemRace] All rounds complete!").formatted(Formatting.YELLOW));
        }
    }

    // ------------------------------------------------------------ networking
    private void say(Text t) { server.getPlayerManager().broadcast(t, false); }

    private void broadcast() {
        for (ServerPlayerEntity sp : online()) {
            if (ServerPlayNetworking.canSend(sp, Payloads.State.ID)) {
                ServerPlayNetworking.send(sp, new Payloads.State(snapshot(sp)));
            } else if (phase == RaceSnapshot.RACING && phaseTicks % 20 == 0 && target != null) {
                // vanilla client fallback: action bar text
                int lim = limitTicks();
                String t = lim < 0 ? Fmt.clock(phaseTicks) : Fmt.clock(lim - phaseTicks);
                sp.sendMessage(Text.literal("Target: ").append(new ItemStack(target).getName()).append("  " + t), true);
            }
        }
    }

    private RaceSnapshot snapshot(ServerPlayerEntity viewer) {
        RaceSnapshot s = new RaceSnapshot();
        s.phase = phase; s.round = round; s.totalRounds = totalRounds;
        s.solo = isSolo(); s.limitTicks = limitTicks();
        switch (phase) {
            case RaceSnapshot.VOTING -> { s.timerTicks = Math.max(0, voteSeconds * 20 - phaseTicks); s.voteTotalTicks = voteSeconds * 20; }
            case RaceSnapshot.RACING -> { s.timerTicks = phaseTicks; s.rtaMillis = System.currentTimeMillis() - roundStartMs; }
            case RaceSnapshot.ROUND_END, RaceSnapshot.FINISHED -> { s.timerTicks = raceEndTicks; s.rtaMillis = raceEndRta; }
            default -> {}
        }
        if (target != null && (phase == RaceSnapshot.RACING || phase == RaceSnapshot.ROUND_END)) {
            s.target = Registries.ITEM.getId(target).toString();
            hint.applyTo(s);
        }
        for (Item i : options) s.options.add(Registries.ITEM.getId(i).toString());
        P me = players.get(viewer.getUuid());
        s.myVote = me != null && me.vote != null ? me.vote : "";

        List<P> list = new ArrayList<>(players.values());
        if (phase == RaceSnapshot.FINISHED) list.sort((a, b) -> Integer.compare(b.score, a.score));
        else if (phase == RaceSnapshot.RACING || phase == RaceSnapshot.ROUND_END) {
            list.sort(Comparator.comparingLong((P p) -> p.status == RaceSnapshot.ST_DONE ? p.ticks : Long.MAX_VALUE));
        }
        for (P p : list) s.board.add(new RaceSnapshot.Entry(p.name, p.color, p.status, p.millis, p.ticks * 50L, p.score));
        return s;
    }
}
