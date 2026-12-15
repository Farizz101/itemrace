package dev.itemrace.common;

import dev.itemrace.ItemRaceMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

public final class Payloads {
    private Payloads() {}

    /** S2C: full race state for the receiving player. */
    public record State(RaceSnapshot snap) implements CustomPayload {
        public static final Id<State> ID = new Id<>(ItemRaceMod.id("state"));
        public static final PacketCodec<RegistryByteBuf, State> CODEC =
                PacketCodec.of((v, b) -> v.snap.write(b), b -> new State(RaceSnapshot.read(b)));
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** S2C: "do you want to enable server mode?" prompt (only sent to players with control). */
    public record Offer() implements CustomPayload {
        public static final Id<Offer> ID = new Id<>(ItemRaceMod.id("offer"));
        public static final PacketCodec<RegistryByteBuf, Offer> CODEC = PacketCodec.unit(new Offer());
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** C2S: vote for an item id. Empty string = ready without voting. */
    public record Vote(String itemId) implements CustomPayload {
        public static final Id<Vote> ID = new Id<>(ItemRaceMod.id("vote"));
        public static final PacketCodec<RegistryByteBuf, Vote> CODEC =
                PacketCodec.tuple(PacketCodecs.STRING, Vote::itemId, Vote::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** C2S: answer to the Offer prompt. */
    public record Mode(boolean enable) implements CustomPayload {
        public static final Id<Mode> ID = new Id<>(ItemRaceMod.id("mode"));
        public static final PacketCodec<RegistryByteBuf, Mode> CODEC =
                PacketCodec.tuple(PacketCodecs.BOOL, Mode::enable, Mode::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
}
