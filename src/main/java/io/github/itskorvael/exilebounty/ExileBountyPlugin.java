package io.github.itskorvael.exilebounty;

import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyService;
import io.github.itskorvael.exilebounty.bounty.Writ;
import io.github.itskorvael.exilebounty.command.BountiesCommand;
import io.github.itskorvael.exilebounty.command.BountyCommand;
import io.github.itskorvael.exilebounty.command.ExileCommand;
import io.github.itskorvael.exilebounty.command.GateCommand;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.config.Settings;
import io.github.itskorvael.exilebounty.economy.Economies;
import io.github.itskorvael.exilebounty.economy.Money;
import io.github.itskorvael.exilebounty.exile.ExileService;
import io.github.itskorvael.exilebounty.gate.GateEffectsTask;
import io.github.itskorvael.exilebounty.gate.GateService;
import io.github.itskorvael.exilebounty.listener.CurrencyRemovalListener;
import io.github.itskorvael.exilebounty.listener.DeathListener;
import io.github.itskorvael.exilebounty.listener.ExileGuardListener;
import io.github.itskorvael.exilebounty.listener.GatePortalListener;
import io.github.itskorvael.exilebounty.listener.GateProtectionListener;
import io.github.itskorvael.exilebounty.listener.SessionListener;
import io.github.itskorvael.exilebounty.listener.WritCraftListener;
import io.github.itskorvael.exilebounty.menu.Menu;
import io.github.itskorvael.exilebounty.menu.MenuListener;
import io.github.itskorvael.exilebounty.storage.Storage;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Bounties, exile into the Nether and the entry/exit gates that guard it.
 *
 * <p>Wiring only: {@link BountyService} owns bounties, {@link ExileService}
 * owns who is exiled and where they arrive, {@link GateService} owns the
 * registered portals. Listeners enforce the rules, commands are the UI.
 */
@NullMarked
public final class ExileBountyPlugin extends JavaPlugin {

    private volatile Settings settings;
    private Messages messages;
    private final io.github.itskorvael.exilebounty.menu.Prompts prompts = new io.github.itskorvael.exilebounty.menu.Prompts(this);
    private @Nullable Storage storage;
    private Economies economies;
    private Writ writ;
    private GateService gates;
    private ExileService exile;
    private BountyService bounties;
    private @Nullable BukkitTask effectsTask;
    private @org.jspecify.annotations.Nullable BukkitTask backupTask;
    private io.github.itskorvael.exilebounty.storage.BackupService backups;
    private @Nullable BukkitTask expiryTask;
    private @Nullable BukkitTask sentenceTask;

