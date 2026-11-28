package io.github.itskorvael.exilebounty.gate;

import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Orientable;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Builds a gate structure in the world, or recognises one a builder made by
 * hand. A generated gate is a 3x3 portal in an obsidian frame on a blackstone
 * floor, topped with soul lanterns (entry) or lanterns (exit) so the two kinds
 * can be told apart at a glance.
 *
 * <p>The surrounding 7x5x5 volume is cleared first. That is destructive by
 * design: it is an explicit admin command.
 */
public final class GateBuilder {

    private static final int INTERIOR = 3;

    private GateBuilder() {
    }

    /**
     * Builds a gate three blocks in front of {@code at}, facing the player.
     * Returns the gate geometry with no destination set.
     */
    public static Gate build(String name, GateType type, Location at, BlockFace facing) {
        World world = at.getWorld();
        // A portal on the X axis is a sheet in the X/Y plane, walked through along Z.
        Axis axis = (facing == BlockFace.NORTH || facing == BlockFace.SOUTH) ? Axis.X : Axis.Z;
        int cx = at.getBlockX() + facing.getModX() * 4;
        int cz = at.getBlockZ() + facing.getModZ() * 4;
        int y0 = at.getBlockY();

        int radiusX = axis == Axis.X ? 3 : 2;
        int radiusZ = axis == Axis.X ? 2 : 3;

        // Clear the working volume (above the floor row).
        for (int dx = -radiusX; dx <= radiusX; dx++) {
            for (int dz = -radiusZ; dz <= radiusZ; dz++) {
                for (int y = y0; y <= y0 + 4; y++) {
                    set(world, cx + dx, y, cz + dz, Material.AIR);
                }
                set(world, cx + dx, y0 - 1, cz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }

        // Frame: columns at lateral +-2 and rows at y0-1 / y0+3.
        for (int lat = -2; lat <= 2; lat++) {
            for (int y = y0 - 1; y <= y0 + 3; y++) {
                boolean edge = lat == -2 || lat == 2 || y == y0 - 1 || y == y0 + 3;
                if (edge) {
                    set(world, cx + (axis == Axis.X ? lat : 0), y, cz + (axis == Axis.Z ? lat : 0),
                            Material.OBSIDIAN);
                }
            }
        }

        // Portal sheet.
        for (int lat = -1; lat <= 1; lat++) {
            for (int y = y0; y <= y0 + 2; y++) {
                Block block = world.getBlockAt(cx + (axis == Axis.X ? lat : 0), y, cz + (axis == Axis.Z ? lat : 0));
                Orientable data = (Orientable) Material.NETHER_PORTAL.createBlockData();
                data.setAxis(axis);
                block.setBlockData(data, false);
            }
        }

        // Lanterns on the frame's top corners.
        Material lantern = type == GateType.ENTRY ? Material.SOUL_LANTERN : Material.LANTERN;
        for (int lat : new int[]{-2, 2}) {
            set(world, cx + (axis == Axis.X ? lat : 0), y0 + 4, cz + (axis == Axis.Z ? lat : 0), lantern);
        }

        int minX = cx + (axis == Axis.X ? -1 : 0);
        int maxX = cx + (axis == Axis.X ? 1 : 0);
        int minZ = cz + (axis == Axis.Z ? -1 : 0);
        int maxZ = cz + (axis == Axis.Z ? 1 : 0);
        return new Gate(name, type, world.getName(), minX, y0, minZ, maxX, y0 + INTERIOR - 1, maxZ, axis,
                null, 0, 0, 0, 0, 0, null);
    }

    /**
     * Finds the lit portal sheet containing {@code start} (a NETHER_PORTAL
     * block) and returns its bounds as an unnamed gate, or null if {@code start}
     * isn't a portal block.
     */
    public static @Nullable Gate detect(String name, GateType type, Block start) {
        if (start.getType() != Material.NETHER_PORTAL) {
            return null;
        }
        Axis axis = ((Orientable) start.getBlockData()).getAxis();
        int dx = axis == Axis.X ? 1 : 0;
        int dz = axis == Axis.Z ? 1 : 0;

        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        int minX = start.getX(), minY = start.getY(), minZ = start.getZ();
        int maxX = minX, maxY = minY, maxZ = minZ;
        int[][] steps = {{dx, 0, dz}, {-dx, 0, -dz}, {0, 1, 0}, {0, -1, 0}};

        while (!queue.isEmpty() && seen.size() <= 21 * 21) {
            Block block = queue.poll();
            minX = Math.min(minX, block.getX());
            minY = Math.min(minY, block.getY());
            minZ = Math.min(minZ, block.getZ());
            maxX = Math.max(maxX, block.getX());
            maxY = Math.max(maxY, block.getY());
            maxZ = Math.max(maxZ, block.getZ());
            for (int[] step : steps) {
                Block next = block.getRelative(step[0], step[1], step[2]);
                if (next.getType() == Material.NETHER_PORTAL
                        && ((Orientable) next.getBlockData()).getAxis() == axis && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return new Gate(name, type, start.getWorld().getName(), minX, minY, minZ, maxX, maxY, maxZ, axis,
                null, 0, 0, 0, 0, 0, null);
    }

    /** Turns a gate's portal sheet back into air. The frame is left standing. */
    public static void dismantle(Gate gate) {
        World world = gate.bukkitWorld();
        if (world == null) {
            return;
        }
        for (int x = gate.minX(); x <= gate.maxX(); x++) {
            for (int y = gate.minY(); y <= gate.maxY(); y++) {
                for (int z = gate.minZ(); z <= gate.maxZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() == Material.NETHER_PORTAL) {
                        block.setType(Material.AIR, false);
                    }
                }
            }
        }
    }

    private static void set(World world, int x, int y, int z, Material material) {
        world.getBlockAt(x, y, z).setType(material, false);
    }
}
