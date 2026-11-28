package io.github.itskorvael.exilebounty.gate;

import io.github.itskorvael.exilebounty.storage.Storage;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Registry of gates, kept in memory and mirrored to the {@code gates} table.
 * Links are always two-way: if A leads to B then B leads back to A.
 */
public final class GateService {

    private final Storage storage;
    private final Map<String, Gate> gates = new LinkedHashMap<>();

    public GateService(Storage storage) {
        this.storage = storage;
    }

    public void load() {
        gates.clear();
        for (Gate gate : storage.query("SELECT * FROM gates", rs -> new Gate(
                rs.getString("name"), GateType.valueOf(rs.getString("type")), rs.getString("world"),
                rs.getInt("min_x"), rs.getInt("min_y"), rs.getInt("min_z"),
                rs.getInt("max_x"), rs.getInt("max_y"), rs.getInt("max_z"),
                Axis.valueOf(rs.getString("axis")), rs.getString("dest_world"),
                rs.getDouble("dest_x"), rs.getDouble("dest_y"), rs.getDouble("dest_z"),
                rs.getFloat("dest_yaw"), rs.getFloat("dest_pitch"), rs.getString("link")))) {
            gates.put(key(gate.name()), gate);
        }
    }

    public Collection<Gate> all() {
        return List.copyOf(gates.values());
    }

    public Optional<Gate> get(String name) {
        return Optional.ofNullable(gates.get(key(name)));
    }

    public boolean exists(String name) {
        return gates.containsKey(key(name));
    }

    /** Registers (or replaces) a gate and persists it. */
    public void save(Gate gate) {
        gates.put(key(gate.name()), gate);
        storage.update("""
                        INSERT OR REPLACE INTO gates(name, type, world, min_x, min_y, min_z, max_x, max_y, max_z, axis,
                            dest_world, dest_x, dest_y, dest_z, dest_yaw, dest_pitch, link)
                        VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                gate.name(), gate.type().name(), gate.world(),
                gate.minX(), gate.minY(), gate.minZ(), gate.maxX(), gate.maxY(), gate.maxZ(), gate.axis().name(),
                gate.spawnWorld(), gate.spawnX(), gate.spawnY(), gate.spawnZ(), gate.spawnYaw(), gate.spawnPitch(),
                gate.link());
    }

    /** Removes a gate, and unlinks whatever it was linked to. */
    public boolean remove(String name) {
        Gate removed = gates.get(key(name));
        if (removed == null) {
            return false;
        }
        unlink(removed.name());
        gates.remove(key(name));
        storage.update("DELETE FROM gates WHERE name = ?", removed.name());
        return true;
    }

    // ── links ──────────────────────────────────────────────────────────────

    /**
     * Links two gates to each other. Any previous partner of either gate is
     * unlinked first, so every gate has at most one partner.
     *
     * @return false if either gate doesn't exist or both names are the same gate
     */
    public boolean link(String a, String b) {
        Gate first = gates.get(key(a));
        Gate second = gates.get(key(b));
        if (first == null || second == null || first.name().equalsIgnoreCase(second.name())) {
            return false;
        }
        unlink(first.name());
        unlink(second.name());
        save(gates.get(key(a)).withLink(second.name()));
        save(gates.get(key(b)).withLink(first.name()));
        return true;
    }

    /** Clears the link on this gate and on its partner. Returns the partner's name, if there was one. */
    public Optional<String> unlink(String name) {
        Gate gate = gates.get(key(name));
        if (gate == null || gate.link() == null) {
            return Optional.empty();
        }
        String partnerName = gate.link();
        save(gate.withLink(null));
        Gate partner = gates.get(key(partnerName));
        if (partner != null && gate.name().equalsIgnoreCase(partner.link())) {
            save(partner.withLink(null));
        }
        return Optional.of(partnerName);
    }

    /** The gate at the other end of {@code gate}'s link, if any. */
    public Optional<Gate> partnerOf(Gate gate) {
        return gate.link() == null ? Optional.empty() : get(gate.link());
    }

    /**
     * Where going through {@code gate} puts you: the partner gate's spawn
     * point. Null if the gate is unlinked, or the partner has no spawn or its
     * world isn't loaded.
     */
    public @Nullable Location targetOf(Gate gate) {
        return partnerOf(gate).map(Gate::spawn).orElse(null);
    }

    // ── lookups ────────────────────────────────────────────────────────────

    /** The gate whose portal sheet {@code at} is standing in, if any. */
    public @Nullable Gate at(Location at) {
        return at(at, null);
    }

    /**
     * The gate to act on for someone standing in a portal sheet. A portal can do two jobs (it is two registered gates on one
     * sheet), and then the one people step into wins over the one they arrive beside.
     */
    public @Nullable Gate at(Location at, @Nullable String exileWorldName) {
        if (at.getWorld() == null) {
            return null;
        }
        return at(at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), exileWorldName);
    }

    @Nullable Gate at(String world, double x, double y, double z, @Nullable String exileWorldName) {
        Gate found = null;
        for (Gate gate : gates.values()) {
            if (gate.world().equals(world) && gate.contains(x, y, z)) {
                if (gate.role(exileWorldName) == GateRole.SOURCE) {
                    return gate;
                }
                if (found == null) {
                    found = gate;
                }
            }
        }
        return found;
    }

    /** The other gates on the same portal sheet, that is the other jobs it does. */
    public List<Gate> sharingSheetWith(Gate gate) {
        List<Gate> others = new ArrayList<>();
        for (Gate other : gates.values()) {
            if (!other.name().equalsIgnoreCase(gate.name()) && other.sameSheet(gate)) {
                others.add(other);
            }
        }
        return others;
    }

    /** True if breaking/exploding this block would damage a gate. */
    public boolean isProtected(Block block) {
        for (Gate gate : gates.values()) {
            if (gate.protects(block)) {
                return true;
            }
        }
        return false;
    }

    /** Entry gates, nearest to {@code from} first (same-world gates before other worlds). */
    public List<Gate> entryGatesNear(@Nullable Location from) {
        List<Gate> entries = new ArrayList<>();
        for (Gate gate : gates.values()) {
            if (gate.type() == GateType.ENTRY && gate.link() != null) {
                entries.add(gate);
            }
        }
        if (from != null && from.getWorld() != null) {
            String world = from.getWorld().getName();
            entries.sort(Comparator.comparingDouble(g -> {
                double dx = g.centerX() - from.getX();
                double dz = g.centerZ() - from.getZ();
                double distance = dx * dx + dz * dz;
                return g.world().equals(world) ? distance : distance + 1e12;
            }));
        }
        return entries;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
