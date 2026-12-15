package dev.itemrace;

import dev.itemrace.common.Payloads;
import dev.itemrace.server.RaceCommand;
import dev.itemrace.server.RaceManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.util.Identifier;

public class ItemRaceMod implements ModInitializer {
    public static final String ID = "itemrace";

    public static Identifier id(String path) { return Identifier.of(ID, path); }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(Payloads.State.ID, Payloads.State.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Offer.ID, Payloads.Offer.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Vote.ID, Payloads.Vote.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Mode.ID, Payloads.Mode.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(Payloads.Vote.ID, (payload, ctx) -> {
            if (RaceManager.INSTANCE != null) RaceManager.INSTANCE.onVote(ctx.player(), payload.itemId());
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Mode.ID, (payload, ctx) -> {
            if (RaceManager.INSTANCE != null) RaceManager.INSTANCE.onMode(ctx.player(), payload.enable());
        });

        ServerLifecycleEvents.SERVER_STARTED.register(s -> RaceManager.INSTANCE = new RaceManager(s));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> RaceManager.INSTANCE = null);
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (RaceManager.INSTANCE != null) RaceManager.INSTANCE.tick();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (RaceManager.INSTANCE != null) RaceManager.INSTANCE.onJoin(handler.getPlayer());
        });
        CommandRegistrationCallback.EVENT.register(RaceCommand::register);
    }
}
