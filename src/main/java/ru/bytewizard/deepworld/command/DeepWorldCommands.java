package ru.bytewizard.deepworld.command;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import ru.bytewizard.deepworld.migration.MigrationManager;

import java.util.function.Supplier;

public final class DeepWorldCommands {
    private DeepWorldCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Supplier<MigrationManager> manager) {
        dispatcher.register(Commands.literal("deepworld").requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(c -> {
                    var s = c.getSource();
                    var level = s.getServer().overworld();
                    s.sendSuccess(() -> Component.literal("DeepWorld Overworld: Y " + level.getMinBuildHeight()
                            + " .. " + (level.getMaxBuildHeight() - 1) + ", migration " +
                            (manager.get() == null ? "not started" : manager.get().paused() ? "paused" : "running")), false);
                    return 1;
                }))
                .then(Commands.literal("stats").executes(c -> stats(c.getSource(), manager.get())))
                .then(Commands.literal("queue").executes(c -> stats(c.getSource(), manager.get())))
                .then(Commands.literal("pause").executes(c -> pause(c.getSource(), manager.get(), true)))
                .then(Commands.literal("resume").executes(c -> pause(c.getSource(), manager.get(), false)))
                .then(Commands.literal("rescan").executes(c -> {
                    var s = c.getSource();
                    var m = manager.get();
                    if (m == null) return 0;
                    int count = m.rescan(s.getLevel(), new ChunkPos(BlockPos.containing(s.getPosition())));
                    s.sendSuccess(() -> Component.literal("DeepWorld: reset " + count + " loaded chunk markers"), false);
                    return count;
                })));
    }

    private static int pause(CommandSourceStack s, MigrationManager m, boolean value) {
        if (m == null) return 0;
        m.setPaused(value);
        s.sendSuccess(() -> Component.literal("DeepWorld migration " + (value ? "paused" : "resumed")), true);
        return 1;
    }

    private static int stats(CommandSourceStack s, MigrationManager m) {
        if (m == null) return 0;
        s.sendSuccess(() -> Component.literal("DeepWorld session: migrated=" + m.completed()
                + ", replaced=" + m.changed() + ", pending=" + m.pending() + ", failures=" + m.failures()), false);
        return 1;
    }
}
