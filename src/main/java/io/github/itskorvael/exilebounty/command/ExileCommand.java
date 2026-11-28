package io.github.itskorvael.exilebounty.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.exile.ExileRecord;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.UUID;

/**
 * <pre>
 *   /exile add &lt;player&gt; [reason]
 *   /exile release &lt;player&gt;
 *   /exile list
 *   /exile status [player]
 *   /exile arrival set        set the default arrival point (stand in the exile world)
 *   /exile reload
 * </pre>
 */
public final class ExileCommand {

    private static final String PERMISSION = "exilebounty.exile";

    private ExileCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> build(ExileBountyPlugin plugin) {
        return Commands.literal("exile")
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(Cmd::suggestPlayers)
                                .executes(ctx -> add(ctx, plugin, "Exiled by staff"))
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> add(ctx, plugin, StringArgumentType.getString(ctx, "reason"))))))
                .then(Commands.literal("release")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, b) -> Cmd.suggestEach(b, plugin.exile().exiled().stream()
                                        .map(r -> ExileBountyPlugin.nameOf(r.player())).toList()))
                                .executes(ctx -> release(ctx, plugin))))
                .then(Commands.literal("list").executes(ctx -> list(ctx, plugin)))
                .then(Commands.literal("status")
                        .executes(ctx -> status(ctx, plugin, null))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(Cmd::suggestPlayers)
                                .executes(ctx -> status(ctx, plugin, StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("arrival")
                        .then(Commands.literal("set").executes(ctx -> setArrival(ctx, plugin))))
                .then(Commands.literal("backup").executes(ctx -> {
                    CommandSender sender = ctx.getSource().getSender();
                    plugin.messages().send(sender, "generic.backup-start");
                    plugin.backupNow("manual").whenComplete((path, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (error == null) {
                            plugin.messages().send(sender, "generic.backup-done", Messages.p("file", path.getFileName().toString()));
                        } else {
                            plugin.messages().send(sender, "generic.backup-failed", Messages.p("error", String.valueOf(error.getMessage())));
                        }
                    }));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("reload").executes(ctx -> reload(ctx, plugin)))
                .build();
    }

    private static int add(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, String reason) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        String name = StringArgumentType.getString(ctx, "player");
        OfflinePlayer target = Cmd.resolve(name);
        if (target == null) {
            messages.send(sender, "generic.unknown-player", Messages.p("player", name));
            return 0;
        }
        if (plugin.exile().exileWorld() == null) {
            messages.send(sender, "exile.no-world");
            return 0;
        }
        UUID by = sender instanceof Player p ? p.getUniqueId() : null;
        if (!plugin.exile().exile(target.getUniqueId(), by, reason, false)) {
            messages.send(sender, "exile.already-exiled", Messages.p("player", name));
            return 0;
        }
        messages.send(sender, "exile.exiled-sender", Messages.p("player", name));
        Player online = target.getPlayer();
        if (online != null) {
            messages.send(online, "exile.exiled");
            messages.send(online, "exile.exiled-reason", Messages.p("reason", reason));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int release(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        String name = StringArgumentType.getString(ctx, "player");
        OfflinePlayer target = Cmd.resolve(name);
        if (target == null) {
            messages.send(sender, "generic.unknown-player", Messages.p("player", name));
            return 0;
        }
        if (!plugin.exile().release(target.getUniqueId(), "staff:" + sender.getName())) {
            messages.send(sender, "exile.not-exiled", Messages.p("player", name));
            return 0;
        }
        messages.send(sender, "exile.released-sender", Messages.p("player", name));
        Player online = target.getPlayer();
        if (online != null) {
            // Staff release: send them home rather than leave them stranded in the Nether.
            Location home = Bukkit.getWorlds().get(0).getSpawnLocation();
            plugin.exile().teleport(online, home);
            messages.send(online, "exile.released");
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int list(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Collection<ExileRecord> exiles = plugin.exile().exiled();
        if (exiles.isEmpty()) {
            plugin.messages().send(sender, "exile.list-none");
            return Command.SINGLE_SUCCESS;
        }
        plugin.messages().send(sender, "exile.list-header");
        long now = System.currentTimeMillis();
        for (ExileRecord record : exiles) {
            plugin.messages().sendRaw(sender, "exile.list-line",
                    Messages.p("player", ExileBountyPlugin.nameOf(record.player())),
                    Messages.p("since", TimeFormat.format(now - record.since())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int status(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, String name) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        OfflinePlayer target;
        if (name == null) {
            if (!(sender instanceof Player self)) {
                messages.send(sender, "generic.player-only");
                return 0;
            }
            target = self;
        } else {
            target = Cmd.resolve(name);
            if (target == null) {
                messages.send(sender, "generic.unknown-player", Messages.p("player", name));
                return 0;
            }
        }
        String shown = target.getName() != null ? target.getName() : String.valueOf(name);
        long now = System.currentTimeMillis();
        plugin.exile().tick();
        ExileRecord record = plugin.exile().record(target.getUniqueId());
        if (record != null) {
            String by = record.exiledBy() == null ? "" : " by " + ExileBountyPlugin.nameOf(record.exiledBy());
            messages.send(sender, "exile.status-exiled", Messages.p("player", shown),
                    Messages.p("since", TimeFormat.format(now - record.since())), Messages.p("by", by),
                    Messages.p("remaining", TimeFormat.format(record.remainingSentence())));
        } else {
            long immune = plugin.exile().immuneUntil(target.getUniqueId());
            var suffix = immune > now
                    ? messages.get("exile.status-immune", Messages.p("time", TimeFormat.format(immune - now)))
                    : net.kyori.adventure.text.Component.empty();
            messages.send(sender, "exile.status-free", Messages.p("player", shown), Messages.c("immune", suffix));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int setArrival(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        World exileWorld = plugin.exile().exileWorld();
        if (exileWorld == null) {
            plugin.messages().send(player, "exile.no-world");
            return 0;
        }
        if (!player.getWorld().equals(exileWorld)) {
            plugin.messages().send(player, "exile.arrival-wrong-world", Messages.p("world", exileWorld.getName()));
            return 0;
        }
        plugin.exile().setGlobalArrival(player.getLocation());
        plugin.messages().send(player, "exile.arrival-set");
        return Command.SINGLE_SUCCESS;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        plugin.loadSettings();
        plugin.messages().send(sender, "generic.reloaded");
        for (String warning : plugin.lastWarnings()) {
            plugin.messages().sendRaw(sender, "generic.config-warning", Messages.p("warning", warning));
        }
        return Command.SINGLE_SUCCESS;
    }
}
