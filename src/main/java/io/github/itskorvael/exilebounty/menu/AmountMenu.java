package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyMode;
import io.github.itskorvael.exilebounty.bounty.BountyService;
import io.github.itskorvael.exilebounty.command.PlacementReport;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * Choose how much to put on a bounty. Each button spends a percentage of what you hold of the currency, fee included, and
 * shows exactly what it would cost. For a brand-new bounty you can also pick its mode (the first funder decides).
 */
public final class AmountMenu extends Menu {

    private static final int[] SLOTS = {10, 11, 12};
    private static final int ALL_SLOT = 13;
    private static final int TYPE_SLOT = 14;
    private static final int SENTENCE_SLOT = 20;
    private static final long[] SENTENCE_STEPS = {3_600_000L, 7_200_000L, 21_600_000L, 43_200_000L, 86_400_000L,
            172_800_000L, 259_200_000L, 604_800_000L};

    private final UUID target;
    private final String currency;
    private BountyMode mode;
    private boolean anonymous;
    private long sentence; // 0 = the server's minimum

    public AmountMenu(ExileBountyPlugin plugin, Player viewer, UUID target, String currency) {
        super(plugin, viewer, 3, plugin.messages().get("menu.amount-title", Messages.p("player", ExileBountyPlugin.nameOf(target)),
                Messages.p("currency", plugin.economies().current() == null ? currency : plugin.economies().current().displayName(currency))));
        this.target = target;
        this.currency = currency;
        this.mode = plugin.settings().bounty().defaultMode();
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        var money = plugin.economies().current();
        if (money == null) {
            set(13, Icons.item(Material.BARRIER, messages.get("generic.no-economy")));
            return;
        }
        var rules = plugin.settings().bounty();
        Bounty existing = plugin.bounties().activeFor(target, currency).orElse(null);
        double held = money.balance(viewer, currency);

        set(4, Icons.head(Bukkit.getOfflinePlayer(target), messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(target)),
                        Messages.c("flags", Lines.flags(plugin, target))),
                messages.getList(existing == null ? "menu.amount-new-lore" : "menu.amount-existing-lore",
                        Messages.p("held", plugin.format(currency, held)),
                        Messages.p("pool", existing == null ? "-" : plugin.format(currency, existing.total())))));

        List<Integer> percents = plugin.settings().menu().amountPercents();
        for (int i = 0; i < percents.size(); i++) {
            button(SLOTS[i], percents.get(i), messages.get("menu.amount-name", Messages.p("percent", percents.get(i))), held, money);
        }
        button(ALL_SLOT, 100, messages.get("menu.amount-all-name"), held, money);
        set(TYPE_SLOT, Icons.item(Material.NAME_TAG, messages.get("menu.amount-type-name"),
                messages.getList("menu.amount-type-lore", Messages.p("min", plugin.format(currency, rules.minAmount())),
                        Messages.p("max", plugin.format(currency, rules.maxAmount())))), click -> typeAmount());

        if (existing == null) {
            set(16, Icons.item(Lines.modeIcon(mode), messages.get("menu.amount-mode-name", Messages.p("mode", Lines.modeName(mode))),
                    List.of(messages.get("menu.mode-" + Lines.modeName(mode)), Component.empty(), messages.get("menu.amount-mode-click"))), click -> {
                BountyMode[] modes = BountyMode.values();
                mode = modes[(mode.ordinal() + 1) % modes.length];
                refresh();
            });
        } else {
            set(16, Icons.item(Lines.modeIcon(existing.mode()), messages.get("menu.amount-mode-name", Messages.p("mode", Lines.modeName(existing.mode()))),
                    List.of(messages.get("menu.mode-" + Lines.modeName(existing.mode())), Component.empty(), messages.get("menu.amount-mode-fixed"))));
        }
        if (rules.anonymousEnabled()) {
            set(15, Icons.item(anonymous ? Material.LIME_DYE : Material.GRAY_DYE,
                    messages.get("menu.amount-anon-name", Messages.p("state", anonymous ? "on" : "off")),
                    messages.getList("menu.amount-anon-lore", Messages.p("extra", String.format(java.util.Locale.ROOT, "%.0f%%", rules.anonymousExtraFeePercent())))),
                    click -> {
                anonymous = !anonymous;
                refresh();
            });
        }
        BountyMode shownMode = existing != null ? existing.mode() : mode;
        if (shownMode.allowsExile()) {
            long minSentence = plugin.bounties().minSentenceMillis();
            if (existing == null) {
                long shown = Math.max(sentence, minSentence);
                set(SENTENCE_SLOT, Icons.item(Material.CLOCK, messages.get("menu.amount-sentence-name",
                                Messages.p("sentence", TimeFormat.format(shown))),
                        messages.getList("menu.amount-sentence-lore", Messages.p("min", TimeFormat.format(minSentence)),
                                Messages.p("perhour", percentText(plugin.settings().bounty().sentenceFeePercentPerHour())),
                                Messages.p("max", TimeFormat.format(plugin.bounties().maxSentenceMillis())))), click -> {
                    if (click.isRightClick()) {
                        typeSentence();
                    } else {
                        sentence = nextSentence(shown);
                        refresh();
                    }
                });
            } else {
                set(SENTENCE_SLOT, Icons.item(Material.CLOCK, messages.get("menu.amount-sentence-name",
                                Messages.p("sentence", TimeFormat.format(Math.max(existing.sentenceMillis(), minSentence)))),
                        List.of(messages.get("menu.amount-sentence-fixed"))));
            }
        }
        set(22, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> {
            if (existing != null) {
                new TargetMenu(plugin, viewer, target).open();
            } else {
                new BountyHubMenu(plugin, viewer).open();
            }
        });
    }

    private void button(int slot, int percent, Component name, double held, io.github.itskorvael.exilebounty.economy.Money money) {
        Messages messages = plugin.messages();
        var rules = plugin.settings().bounty();
        Bounty current = plugin.bounties().activeFor(target, currency).orElse(null);
        double feePercent = current != null ? plugin.bounties().feePercentFor(current.mode(), current.sentenceMillis(), anonymous)
                : plugin.bounties().feePercentFor(mode, sentence, anonymous);
        double amount = Lines.amountFor(held, percent, feePercent, rules.maxAmount(), a -> money.roundDown(currency, a));
        double fee = money.roundUp(currency, amount * feePercent / 100.0);
        if (amount < rules.minAmount()) {
            set(slot, Icons.item(Material.RED_STAINED_GLASS_PANE, name, List.of(messages.get("menu.amount-too-small",
                    Messages.p("min", plugin.format(currency, rules.minAmount()))))), click -> place(amount));
            return;
        }
        set(slot, Icons.item(Material.LIME_STAINED_GLASS_PANE, name, messages.getList("menu.amount-lore",
                Messages.p("amount", plugin.format(currency, amount)), Messages.p("fee", plugin.format(currency, fee)),
                Messages.p("cost", plugin.format(currency, amount + fee)))), click -> place(amount));
    }

    /** Closes the screen, asks for an amount in chat, then puts that much (fee on top) on the bounty, like the buttons do. */
    private void typeAmount() {
        var messages = plugin.messages();
        messages.send(viewer, "menu.type-prompt", Messages.p("min", plugin.format(currency, plugin.settings().bounty().minAmount())),
                Messages.p("max", plugin.format(currency, plugin.settings().bounty().maxAmount())));
        Runnable back = () -> new AmountMenu(plugin, viewer, target, currency).withChoices(mode, anonymous, sentence).open();
        plugin.prompts().ask(viewer, typed -> {
            var money = plugin.economies().current();
            double amount = Prompts.amount(typed);
            if (money == null || amount <= 0) {
                messages.send(viewer, "menu.type-bad", Messages.p("typed", typed));
                back.run();
                return;
            }
            AmountMenu fresh = new AmountMenu(plugin, viewer, target, currency).withChoices(mode, anonymous, sentence);
            fresh.place(money.roundDown(currency, Math.min(amount, plugin.settings().bounty().maxAmount())));
        }, back);
    }

    /** Keeps the mode and the anonymous switch the player had chosen when this screen is rebuilt after typing. */
    private AmountMenu withChoices(BountyMode chosenMode, boolean chosenAnonymous, long chosenSentence) {
        this.mode = chosenMode;
        this.anonymous = chosenAnonymous;
        this.sentence = chosenSentence;
        return this;
    }

    private static String percentText(double percent) {
        return percent == Math.floor(percent) ? String.valueOf((long) percent) : String.format(java.util.Locale.ROOT, "%.1f", percent);
    }

    /** The next length in the list (minimum, 1h, 2h, 6h, 12h, 1d ... up to the maximum), starting over after the maximum. */
    private long nextSentence(long current) {
        long min = plugin.bounties().minSentenceMillis();
        long max = plugin.bounties().maxSentenceMillis();
        List<Long> steps = new java.util.ArrayList<>();
        steps.add(min);
        for (long step : SENTENCE_STEPS) {
            if (step > min && step < max) {
                steps.add(step);
            }
        }
        if (max > min) {
            steps.add(max);
        }
        for (long step : steps) {
            if (step > current) {
                return step;
            }
        }
        return min;
    }

    /** Closes the screen and asks for a length of time in chat, such as 90m, 6h or 1h30m. */
    private void typeSentence() {
        var messages = plugin.messages();
        messages.send(viewer, "menu.type-sentence-prompt", Messages.p("min", TimeFormat.format(plugin.bounties().minSentenceMillis())),
                Messages.p("max", TimeFormat.format(plugin.bounties().maxSentenceMillis())));
        Runnable back = () -> new AmountMenu(plugin, viewer, target, currency).withChoices(mode, anonymous, sentence).open();
        plugin.prompts().ask(viewer, typed -> {
            long millis = TimeFormat.parse(typed, true);
            if (millis <= 0) {
                messages.send(viewer, "menu.type-sentence-bad", Messages.p("typed", typed));
                back.run();
                return;
            }
            if (millis < plugin.bounties().minSentenceMillis() || millis > plugin.bounties().maxSentenceMillis()) {
                messages.send(viewer, "bounty.bad-sentence", Messages.p("min", TimeFormat.format(plugin.bounties().minSentenceMillis())),
                        Messages.p("max", TimeFormat.format(plugin.bounties().maxSentenceMillis())));
                back.run();
                return;
            }
            new AmountMenu(plugin, viewer, target, currency).withChoices(mode, anonymous, millis).open();
        }, back);
    }

    private void place(double amount) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(target);
        BountyService.Placement result = plugin.bounties().place(viewer, offline, amount, currency, mode, anonymous, sentence);
        String name = offline.getName() != null ? offline.getName() : ExileBountyPlugin.nameOf(target);
        if (PlacementReport.send(plugin, viewer, name, result, currency, anonymous)) {
            new TargetMenu(plugin, viewer, target).open();
        } else if (viewer.getOpenInventory().getTopInventory() == getInventory()) {
            refresh();
        } else {
            open(); // typed in chat: the screen was closed, so bring it back
        }
    }
}
