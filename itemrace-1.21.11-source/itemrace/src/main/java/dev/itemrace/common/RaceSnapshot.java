package dev.itemrace.common;

import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.List;

/** Everything the HUD / vote screen needs. Sent by the server, or built locally in client-only mode. */
public final class RaceSnapshot {
    public static final int IDLE = 0, VOTING = 1, RACING = 2, ROUND_END = 3, FINISHED = 4;
    // entry status
    public static final int ST_RACING = 0, ST_DONE = 1, ST_FAILED = 2, ST_LOCKED = 3, ST_WAITING = 4;

    public record Entry(String name, int color, int status, long millis, long igtMillis, int score) {}

    public int phase, round, totalRounds;
    /** VOTING: ticks left. RACING: ticks elapsed. ROUND_END: frozen elapsed ticks. */
    public int timerTicks;
    public int limitTicks = -1;       // -1 = no limit
    public int voteTotalTicks;        // 0 = no vote timer
    public long rtaMillis;
    public boolean solo;
    public String target = "", myVote = "", hintKind = "none", station = "", hintArg = "";
    public List<String> slots = new ArrayList<>();
    public List<String> options = new ArrayList<>();
    public List<Entry> board = new ArrayList<>();

    // client-only bookkeeping (not serialized)
    public transient long recvTick, recvNanos;

    public void write(PacketByteBuf b) {
        b.writeVarInt(phase); b.writeVarInt(round); b.writeVarInt(totalRounds);
        b.writeVarInt(timerTicks); b.writeInt(limitTicks); b.writeVarInt(voteTotalTicks);
        b.writeLong(rtaMillis); b.writeBoolean(solo);
        b.writeString(target); b.writeString(myVote); b.writeString(hintKind);
        b.writeString(station); b.writeString(hintArg);
        writeList(b, slots); writeList(b, options);
        b.writeVarInt(board.size());
        for (Entry e : board) {
            b.writeString(e.name()); b.writeVarInt(e.color()); b.writeVarInt(e.status());
            b.writeLong(e.millis()); b.writeLong(e.igtMillis()); b.writeVarInt(e.score());
        }
    }

    public static RaceSnapshot read(PacketByteBuf b) {
        RaceSnapshot s = new RaceSnapshot();
        s.phase = b.readVarInt(); s.round = b.readVarInt(); s.totalRounds = b.readVarInt();
        s.timerTicks = b.readVarInt(); s.limitTicks = b.readInt(); s.voteTotalTicks = b.readVarInt();
        s.rtaMillis = b.readLong(); s.solo = b.readBoolean();
        s.target = b.readString(); s.myVote = b.readString(); s.hintKind = b.readString();
        s.station = b.readString(); s.hintArg = b.readString();
        s.slots = readList(b); s.options = readList(b);
        int n = b.readVarInt();
        for (int i = 0; i < n; i++) {
            s.board.add(new Entry(b.readString(), b.readVarInt(), b.readVarInt(),
                    b.readLong(), b.readLong(), b.readVarInt()));
        }
        return s;
    }

    private static void writeList(PacketByteBuf b, List<String> l) {
        b.writeVarInt(l.size());
        for (String s : l) b.writeString(s);
    }

    private static List<String> readList(PacketByteBuf b) {
        int n = b.readVarInt();
        List<String> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(b.readString());
        return l;
    }
}
