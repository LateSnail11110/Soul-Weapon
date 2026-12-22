package de.latesmp.lateweapons.weapon;

import de.latesmp.lateweapons.LateWeapons;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/** Particles and sounds, all names from config. Invalid names are ignored. */
public final class Effects {
    private final LateWeapons plugin;

    public Effects(LateWeapons plugin) { this.plugin = plugin; }

    public void sound(Location at, String key) {
        if (key != null && !key.isBlank() && at.getWorld() != null) at.getWorld().playSound(at, key, 1f, 1f);
    }

    public void particle(Location at, String name, int count, double spread) {
        if (name == null || at.getWorld() == null) return;
        Particle particle;
        try { particle = Particle.valueOf(name.toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { return; }
        Object data = null;
        Class<?> type = particle.getDataType();
        if (type == Particle.DustOptions.class) data = new Particle.DustOptions(Color.fromRGB(150, 60, 220), 1.2f);
        else if (type == Color.class) data = Color.fromRGB(150, 60, 220);
        else if (type != Void.class) return;
        at.getWorld().spawnParticle(particle, at, count, spread, spread, spread, 0.02, data);
    }

    public void ring(Location center, String name, double radius) {
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            particle(center.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius), name, 1, 0);
        }
    }

    /** Self-cancelling spiral around a player. */
    public void spiral(Player player, String particle, int ticks) {
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (!player.isOnline() || player.isDead() || t >= ticks) { cancel(); return; }
                double a = t * 0.5;
                double y = (t % 24) / 10.0;
                particle(player.getLocation().add(Math.cos(a), y, Math.sin(a)), particle, 3, 0.05);
                particle(player.getLocation().add(-Math.cos(a), y, -Math.sin(a)), particle, 3, 0.05);
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }
}
