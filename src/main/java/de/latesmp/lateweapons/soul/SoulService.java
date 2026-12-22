package de.latesmp.lateweapons.soul;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;

public final class SoulService {
    private final LateWeapons plugin;

    public SoulService(LateWeapons plugin) { this.plugin = plugin; }

    public int maxLevel() { return Math.max(1, plugin.getConfig().getInt("soul.max-level", 100)); }

    public long required(int level) {
        return Progression.required(level, plugin.getConfig().getDouble("soul.xp-base", 100),
                plugin.getConfig().getDouble("soul.xp-exponent", 1.35));
    }

    public void addXp(Player player, Profile p, long amount) {
        var r = Progression.add(p.level, p.xp, amount, maxLevel(),
                plugin.getConfig().getDouble("soul.xp-base", 100),
                plugin.getConfig().getDouble("soul.xp-exponent", 1.35));
        p.level = r.level();
        p.xp = r.xp();
        if (r.gained() > 0) {
            long points = (long) r.gained() * plugin.getConfig().getLong("soul.points-per-level", 5);
            p.points += points;
            plugin.text().send(player, "level-up", "level", p.level, "points", points);
            plugin.effects().sound(player.getLocation(), plugin.getConfig().getString("soul.level-up-sound"));
        }
        plugin.data().dirty(p);
    }

    public void reward(Player player, Profile p, long xp, long points) {
        p.points += points;
        addXp(player, p, xp);
        player.sendActionBar(plugin.text().msg("reward", "xp", xp, "points", points));
    }

    /** Resets daily progress when the date changed. */
    public void refreshDay(Profile p) {
        String today = LocalDate.now().toString();
        if (!today.equals(p.challengeDay)) {
            p.challengeDay = today;
            p.challenges.clear();
        }
    }

    public void progress(Player player, Profile p, String type) {
        ConfigurationSection all = plugin.getConfig().getConfigurationSection("challenges");
        if (all == null) return;
        refreshDay(p);
        for (String id : all.getKeys(false)) {
            ConfigurationSection c = all.getConfigurationSection(id);
            if (c == null || !type.equalsIgnoreCase(c.getString("type"))) continue;
            int goal = Math.max(1, c.getInt("goal", 1));
            int now = p.challenges.getOrDefault(id, 0);
            if (now >= goal) continue;
            p.challenges.put(id, now + 1);
            if (now + 1 == goal) {
                plugin.text().send(player, "challenge-done", "name", c.getString("name", id));
                reward(player, p, c.getLong("xp"), c.getLong("points"));
            }
        }
        plugin.data().dirty(p);
    }
}
