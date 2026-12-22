package de.latesmp.lateweapons.soul;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Soul XP from monsters and PvP including anti farming rules. */
public final class RewardListener implements Listener {
    private record Window(long start, int count) {}

    private final LateWeapons plugin;
    private final NamespacedKey farmKey;
    private final Map<String, Window> chunkKills = new HashMap<>();

    public RewardListener(LateWeapons plugin) {
        this.plugin = plugin;
        this.farmKey = new NamespacedKey(plugin, "no_reward");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (plugin.getConfig().getStringList("anti-farm.blocked-spawn-reasons").contains(e.getSpawnReason().name())) {
            e.getEntity().getPersistentDataContainer().set(farmKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    public boolean isFarmed(Entity e) {
        return e.getPersistentDataContainer().has(farmKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || dead instanceof Player || !(dead instanceof Enemy) || isFarmed(dead)
                || plugin.disabledWorld(dead.getWorld())) return;
        Profile p = plugin.data().get(killer.getUniqueId());
        if (p == null || !chunkAllows(killer.getUniqueId(), dead)) return;

        var config = plugin.getConfig();
        boolean boss = config.getStringList("soul.rewards.bosses").contains(dead.getType().name());
        long xp = config.getLong("soul.rewards.mobs." + dead.getType().name(),
                boss ? config.getLong("soul.rewards.boss-xp") : config.getLong("soul.rewards.default-mob-xp"));
        p.mobKills++;
        plugin.soul().reward(killer, p, xp, boss ? config.getLong("soul.rewards.boss-points") : 0);
        plugin.soul().progress(killer, p, "MOB_KILLS");
        if (boss) plugin.soul().progress(killer, p, "BOSS_KILLS");
        plugin.weapons().onKill(killer, p, config.getLong(boss ? "weapon-xp.boss-kill" : "weapon-xp.mob-kill"));
    }

    private boolean chunkAllows(UUID killer, Entity dead) {
        long now = System.currentTimeMillis();
        long length = plugin.getConfig().getLong("anti-farm.chunk-window-seconds", 600) * 1000L;
        if (chunkKills.size() > 2000) chunkKills.values().removeIf(w -> now - w.start() > length);
        String key = killer + ":" + dead.getWorld().getName() + ":" + dead.getChunk().getChunkKey();
        Window w = chunkKills.get(key);
        if (w == null || now - w.start() > length) w = new Window(now, 0);
        chunkKills.put(key, new Window(w.start(), w.count() + 1));
        return w.count() < plugin.getConfig().getInt("anti-farm.max-kills-per-chunk", 25);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Profile vp = plugin.data().get(victim.getUniqueId());
        if (vp != null) {
            vp.deaths++;
            plugin.data().dirty(vp);
        }
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || plugin.disabledWorld(victim.getWorld())) return;
        Profile p = plugin.data().get(killer.getUniqueId());
        if (p == null) return;

        var config = plugin.getConfig();
        long now = System.currentTimeMillis();
        long cooldown = config.getLong("anti-farm.pvp-victim-cooldown-minutes", 60) * 60_000L;
        p.pvpRewards.values().removeIf(t -> now - t >= cooldown);
        boolean sameIp = config.getBoolean("anti-farm.block-same-ip", true)
                && killer.getAddress() != null && victim.getAddress() != null
                && killer.getAddress().getAddress().equals(victim.getAddress().getAddress());
        boolean tooNew = victim.getStatistic(Statistic.PLAY_ONE_MINUTE)
                < config.getInt("anti-farm.min-victim-playtime-minutes", 30) * 1200;
        if (sameIp || tooNew || p.pvpRewards.containsKey(victim.getUniqueId().toString())) {
            plugin.text().send(killer, "no-pvp-reward");
            return;
        }
        p.pvpRewards.put(victim.getUniqueId().toString(), now);
        p.pvpKills++;
        plugin.soul().reward(killer, p, config.getLong("soul.rewards.pvp-xp"), config.getLong("soul.rewards.pvp-points"));
        plugin.soul().progress(killer, p, "PVP_KILLS");
        plugin.weapons().onKill(killer, p, config.getLong("weapon-xp.pvp-kill"));
    }
}
