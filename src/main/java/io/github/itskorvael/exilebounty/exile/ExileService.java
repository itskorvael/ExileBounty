package io.github.itskorvael.exilebounty.exile;

import io.github.itskorvael.exilebounty.config.Settings;
import io.github.itskorvael.exilebounty.gate.Gate;
import io.github.itskorvael.exilebounty.gate.GateService;
import io.github.itskorvael.exilebounty.storage.Storage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Who is exiled, where they arrive, and who has been released recently.
 *
 * <p>Exile is a persistent flag on the player (not a location), so it
 * survives logouts, deaths and restarts. The Nether is the prison; the only
 * thing that clears the flag is {@link #release} via an exit gate (or staff).
 */
public final class ExileService {

    private static final String ARRIVAL_KEY = "exile.arrival";

    private final Storage storage;
    private final GateService gates;
    private final Supplier<Settings> settings;

    private final Map<UUID, ExileRecord> exiles = new HashMap<>();
    private long lastTick = System.currentTimeMillis();
    private long lastSave = System.currentTimeMillis();
    private boolean unsaved;
    private final Map<UUID, Long> immunity = new HashMap<>();
    /** Where an exile should appear on their next respawn/join (chosen when they were exiled). */
    private final Map<UUID, Location> pendingArrival = new HashMap<>();
    /** Players whose teleport is ours and must not be blocked by the exile guard. */
    private final Set<UUID> ownTeleports = new HashSet<>();

    public ExileService(Storage storage, GateService gates, Supplier<Settings> settings) {
        this.storage = storage;
        this.gates = gates;
        this.settings = settings;
    }

    public void load() {
        exiles.clear();
        immunity.clear();
        long now = System.currentTimeMillis();
        for (ExileRecord record : storage.query("SELECT * FROM exiles", rs -> {
            String by = rs.getString("exiled_by");
            long left = rs.getLong("sentence_left_ms");
            if (rs.wasNull()) {
                // Exiles from before sentences counted online time only: what was left on the clock at the upgrade.
                left = Math.max(0, rs.getLong("release_at") - now);
            }
            return new ExileRecord(UUID.fromString(rs.getString("player")), rs.getLong("since"),
                    by == null ? null : UUID.fromString(by), rs.getString("reason"), left);
        })) {
            exiles.put(record.player(), record);
        }
        lastTick = now;
        lastSave = now;
        unsaved = false;
        for (Map.Entry<UUID, Long> entry : storage.query("SELECT player, until FROM immunity",
                rs -> Map.entry(UUID.fromString(rs.getString(1)), rs.getLong(2))).stream().toList()) {
            if (entry.getValue() > now) {
                immunity.put(entry.getKey(), entry.getValue());
            }
        }
    }

    // ── state ──────────────────────────────────────────────────────────────

    public boolean isExiled(UUID player) {
        return exiles.containsKey(player);
    }

    public @Nullable ExileRecord record(UUID player) {
        return exiles.get(player);
    }

    public Collection<ExileRecord> exiled() {
        return List.copyOf(exiles.values());
    }

    public boolean isImmune(UUID player) {
        Long until = immunity.get(player);
        if (until == null) {
            return false;
        }
        if (until <= System.currentTimeMillis()) {
            immunity.remove(player);
            return false;
        }
        return true;
    }

    public long immuneUntil(UUID player) {
        return isImmune(player) ? immunity.get(player) : 0L;
    }

    // ── exile / release ────────────────────────────────────────────────────

    /** The world exiles are sent to, or null if the server has no Nether. */
    public @Nullable World exileWorld() {
        String configured = settings.get().exile().world();
        if (!configured.isEmpty()) {
            World world = Bukkit.getWorld(configured);
            if (world != null) {
                return world;
            }
        }
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == World.Environment.NETHER) {
                return world;
            }
        }
        return null;
    }

    public boolean isInExileWorld(Player player) {
        World world = exileWorld();
        return world != null && player.getWorld().equals(world);
    }

    /**
     * Marks the player exiled. If they're online and alive they're teleported
     * to the exile world immediately; otherwise (offline, dead, or
     * {@code deferDelivery}) they arrive on their next respawn/join.
     *
     * @return false if they were already exiled or the server has no exile world
     */
    public boolean exile(UUID player, @Nullable UUID by, String reason, boolean deferDelivery) {
        return exile(player, by, reason, deferDelivery, settings.get().exile().minSentenceMillis());
    }

    /** The same, with a sentence of {@code sentenceMillis} of online time before any exit gate will let them out. */
    public boolean exile(UUID player, @Nullable UUID by, String reason, boolean deferDelivery, long sentenceMillis) {
        if (isExiled(player) || exileWorld() == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        ExileRecord record = new ExileRecord(player, now, by, reason, Math.max(0, sentenceMillis));
        exiles.put(player, record);
        immunity.remove(player);
        storage.update("INSERT OR REPLACE INTO exiles(player, since, exiled_by, reason, release_at, sentence_left_ms) VALUES(?, ?, ?, ?, ?, ?)",
                player.toString(), record.since(), by == null ? null : by.toString(), reason, now + record.sentenceLeft(),
                record.sentenceLeft());
        storage.update("DELETE FROM immunity WHERE player = ?", player.toString());
        storage.audit("EXILE", by == null ? "system" : by.toString(), player + " | " + reason);

        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            Location arrival = arrivalNear(online.getLocation());
            if (deferDelivery || online.isDead()) {
                pendingArrival.put(player, arrival);
            } else {
                teleport(online, arrival);
                online.getWorld().playSound(arrival, Sound.BLOCK_PORTAL_TRAVEL, 0.6f, 0.7f);
            }
        }
        return true;
    }

    /** Clears the exile flag and starts the post-release immunity window. */
    public boolean release(UUID player, String via) {
        ExileRecord removed = exiles.remove(player);
        if (removed == null) {
            return false;
        }
        pendingArrival.remove(player);
        long until = System.currentTimeMillis() + settings.get().exile().releaseImmunityMillis();
        storage.update("DELETE FROM exiles WHERE player = ?", player.toString());
        if (until > System.currentTimeMillis()) {
            immunity.put(player, until);
            storage.update("INSERT OR REPLACE INTO immunity(player, until) VALUES(?, ?)", player.toString(), until);
        }
        storage.audit("RELEASE", via, player.toString());
        return true;
    }

    // ── sentences ──────────────────────────────────────────────────────────

    /** The longest gap one tick may count, so a frozen server does not hand out hours of served time. */
    private static final long MAX_TICK_MILLIS = 120_000L;
    private static final long SAVE_EVERY_MILLIS = 60_000L;

    /**
     * Counts the time since the last tick against every exile who is online right now; exiles who are logged off serve nothing.
     * Called every few seconds, and before anything reads a sentence. Progress is written to the database about once a minute, and
     * by {@link #saveSentences} when someone leaves.
     */
    public void tick() {
        long now = System.currentTimeMillis();
        long elapsed = Math.min(Math.max(0, now - lastTick), MAX_TICK_MILLIS);
        lastTick = now;
        if (elapsed > 0) {
            for (Map.Entry<UUID, ExileRecord> entry : exiles.entrySet()) {
                ExileRecord record = entry.getValue();
                if (record.sentenceLeft() > 0 && Bukkit.getPlayer(entry.getKey()) != null) {
                    entry.setValue(record.served(elapsed));
                    unsaved = true;
                }
            }
        }
        if (unsaved && now - lastSave >= SAVE_EVERY_MILLIS) {
            saveSentences();
        }
    }

    /** Writes what everyone has served so far to the database. */
    public void saveSentences() {
        for (ExileRecord record : exiles.values()) {
            storage.update("UPDATE exiles SET sentence_left_ms = ? WHERE player = ?", record.sentenceLeft(), record.player().toString());
        }
        lastSave = System.currentTimeMillis();
        unsaved = false;
    }

    // ── arrival ────────────────────────────────────────────────────────────

    /** The destination used when {@link #arrivalNear} finds no entry gate. */
    public Location globalArrival() {
        World world = exileWorld();
        if (world == null) {
            throw new IllegalStateException("No exile world");
        }
        String stored = storage.getValue(ARRIVAL_KEY).orElse(null);
        if (stored != null) {
            String[] parts = stored.split(";");
            World target = Bukkit.getWorld(parts[0]);
            if (target != null && parts.length == 6) {
                return new Location(target, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
                        Double.parseDouble(parts[3]), Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
            }
        }
        return ArrivalFinder.safeSpot(world, 0, 0);
    }

    public void setGlobalArrival(Location at) {
        storage.setValue(ARRIVAL_KEY, String.join(";", at.getWorld().getName(),
                String.valueOf(at.getX()), String.valueOf(at.getY()), String.valueOf(at.getZ()),
                String.valueOf(at.getYaw()), String.valueOf(at.getPitch())));
    }

    /**
     * Where the nearest linked entry gate to {@code from} puts you (its
     * partner's spawn point), as long as that lands in the exile world;
     * otherwise the global arrival point.
     */
    public Location arrivalNear(@Nullable Location from) {
        World exileWorld = exileWorld();
        for (Gate gate : gates.entryGatesNear(from)) {
            Location target = gates.targetOf(gate);
            if (target != null && target.getWorld().equals(exileWorld)) {
                return target;
            }
        }
        return globalArrival();
    }

    /** Where this exile should appear after a respawn or join. */
    public Location consumeArrival(UUID player, @Nullable Location from) {
        Location chosen = pendingArrival.remove(player);
        return chosen != null ? chosen : arrivalNear(from);
    }

    // ── own teleports ──────────────────────────────────────────────────────

    /** Teleports without tripping the exile teleport guard. */
    public boolean teleport(Player player, Location destination) {
        ownTeleports.add(player.getUniqueId());
        try {
            boolean moved = player.teleport(destination, PlayerTeleportEvent.TeleportCause.PLUGIN);
            if (moved) {
                destination.getWorld().spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.2);
            }
            return moved;
        } finally {
            ownTeleports.remove(player.getUniqueId());
        }
    }

    public boolean isOwnTeleport(UUID player) {
        return ownTeleports.contains(player);
    }
}
