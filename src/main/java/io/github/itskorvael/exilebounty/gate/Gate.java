package io.github.itskorvael.exilebounty.gate;

import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * A registered gate: the box of lit portal blocks, the {@code spawn} point
 * where people <em>arrive at this end</em>, and the {@code link} to the gate
 * at the other end.
 *
 * <p>Travel is one-way. Going through a source gate puts you at the
 * {@code spawn} of the landing gate it is linked to; the landing gate itself
 * never sends anyone anywhere. The spawn is independent of where the gate stands, so a gate can
 * be placed in one spot and drop you somewhere else entirely. The box is the
 * portal <em>interior</em> (a one-block-thick sheet); the frame, floor and
 * lanterns around it are derived from it for protection.
 */
public record Gate(
        String name,
        GateType type,
        String world,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        Axis axis,
        @Nullable String spawnWorld,
        double spawnX, double spawnY, double spawnZ,
        float spawnYaw, float spawnPitch,
        @Nullable String link) {

    /** Same gate, new arrival point. */
    public Gate withSpawn(Location spawn) {
        return new Gate(name, type, world, minX, minY, minZ, maxX, maxY, maxZ, axis,
                spawn.getWorld().getName(), spawn.getX(), spawn.getY(), spawn.getZ(),
                spawn.getYaw(), spawn.getPitch(), link);
    }

    /** Same gate, linked to {@code other} (or unlinked when null). */
    public Gate withLink(@Nullable String other) {
        return new Gate(name, type, world, minX, minY, minZ, maxX, maxY, maxZ, axis,
                spawnWorld, spawnX, spawnY, spawnZ, spawnYaw, spawnPitch, other);
    }

    /**
     * Entry gates lead from a normal world into the exile world, exit gates the
     * other way, so where a gate stands decides whether it is the end you step
     * into or the end you arrive at.
     */
    public GateRole role(@Nullable String exileWorldName) {
        boolean inExileWorld = exileWorldName != null && exileWorldName.equals(world);
        return (type == GateType.ENTRY) != inExileWorld ? GateRole.SOURCE : GateRole.LANDING;
    }

    /** What this gate does, given where the exile world is: step in to travel, or arrive beside it. */
    public GateJob job(@Nullable String exileWorldName) {
        return GateJob.of(type, role(exileWorldName));
    }

    /** True if both gates are the same portal sheet, which is how one portal does two jobs. */
    public boolean sameSheet(Gate other) {
        return world.equals(other.world) && axis == other.axis
                && minX == other.minX && minY == other.minY && minZ == other.minZ
                && maxX == other.maxX && maxY == other.maxY && maxZ == other.maxZ;
    }

    /** True if the two gates can be a pair: same kind, one end in the exile world and one outside. */
    public static boolean canPair(Gate a, Gate b, @Nullable String exileWorldName) {
        return a.type() == b.type() && a.role(exileWorldName) != b.role(exileWorldName);
    }

    public boolean hasSpawn() {
        return spawnWorld != null;
    }

    /** Where people arrive at this end, or null if none is set or its world isn't loaded. */
    public @Nullable Location spawn() {
        if (spawnWorld == null) {
            return null;
        }
        World target = Bukkit.getWorld(spawnWorld);
        return target == null ? null : new Location(target, spawnX, spawnY, spawnZ, spawnYaw, spawnPitch);
    }

    public @Nullable World bukkitWorld() {
        return Bukkit.getWorld(world);
    }

    /** True if a player standing at {@code at} is inside (or touching) the portal sheet. */
    public boolean contains(Location at) {
        return at.getWorld() != null && at.getWorld().getName().equals(world)
                && contains(at.getX(), at.getY(), at.getZ());
    }

    boolean contains(double x, double y, double z) {
        return x >= minX - 0.5 && x <= maxX + 1.5
                && y >= minY - 0.5 && y <= maxY + 1.5
                && z >= minZ - 0.5 && z <= maxZ + 1.5;
    }

    /** True if the block is part of the gate structure (portal, frame, floor, lanterns). */
    public boolean protects(Block block) {
        if (!block.getWorld().getName().equals(world)) {
            return false;
        }
        return protects(block.getX(), block.getY(), block.getZ());
    }

    boolean protects(int x, int y, int z) {
        // Generated gates reach 3 blocks either side of the sheet's centre along the
        // portal plane (frame + floor) and 2 across it (floor depth).
        int alongX = axis == Axis.X ? 3 : 2;
        int alongZ = axis == Axis.Z ? 3 : 2;
        return x >= minX - alongX && x <= maxX + alongX
                && y >= minY - 1 && y <= maxY + 2
                && z >= minZ - alongZ && z <= maxZ + alongZ;
    }

    public double centerX() {
        return (minX + maxX + 1) / 2.0;
    }

    public double centerY() {
        return (minY + maxY + 1) / 2.0;
    }

    public double centerZ() {
        return (minZ + maxZ + 1) / 2.0;
    }
}
