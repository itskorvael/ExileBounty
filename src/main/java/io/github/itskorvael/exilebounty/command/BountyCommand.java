package io.github.itskorvael.exilebounty.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyMode;
import io.github.itskorvael.exilebounty.bounty.BountyService;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * <pre>
 *   /bounty place &lt;player&gt; &lt;amount&gt; [currency] [kill|capture|either]
 *   /bounty list [page]
 *   /bounty check &lt;player&gt;
 *   /bounty cancel &lt;id&gt;
 *   /bounty writ give &lt;player&gt; [n]   (admin) hand out Writs of Exile; players craft their own
 *   /bounty claim                     collect money that arrived while you were offline
 *   /bounty void &lt;id&gt;                 (admin) refund everyone and close a bounty
 * </pre>
 */
public final class BountyCommand {

    private static final String PLACE = "exilebounty.bounty.place";
    private static final String VIEW = "exilebounty.bounty.view";
    private static final String ADMIN = "exilebounty.bounty.admin";
    private static final int PAGE_SIZE = 8;

    private BountyCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> build(ExileBountyPlugin plugin) {
        return Commands.literal("bounty")
                .then(Commands.literal("place").requires(Cmd.perm(PLACE))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(Cmd::suggestPlayers)
                                .then(placeTail(plugin))))
                .then(Commands.literal("list").requires(Cmd.perm(VIEW))
                        .executes(ctx -> list(ctx, plugin, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx, plugin, IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("check").requires(Cmd.perm(VIEW))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(Cmd::suggestPlayers)
                                .executes(ctx -> check(ctx, plugin))))
                .then(Commands.literal("cancel").requires(Cmd.perm(PLACE))
                        .then(Commands.argument("id", LongArgumentType.longArg(1))
                                .executes(ctx -> cancel(ctx, plugin))))
                .then(Commands.literal("writ").requires(Cmd.perm(ADMIN))
                        .then(Commands.literal("give")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(Cmd::suggestPlayers)
                                        .executes(ctx -> giveWrit(ctx, plugin, 1))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                                .executes(ctx -> giveWrit(ctx, plugin,
                                                        IntegerArgumentType.getInteger(ctx, "amount")))))))
                .then(Commands.literal("claim").requires(Cmd.perm(VIEW))
                        .executes(ctx -> claimCredits(ctx, plugin)))
                .then(Commands.literal("log").requires(Cmd.perm(ADMIN))
                        .executes(ctx -> showLog(ctx, plugin, null, 1))
                        .then(Commands.argument("player", StringArgumentType.word()).suggests(Cmd::suggestPlayers)
                                .executes(ctx -> showLog(ctx, plugin, StringArgumentType.getString(ctx, "player"), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> showLog(ctx, plugin, StringArgumentType.getString(ctx, "player"),
                                                IntegerArgumentType.getInteger(ctx, "page"))))))
                .then(Commands.literal("funders").requires(Cmd.perm(ADMIN))
                        .then(Commands.argument("id", LongArgumentType.longArg(1))
                                .executes(ctx -> funders(ctx, plugin))))
                .then(Commands.literal("void").requires(Cmd.perm(ADMIN))
                        .then(Commands.argument("id", LongArgumentType.longArg(1))
                                .executes(ctx -> voidBounty(ctx, plugin))))
                .build();
    }

    // ── place ──────────────────────────────────────────────────────────────

    /**
     * {@code <amount> [currency] [mode] [sentence <time>] [anonymous]}. The currency and the mode are plain words; {@code sentence}
     * and {@code anonymous} are keywords that may follow the amount, the currency or the mode, in either order.
     */
    static com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> placeTail(ExileBountyPlugin plugin) {
        var mode = Commands.argument("mode", StringArgumentType.word())
                .suggests((ctx, b) -> Cmd.suggestEach(b, List.of("kill", "capture", "either")))
                .executes(ctx -> place(ctx, plugin));
        keywords(mode, plugin, false, false);
        var third = Commands.argument("third", StringArgumentType.word())
                .suggests((ctx, b) -> Cmd.suggestEach(b, currencyAndModeNames(plugin)))
                .executes(ctx -> place(ctx, plugin))
                .then(mode);
        keywords(third, plugin, false, false);
        var amount = Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                .executes(ctx -> place(ctx, plugin))
                .then(third);
        keywords(amount, plugin, false, false);
        return amount;
    }

    /** Adds the {@code anonymous} and {@code sentence <time>} keywords (whichever are not used yet) under {@code parent}. */
    private static void keywords(com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> parent, ExileBountyPlugin plugin,
                                 boolean anonymousUsed, boolean sentenceUsed) {
        if (!anonymousUsed) {
            var anonymous = Commands.literal("anonymous").executes(ctx -> place(ctx, plugin));
            keywords(anonymous, plugin, true, sentenceUsed);
            parent.then(anonymous);
        }
        if (!sentenceUsed) {
            var time = Commands.argument("time", StringArgumentType.word())
                    .suggests((ctx, b) -> Cmd.suggestEach(b, sentenceSuggestions(plugin)))
                    .executes(ctx -> place(ctx, plugin));
            keywords(time, plugin, anonymousUsed, true);
            parent.then(Commands.literal("sentence").then(time));
        }
    }

    /** Lengths worth suggesting: the usual ones between the shortest and the longest allowed sentence, and the longest itself. */
    private static List<String> sentenceSuggestions(ExileBountyPlugin plugin) {
        long min = plugin.bounties().minSentenceMillis();
        long max = plugin.bounties().maxSentenceMillis();
        java.util.LinkedHashSet<String> options = new java.util.LinkedHashSet<>();
        for (long candidate : new long[]{min, 1_800_000L, 3_600_000L, 7_200_000L, 10_800_000L, 21_600_000L, 43_200_000L, 86_400_000L, max}) {
            if (candidate >= min && candidate <= max) {
                options.add(TimeFormat.format(candidate).replace(" ", ""));
            }
        }
        return List.copyOf(options);
    }

    private static @org.jspecify.annotations.Nullable String optionalArgument(CommandContext<CommandSourceStack> ctx, String name) {
        try {
            return StringArgumentType.getString(ctx, name);
        } catch (IllegalArgumentException notGiven) {
            return null;
        }
    }

    private static List<String> currencyAndModeNames(ExileBountyPlugin plugin) {
        List<String> names = new java.util.ArrayList<>(List.of("kill", "capture", "either"));
        var money = plugin.economies().current();
        if (money != null) {
            money.currencies().forEach(c -> names.add(c.name()));
        }
        return names;
    }

    /**
     * {@code third} is a currency or, if it isn't one, the mode; {@code modeName} is the mode when a currency was given.
     * Leave the currency out and the economy's only currency / the default / the one you hold is used.
     */
    private static int place(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        // "anonymous" is a keyword; "anon" is still accepted in the currency or mode slot, as it always was.
        boolean anonymous = ctx.getNodes().stream().anyMatch(parsed -> parsed.getNode().getName().equals("anonymous"));
        List<String> words = new java.util.ArrayList<>();
        for (String wordName : new String[]{"third", "mode"}) {
            String word = optionalArgument(ctx, wordName);
            if (word == null) {
                continue;
            }
            if (word.equalsIgnoreCase("anon")) {
                anonymous = true;
            } else {
                words.add(word);
            }
        }
        String third = words.size() > 0 ? words.get(0) : null;
        String modeName = words.size() > 1 ? words.get(1) : null;
        long sentence = 0;
        String time = optionalArgument(ctx, "time");
        if (time != null) {
            sentence = TimeFormat.parse(time, true);
            if (sentence <= 0) {
                plugin.messages().send(ctx.getSource().getSender(), "bounty.invalid-sentence", Messages.p("typed", time));
                return 0;
            }
        }
        Messages messages = plugin.messages();
        Player placer = Cmd.player(ctx);
        if (placer == null) {
            messages.send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        var money = plugin.economies().current();
        if (money == null) {
            messages.send(placer, "generic.no-economy");
            return 0;
        }
        String targetName = StringArgumentType.getString(ctx, "player");
        OfflinePlayer target = Cmd.resolve(targetName);
        if (target == null) {
            messages.send(placer, "generic.unknown-player", Messages.p("player", targetName));
            return 0;
        }

        String currency = null;
        String modeText = modeName;
        if (third != null) {
            currency = money.resolve(third).orElse(null);
            if (currency == null) {
                if (modeName == null && BountyMode.parse(third).isPresent()) {
                    modeText = third; // "/bounty place Bob 50 capture": the third word was the mode
                } else {
                    messages.send(placer, "generic.unknown-currency", Messages.p("currency", third));
                    return 0;
                }
            }
        }
        if (currency == null) {
            currency = plugin.defaultCurrency(placer);
            if (currency == null) {
                messages.send(placer, "bounty.which-currency");
                return 0;
            }
        }
        BountyMode mode = null;
        if (modeText != null) {
            mode = BountyMode.parse(modeText).orElse(null);
            if (mode == null) {
                messages.send(placer, "bounty.invalid-mode");
                return 0;
            }
        }

        double requested = DoubleArgumentType.getDouble(ctx, "amount");
        BountyService.Placement result = plugin.bounties().place(placer, target, requested, currency, mode, anonymous, sentence);
        String name = target.getName() != null ? target.getName() : targetName;
        return PlacementReport.send(plugin, placer, name, result, currency, anonymous) ? Command.SINGLE_SUCCESS : 0;
    }

    // ── list / check ───────────────────────────────────────────────────────

    private static int list(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, int page) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        List<Bounty> ranked = plugin.bounties().ranked();
        if (ranked.isEmpty()) {
            messages.send(sender, "bounty.none");
            return Command.SINGLE_SUCCESS;
        }
        int pages = (ranked.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int shown = Math.min(page, pages);
        messages.send(sender, "bounty.list-header", Messages.p("page", shown), Messages.p("pages", pages));
        for (Bounty bounty : ranked.subList((shown - 1) * PAGE_SIZE, Math.min(ranked.size(), shown * PAGE_SIZE))) {
            messages.sendRaw(sender, "bounty.list-line", Messages.p("id", bounty.id()),
                    Messages.p("player", ExileBountyPlugin.nameOf(bounty.target())),
                    Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                    Messages.p("mode", bounty.mode().name().toLowerCase(Locale.ROOT)),
                    Messages.c("flags", flags(plugin, bounty.target())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int check(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        String name = StringArgumentType.getString(ctx, "player");
        OfflinePlayer target = Cmd.resolve(name);
        if (target == null) {
            messages.send(sender, "generic.unknown-player", Messages.p("player", name));
            return 0;
        }
        var found = plugin.bounties().activeFor(target.getUniqueId());
        if (found.isEmpty()) {
            messages.send(sender, "bounty.check-none", Messages.p("player", name));
            return Command.SINGLE_SUCCESS;
        }
        messages.send(sender, "bounty.check-header", Messages.p("player", name), Messages.c("flags", flags(plugin, target.getUniqueId())));
        for (Bounty bounty : found) {
            messages.sendRaw(sender, "bounty.check-line", Messages.p("id", bounty.id()),
                    Messages.p("mode", bounty.mode().name().toLowerCase(Locale.ROOT)),
                    Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                    Messages.p("contributors", bounty.contributions().size()),
                    Messages.p("expires", TimeFormat.format(bounty.expiresAt() - System.currentTimeMillis())));
            if (bounty.mode().allowsExile()) {
                messages.sendRaw(sender, "bounty.check-sentence", Messages.p("id", bounty.id()),
                        Messages.p("sentence", TimeFormat.format(Math.max(bounty.sentenceMillis(), plugin.bounties().minSentenceMillis()))));
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Component flags(ExileBountyPlugin plugin, UUID target) {
        Messages messages = plugin.messages();
        Component out = Component.empty();
        if (plugin.exile().isExiled(target)) {
            out = out.append(messages.get("bounty.flag-exiled"));
        } else if (plugin.exile().isImmune(target)) {
            out = out.append(messages.get("bounty.flag-immune"));
        }
        return out;
    }

    // ── cancel / credits / void ────────────────────────────────────────────

    private static int cancel(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        long id = LongArgumentType.getLong(ctx, "id");
        Bounty bounty = plugin.bounties().byId(id).orElse(null);
        BountyService.Cancellation result = plugin.bounties().cancel(player, id);
        if (!result.cancelled() || bounty == null) {
            plugin.messages().send(player, "bounty.cancel-none", Messages.p("id", id));
            return 0;
        }
        plugin.messages().send(player, "bounty.cancel-ok", Messages.p("id", id),
                Messages.p("refund", plugin.format(bounty.currency(), result.refund())),
                Messages.p("penalty", plugin.format(bounty.currency(), result.penalty())));
        return Command.SINGLE_SUCCESS;
    }

    private static int claimCredits(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        var delivered = plugin.bounties().deliverCredits(player);
        if (delivered.isEmpty()) {
            plugin.messages().send(player, "bounty.credits-none");
            return 0;
        }
        delivered.forEach((currency, amount) -> plugin.messages().send(player, "bounty.credits-delivered",
                Messages.p("amount", plugin.format(currency, amount))));
        return Command.SINGLE_SUCCESS;
    }

    private static int voidBounty(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        long id = LongArgumentType.getLong(ctx, "id");
        Bounty bounty = plugin.bounties().byId(id).orElse(null);
        if (bounty == null || !plugin.bounties().voidBounty(id, sender.getName())) {
            plugin.messages().send(sender, "bounty.void-none", Messages.p("id", id));
            return 0;
        }
        plugin.messages().send(sender, "bounty.void-ok", Messages.p("id", id));
        String target = ExileBountyPlugin.nameOf(bounty.target());
        bounty.contributions().forEach((funder, amount) -> {
            Player online = Bukkit.getPlayer(funder);
            if (online != null) {
                plugin.messages().send(online, "bounty.voided", Messages.p("id", id),
                        Messages.p("player", target), Messages.p("amount", plugin.format(bounty.currency(), amount)));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    // ── staff: who is behind a bounty, and what was claimed ────────────────

    private static int funders(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        long id = LongArgumentType.getLong(ctx, "id");
        Bounty bounty = plugin.bounties().byId(id).orElse(null);
        if (bounty == null) {
            plugin.messages().send(sender, "bounty.void-none", Messages.p("id", id));
            return 0;
        }
        plugin.messages().send(sender, "bounty.funders-header", Messages.p("id", id), Messages.p("player", ExileBountyPlugin.nameOf(bounty.target())));
        bounty.contributions().forEach((funder, amount) -> plugin.messages().sendRaw(sender, "bounty.funders-line",
                Messages.p("player", ExileBountyPlugin.nameOf(funder)), Messages.p("amount", plugin.format(bounty.currency(), amount)),
                Messages.p("hidden", bounty.isAnonymous(funder) ? " (anonymous)" : "")));
        return Command.SINGLE_SUCCESS;
    }

    private static int showLog(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, String playerName, int page) {
        CommandSender sender = ctx.getSource().getSender();
        Messages messages = plugin.messages();
        OfflinePlayer who = null;
        if (playerName != null) {
            who = Cmd.resolve(playerName);
            if (who == null) {
                messages.send(sender, "generic.unknown-player", Messages.p("player", playerName));
                return 0;
            }
        }
        var uuid = who == null ? null : who.getUniqueId();
        int total = plugin.bounties().log().count(uuid);
        if (total == 0) {
            messages.send(sender, "bounty.log-none");
            return Command.SINGLE_SUCCESS;
        }
        int pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        int shown = Math.min(page, pages);
        messages.send(sender, "bounty.log-header", Messages.p("page", shown), Messages.p("pages", pages));
        long now = System.currentTimeMillis();
        for (var entry : plugin.bounties().log().recent(uuid, PAGE_SIZE, (shown - 1) * PAGE_SIZE)) {
            messages.sendRaw(sender, entry.outcome().equals("PAID") ? "bounty.log-paid" : "bounty.log-denied",
                    Messages.p("age", TimeFormat.format(now - entry.ts())), Messages.p("hunter", ExileBountyPlugin.nameOf(entry.hunter())),
                    Messages.p("target", ExileBountyPlugin.nameOf(entry.target())), Messages.p("id", entry.bountyId()),
                    Messages.p("detail", entry.detail().toLowerCase(Locale.ROOT).replace('_', ' ')));
        }
        return Command.SINGLE_SUCCESS;
    }

    // ── writ ───────────────────────────────────────────────────────────────

    private static int giveWrit(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, int amount) {
        CommandSender sender = ctx.getSource().getSender();
        String name = StringArgumentType.getString(ctx, "player");
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            plugin.messages().send(sender, "generic.unknown-player", Messages.p("player", name));
            return 0;
        }
        giveItem(target, plugin, amount);
        plugin.messages().send(target, "bounty.writ-received");
        plugin.messages().send(sender, "bounty.writ-given", Messages.p("amount", amount),
                Messages.p("player", target.getName()));
        return Command.SINGLE_SUCCESS;
    }

    private static void giveItem(Player player, ExileBountyPlugin plugin, int amount) {
        var leftover = player.getInventory().addItem(plugin.writ().create(amount));
        leftover.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
    }
}
