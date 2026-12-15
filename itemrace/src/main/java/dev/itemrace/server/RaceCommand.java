package dev.itemrace.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class RaceCommand {
    private RaceCommand() {}

    private static int fb(CommandContext<ServerCommandSource> c, String msg) {
        c.getSource().sendFeedback(() -> Text.literal("[ItemRace] " + msg), false);
        return 1;
    }

    public static void register(CommandDispatcher<ServerCommandSource> d, CommandRegistryAccess ra,
                                CommandManager.RegistrationEnvironment env) {
        d.register(literal("itemrace").requires(RaceManager::canControl)
                .then(literal("start").executes(c -> { RaceManager.INSTANCE.startFresh(); return 1; }))
                .then(literal("stop").executes(c -> { RaceManager.INSTANCE.stop(); return fb(c, "Stopped."); }))
                .then(literal("skip").executes(c -> { RaceManager.INSTANCE.skipRound(); return 1; }))
                .then(literal("status").executes(c -> fb(c, RaceManager.INSTANCE.status())))
                .then(literal("rounds").then(argument("n", IntegerArgumentType.integer(1, 100)).executes(c -> {
                    RaceManager.INSTANCE.totalRounds = IntegerArgumentType.getInteger(c, "n");
                    return fb(c, "Rounds: " + RaceManager.INSTANCE.totalRounds);
                })))
                .then(literal("votetime").then(argument("seconds", IntegerArgumentType.integer(5, 600)).executes(c -> {
                    RaceManager.INSTANCE.voteSeconds = IntegerArgumentType.getInteger(c, "seconds");
                    return fb(c, "Vote time: " + RaceManager.INSTANCE.voteSeconds + "s");
                })))
                .then(literal("time")
                        .then(literal("infinite").executes(c -> { RaceManager.INSTANCE.limitSeconds = -1; return fb(c, "Time limit: infinite"); }))
                        .then(literal("default").executes(c -> { RaceManager.INSTANCE.limitSeconds = null; return fb(c, "Time limit: default (20:00 multiplayer / none solo)"); }))
                        .then(argument("minutes", DoubleArgumentType.doubleArg(0.1, 600)).executes(c -> {
                            double m = DoubleArgumentType.getDouble(c, "minutes");
                            RaceManager.INSTANCE.limitSeconds = (int) Math.round(m * 60);
                            return fb(c, "Time limit: " + m + " min");
                        }))));
    }
}
