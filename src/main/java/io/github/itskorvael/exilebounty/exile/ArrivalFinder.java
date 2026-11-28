package io.github.itskorvael.exilebounty.exile;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.jspecify.annotations.Nullable;

/** Finds a spot in the Nether where a player can stand without burning or suffocating. */
public final class ArrivalFinder {

    /** How far from the requested column to look, in 8-block rings, before giving up. */
    private static final int MAX_RING = 12;

    private ArrivalFinder() {
    }

    /**
     * Looks for open, solid, lava-free ground at the requested column and then
     * in widening rings around it. Only if the whole area is solid rock does it
     * carve a small obsidian platform, so the result is never null.
     */
    public static Location safeSpot(World world, int x, int z) {
        for (int ring = 0; ring <= MAX_RING; ring++) {
            int distance = ring * 8;
            for (int[] offset : ringOffsets(distance)) {
                Location found = findInColumn(world, x + offset[0], z + offset[1]);
                if (found != null) {
                    return found;
                }
            }
        }
        return carvePlatform(world, x, z);
    }

    private static int[][] ringOffsets(int distance) {
        if (distance == 0) {
            return new int[][]{{0, 0}};
        }
        int d = distance;
        return new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}, {d, d}, {d, -d}, {-d, d}, {-d, -d}};
    }

    /** Scans one column from the top down for solid ground with two free blocks above it. */
    private static @Nullable Location findInColumn(World world, int x, int z) {
        // In the Nether the bedrock ceiling sits at 127; start well below it.
        int top = world.getEnvironment() == World.Environment.NETHER ? 110 : world.getMaxHeight() - 2;
        int bottom = world.getMinHeight() + 2;
        for (int y = top; y >= bottom; y--) {
            Block ground = world.getBlockAt(x, y - 1, z);
            if (isStandable(ground) && isFree(world.getBlockAt(x, y, z)) && isFree(world.getBlockAt(x, y + 1, z))
                    && !liquidAround(world.getBlockAt(x, y, z))) {
                return new Location(world, x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    private static Location carvePlatform(World world, int x, int z) {
        int y = Math.max(world.getMinHeight() + 3, 64);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.OBSIDIAN, false);
                for (int dy = 0; dy <= 2; dy++) {
                    world.getBlockAt(x + dx, y + dy, z + dz).setType(Material.AIR, false);
                }
            }
        }
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    private static boolean isStandable(Block block) {
        Material type = block.getType();
        return type.isSolid() && type != Material.BEDROCK && !type.name().contains("MAGMA");
    }

    private static boolean isFree(Block block) {
        Material type = block.getType();
        return type.isAir() || (block.isPassable() && !block.isLiquid() && type != Material.FIRE
                && type != Material.SOUL_FIRE);
    }

    /** Lava (or any liquid) right beside the feet is a bad place to appear. */
    private static boolean liquidAround(Block feet) {
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            if (feet.getRelative(face).isLiquid()) {
                return true;
            }
        }
        return false;
    }
}