    private volatile List<String> lastWarnings = List.of();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "messages.yml").exists()) {
            saveResource("messages.yml", false);
        }
        loadSettings();

        try {
            File databaseFile = new File(getDataFolder(), "exilebounty.db");
            this.storage = new Storage("jdbc:sqlite:" + databaseFile.getAbsolutePath(), getLogger());
            this.storage.initialize();
        } catch (SQLException e) {
            getLogger().severe("Could not open the database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.backups = new io.github.itskorvael.exilebounty.storage.BackupService(new File(getDataFolder(), "backups").toPath(),
                "exilebounty", storage, getLogger());
        this.economies = new Economies(this::settings, getLogger());
        this.writ = new Writ(this, this::settings);
        this.gates = new GateService(storage);
        this.exile = new ExileService(storage, gates, this::settings);
        this.bounties = new BountyService(storage, exile, economies, this::settings);
        gates.load();
        exile.load();
        bounties.load();
        startBackupTask(true);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new DeathListener(this), this);
        pm.registerEvents(new ExileGuardListener(this), this);
        pm.registerEvents(new GatePortalListener(this), this);
        pm.registerEvents(new GateProtectionListener(this), this);
        pm.registerEvents(new SessionListener(this), this);
        pm.registerEvents(new WritCraftListener(this), this);
        pm.registerEvents(new MenuListener(), this);
        pm.registerEvents(prompts, this);
        if (pm.isPluginEnabled("GeoEconomy")) {
            try {
                pm.registerEvents(new CurrencyRemovalListener(this), this);
            } catch (LinkageError e) {
                getLogger().warning("GeoEconomy is installed but too old to tell us when a currency is removed: " + e);
            }
        }
        writ.registerRecipe();

        this.effectsTask = new GateEffectsTask(this).start();
        // Every 5 minutes: refund bounties past their expiry.
        this.expiryTask = getServer().getScheduler().runTaskTimer(this, this::expireBounties, 6000L, 6000L);
        this.sentenceTask = getServer().getScheduler().runTaskTimer(this, exile::tick, 100L, 100L);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(BountyCommand.build(this), "Place and collect bounties");
            event.registrar().register(BountiesCommand.build(this), "Browse bounties in a menu", List.of("bountymenu"));
            event.registrar().register(ExileCommand.build(this), "Exile and release players");
            event.registrar().register(GateCommand.build(this), "Manage exile entry/exit gates", List.of("gate"));
        });

        getLogger().info(() -> "ExileBounty v" + getPluginMeta().getVersion() + " enabled — "
                + bounties.active().size() + " bounty(ies), " + exile.exiled().size() + " exile(s), "
                + gates.all().size() + " gate(s).");
    }

    @Override
    public void onDisable() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                online.closeInventory();
            }
        }
        if (writ != null) {
            writ.unregisterRecipe();
        }
        if (backupTask != null) {
            backupTask.cancel();
            backupTask = null;
        }
        if (effectsTask != null) {
            effectsTask.cancel();
            effectsTask = null;
        }
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
        if (sentenceTask != null) {
            sentenceTask.cancel();
            sentenceTask = null;
        }
        if (exile != null && storage != null) {
            exile.tick();
            exile.saveSentences();
        }
        if (storage != null) {
            storage.close();
            storage = null;
        }
    }

    // ── backups ────────────────────────────────────────────────────────────

    /** Makes a backup of the database now; the future completes with its path. */
    public java.util.concurrent.CompletableFuture<java.nio.file.Path> backupNow(String label) {
        return backups.backup(label).thenApply(path -> {
            backups.prune(settings.backups().keep());
            return path;
        });
    }

    /** One backup when the server starts (if asked), then one every interval-hours. */
    private void startBackupTask(boolean atStart) {
        if (backupTask != null) {
            backupTask.cancel();
            backupTask = null;
        }
        if (!settings.backups().enabled()) {
            return;
        }
        if (atStart) {
            backupNow("start").exceptionally(e -> {
                getLogger().warning("Could not make the start-up backup: " + e.getMessage());
                return null;
            });
        }
        long period = 72_000L * settings.backups().intervalHours();
        this.backupTask = getServer().getScheduler().runTaskTimer(this, () -> backupNow("").exceptionally(e -> {
            getLogger().warning("Could not make a backup: " + e.getMessage());
            return null;
        }), period, period);
    }

    // ── configuration ──────────────────────────────────────────────────────

    /** (Re)reads config.yml and messages.yml. Safe to call while running. */
    public void loadSettings() {
        reloadConfig();
        List<String> warnings = new ArrayList<>();
        this.settings = Settings.load(getConfig(), warnings);
        this.lastWarnings = List.copyOf(warnings);
        warnings.forEach(w -> getLogger().warning(w));

        File file = new File(getDataFolder(), "messages.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try (var in = getResource("messages.yml")) {
            if (in != null) {
                yaml.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (java.io.IOException e) {
            getLogger().warning("Could not read packaged messages.yml: " + e.getMessage());
        }
        this.messages = new Messages(yaml);
        if (economies != null) {
            economies.reset();
        }
        if (storage != null) {
            startBackupTask(false);
        }
        if (writ != null) {
            writ.registerRecipe(); // picks up recipe edits on /exile reload
        }
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public io.github.itskorvael.exilebounty.menu.Prompts prompts() {
        return prompts;
    }

    public List<String> lastWarnings() {
        return lastWarnings;
    }

    // ── services ───────────────────────────────────────────────────────────

    public Economies economies() {
        return economies;
    }

    public Writ writ() {
        return writ;
    }

    public GateService gates() {
        return gates;
    }

    public ExileService exile() {
        return exile;
    }

    public BountyService bounties() {
        return bounties;
    }

    /** {@code 12.50 GLD}: an amount of one currency, written the way that economy writes it. */
    public String format(String currency, double amount) {
        Money money = economies.current();
        return money == null ? String.valueOf(amount) : money.format(currency, amount);
    }

    /**
     * The currency a player means when they don't name one: the economy's only currency; else
     * {@code bounty.default-currency}; else the one currency they hold, if it's just one. Null if it's ambiguous.
     */
    public @Nullable String defaultCurrency(Player player) {
        Money money = economies.current();
        if (money == null) {
            return null;
        }
        if (money.onlyCurrency() != null) {
            return money.onlyCurrency();
        }
        String configured = settings.bounty().defaultCurrency();
        if (!configured.isEmpty()) {
            var resolved = money.resolve(configured);
            if (resolved.isPresent()) {
                return resolved.get();
            }
        }
        var held = money.held(player);
        return held.size() == 1 ? held.get(0) : null;
    }

    /** The currency exit portal tolls are charged in, or null if none can be worked out. */
    public @Nullable String tollCurrency() {
        Money money = economies.current();
        if (money == null) {
            return null;
        }
        if (money.onlyCurrency() != null) {
            return money.onlyCurrency();
        }
        String configured = settings.gates().exitTollCurrency();
        return configured.isEmpty() ? null : money.resolve(configured).orElse(null);
    }

    /** A player's name even if they're offline (falls back to a short UUID). */
    public static String nameOf(java.util.UUID id) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(id);
        String name = player.getName();
        return name != null ? name : id.toString().substring(0, 8);
    }

    // ── scheduled work ─────────────────────────────────────────────────────

    private void expireBounties() {
        for (Bounty bounty : bounties.expireDue()) {
            String target = nameOf(bounty.target());
            bounty.contributions().forEach((funder, amount) -> {
                Player online = Bukkit.getPlayer(funder);
                if (online != null) {
                    messages.send(online, "bounty.expired", Messages.p("player", target),
                            Messages.p("amount", format(bounty.currency(), amount)));
                }
            });
        }
    }
}
