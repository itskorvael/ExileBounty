package io.github.itskorvael.exilebounty.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.menu.ActiveBountiesMenu;
import io.github.itskorvael.exilebounty.menu.BountyHubMenu;
import io.github.itskorvael.exilebounty.menu.Menu;
import io.github.itskorvael.exilebounty.menu.MyBountiesMenu;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

import java.util.function.Function;

/**
 * The bounty menu.
 *
 * <pre>
 *   /bounties            the hub: active bounties, place one, your bounties
 *   /bounties active     straight to the heads of everyone with a price on them
 *   /bounties mine       the bounties you have funded
 * </pre>
 */
public final class BountiesCommand {

    private static final String VIEW = "exilebounty.bounty.view";

    private BountiesCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> build(ExileBountyPlugin plugin) {
        return Commands.literal("bounties").requires(Cmd.perm(VIEW))
                .executes(ctx -> open(ctx, plugin, p -> new BountyHubMenu(plugin, p)))
                .then(Commands.literal("active").executes(ctx -> open(ctx, plugin, p -> new ActiveBountiesMenu(plugin, p, 0))))
                .then(Commands.literal("mine").executes(ctx -> open(ctx, plugin, p -> new MyBountiesMenu(plugin, p, 0))))
                .build();
    }

    private static int open(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, Function<Player, Menu> screen) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        if (plugin.economies().current() == null) {
            plugin.messages().send(player, "generic.no-economy");
            return 0;
        }
        screen.apply(player).open();
        return Command.SINGLE_SUCCESS;
    }
}
