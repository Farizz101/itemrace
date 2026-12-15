package dev.itemrace.client;

import dev.itemrace.ItemRaceMod;
import dev.itemrace.common.Payloads;
import dev.itemrace.common.RaceSnapshot;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.text.Text;

public class ItemRaceClient implements ClientModInitializer {
    /** Client ticks that did NOT happen while the game was paused (= in-game time). */
    public static long runTicks;
    /** Last snapshot from a server running the mod in server mode (null = none). */
    public static RaceSnapshot server;
    private static boolean pendingOffer, declined, pendingVote;
    private static int lastAutoOpen = -1;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Payloads.State.ID, (payload, ctx) -> {
            RaceSnapshot s = payload.snap();
            s.recvTick = runTicks;
            s.recvNanos = System.nanoTime();
            server = s.phase == RaceSnapshot.IDLE ? null : s;
        });
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Offer.ID, (payload, ctx) -> {
            if (!declined) pendingOffer = true;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            server = null; pendingOffer = false; lastAutoOpen = -1; ClientRace.stop();
        });
        ClientTickEvents.END_CLIENT_TICK.register(ItemRaceClient::tick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ItemRaceMod.id("hud"), ItemRaceHud::render);
        ClientCommandRegistrationCallback.EVENT.register(ClientRace::registerCommands);
    }

    /** Server snapshot if server mode is running, otherwise the local (client-only) one. */
    public static RaceSnapshot current() {
        return server != null ? server : ClientRace.snapshot();
    }

    /** Safe to call from a command: the screen opens on the next client tick. */
    public static void requestOpenVote() { pendingVote = true; }

    private static void openVote(MinecraftClient mc) {
        boolean srv = server != null;
        mc.setScreen(new VoteScreen(ItemRaceClient::current,
                id -> { if (srv) ClientPlayNetworking.send(new Payloads.Vote(id)); else ClientRace.pick(id); },
                srv));
    }

    private static void tick(MinecraftClient mc) {
        if (!mc.isPaused()) runTicks++;
        if (mc.world == null || mc.player == null) return;

        if (pendingOffer && mc.currentScreen == null) {
            pendingOffer = false;
            mc.setScreen(new ConfirmScreen(yes -> {
                if (!yes) declined = true;
                ClientPlayNetworking.send(new Payloads.Mode(yes));
                mc.setScreen(null);
            }, Text.translatable("itemrace.prompt.title"), Text.translatable("itemrace.prompt.body"),
                    Text.translatable("gui.yes"), Text.translatable("gui.no")));
        }

        ClientRace.tick(mc);

        RaceSnapshot s = current();
        if (s == null) lastAutoOpen = -1;
        boolean voting = s != null && s.phase == RaceSnapshot.VOTING;
        if (voting && mc.currentScreen == null) {
            int token = s.round * 10 + s.phase;
            if (pendingVote || token != lastAutoOpen) {
                lastAutoOpen = token;
                pendingVote = false;
                openVote(mc);
            }
        } else if (!voting) {
            pendingVote = false;
        }
    }
}
