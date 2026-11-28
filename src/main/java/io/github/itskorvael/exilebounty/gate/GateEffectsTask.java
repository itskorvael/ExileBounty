package io.github.itskorvael.exilebounty.gate;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Ambient particles so the two gate kinds are distinguishable at a glance:
 * entry gates shed cold soul-fire, exit gates glow with end-rod light.
 * Only gates with a player nearby are drawn.
 */
public final class GateEffectsTask implements Runnable {

    private final ExileBountyPlugin plugin;

    public GateEffectsTask(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    public BukkitTask start() {
        return plugin.getServer().getScheduler().runTaskTimer(plugin, this, 20L, 10L);
    }

    @Override
    public void run() {
        var settings = plugin.settings().gates();
        if (!settings.particles() || plugin.getServer().getOnlinePlayers().isEmpty()) {
            return;
        }
        double range = settings.particleRange();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (Gate gate : plugin.gates().all()) {
            World world = gate.bukkitWorld();
            if (world == null || !world.isChunkLoaded(((int) gate.centerX()) >> 4, ((int) gate.centerZ()) >> 4)) {
                continue;
            }
            boolean watched = false;
            for (Player player : world.getPlayers()) {
                double dx = player.getX() - gate.centerX();
                double dy = player.getY() - gate.centerY();
                double dz = player.getZ() - gate.centerZ();
                if (dx * dx + dy * dy + dz * dz <= range * range) {
                    watched = true;
                    break;
                }
            }
            if (!watched) {
                continue;
            }
            Particle particle = gate.type() == GateType.ENTRY ? Particle.SOUL_FIRE_FLAME : Particle.END_ROD;
            for (int i = 0; i < 4; i++) {
                double x = gate.minX() + random.nextDouble() * (gate.maxX() - gate.minX() + 1);
                double y = gate.minY() + random.nextDouble() * (gate.maxY() - gate.minY() + 1);
                double z = gate.minZ() + random.nextDouble() * (gate.maxZ() - gate.minZ() + 1);
                world.spawnParticle(particle, x, y, z, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }
    }
}
