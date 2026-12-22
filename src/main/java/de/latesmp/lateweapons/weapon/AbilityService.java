package de.latesmp.lateweapons.weapon;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

/** All abilities. Cooldowns are kept server-side and survive relogs. */
public final class AbilityService {
    /** One activation. power = level and awakening scaling. */
    private record Cast(Player player, WeaponType type, ConfigurationSection config, boolean ultimate,
                        int level, double power, double radius, String particle) {}

    private final LateWeapons plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Integer> energy = new HashMap<>();
    private final Map<UUID, Long> crystalUntil = new HashMap<>();
    /** true while ability damage is applied, so weapon hit bonuses are not added on top. */
    private boolean dealing;
    private int hits;

    public AbilityService(LateWeapons plugin) { this.plugin = plugin; }

    public boolean dealing() { return dealing; }

    public void addEnergy(Player player, int amount) {
        int now = Math.min(100, energy.getOrDefault(player.getUniqueId(), 0) + amount);
        energy.put(player.getUniqueId(), now);
        player.sendActionBar(plugin.text().msg("energy", "energy", now));
    }

    public boolean crystalActive(Player player) {
        return crystalUntil.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    public void use(Player player, WeaponService.Held held, boolean ultimate) {
        if (player.getGameMode() == GameMode.SPECTATOR || plugin.disabledWorld(player.getWorld())) {
            plugin.text().send(player, "disabled-world");
            return;
        }
        if (ultimate && !held.data().awakened) return;
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) return;
        ConfigurationSection c = plugin.weapons().config(held.type());
        int level = held.data().level;

        String key = player.getUniqueId() + ":" + held.type() + ":" + ultimate;
        long now = System.nanoTime();
        long left = cooldowns.getOrDefault(key, now) - now;
        if (left > 0) {
            player.sendActionBar(plugin.text().msg("cooldown", "seconds", (left + 999_999_999L) / 1_000_000_000L));
            return;
        }
        if (held.type() == WeaponType.SOUL_EATER) {
            int cost = c.getInt(ultimate ? "ultimate-energy" : "energy", ultimate ? 80 : 30);
            int have = energy.getOrDefault(player.getUniqueId(), 0);
            if (have < cost) { plugin.text().send(player, "not-enough-energy", "energy", have, "cost", cost); return; }
            energy.put(player.getUniqueId(), have - cost);
        }
        double seconds = c.getDouble(ultimate ? "ultimate-cooldown" : "cooldown", ultimate ? 60 : 10)
                * (1 - (level - 1) * plugin.getConfig().getDouble("balance.cooldown-reduction-per-level", 0.01));
        cooldowns.put(key, now + (long) (Math.max(1, seconds) * 1e9));

        double power = 1 + (level - 1) * plugin.getConfig().getDouble("balance.power-per-level", 0.025);
        double radius = c.getDouble("radius", 5) + (level >= 5 ? 0.5 : 0) + (ultimate ? 2 : 0);
        String particle = c.getString(held.data().awakened ? "awakened-particle" : "particle", "CRIT");
        Cast cast = new Cast(player, held.type(), c, ultimate, level, power, radius, particle);

        plugin.effects().sound(player.getLocation(), c.getString(ultimate ? "ultimate-sound" : "sound"));
        if (level >= 3) plugin.effects().particle(player.getLocation().add(0, 1, 0), particle, level * 2, 0.5);
        if (level >= 7 || ultimate) plugin.effects().spiral(player, particle, 24);
        player.sendActionBar(plugin.text().msg("ability-used", "ability",
                c.getString(ultimate ? "ultimate" : "ability", "")));

        hits = 0;
        execute(cast);
        held.data().uses++;
        p.abilityUses++;
        // Weapon XP only when something was actually affected, so casting into the air earns nothing.
        if (hits > 0) plugin.weapons().addXp(player, p, held, plugin.getConfig().getLong("weapon-xp.ability-hit", 5));
        plugin.soul().progress(player, p, "ABILITY_USES");
    }

    private void execute(Cast c) {
        Player p = c.player();
        boolean u = c.ultimate();
        switch (c.type()) {
            case INFERNO_BLADE -> {
                plugin.effects().ring(p.getLocation(), c.particle(), c.radius());
                for (LivingEntity t : u ? around(p, p.getLocation(), c.radius()) : cone(p, c.radius())) {
                    if (hit(c, t)) t.setFireTicks(Math.max(t.getFireTicks(), ticks(t, u ? 100 : 60)));
                }
            }
            case FROSTBITE -> {
                plugin.effects().ring(p.getLocation(), c.particle(), c.radius());
                for (LivingEntity t : around(p, p.getLocation(), c.radius())) {
                    if (!hit(c, t)) continue;
                    effect(t, PotionEffectType.SLOWNESS, ticks(t, u ? 120 : 80), u ? 2 : 1);
                    if (u) t.setFreezeTicks(t.getMaxFreezeTicks());
                }
            }
            case THUNDERSTRIKE -> {
                Location at = aim(p, 16);
                p.getWorld().strikeLightningEffect(at);
                List<LivingEntity> targets = around(p, at, u ? c.radius() : c.radius() - 1);
                int chain = u ? 5 : 3;
                for (LivingEntity t : targets) {
                    if (chain-- <= 0) break;
                    if (hit(c, t) && u) p.getWorld().strikeLightningEffect(t.getLocation());
                    plugin.effects().particle(t.getLocation().add(0, 1, 0), c.particle(), 20, 0.4);
                }
            }
            case VOID_REAPER -> {
                if (!u) { pull(c, p.getLocation()); return; }
                Location at = aim(p, 14).add(0, 1, 0);
                pull(c, at);
                repeat(2, 15, () -> { if (p.isOnline()) pull(c, at); });
            }
            case SHADOWFANG -> {
                Vector dir = p.getLocation().getDirection().setY(0);
                if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
                plugin.effects().particle(p.getLocation().add(0, 1, 0), c.particle(), 40, 0.5);
                p.setVelocity(dir.normalize().multiply(u ? 1.8 : 1.3).setY(0.25));
                p.setFallDistance(0);
                if (u) {
                    effect(p, PotionEffectType.INVISIBILITY, 60, 0);
                    effect(p, PotionEffectType.SPEED, 80, 1);
                    for (LivingEntity t : cone(p, c.radius() + 2)) if (hit(c, t)) effect(t, PotionEffectType.BLINDNESS, ticks(t, 40), 0);
                }
            }
            case SOUL_EATER -> {
                plugin.effects().ring(p.getLocation(), c.particle(), c.radius());
                for (LivingEntity t : around(p, p.getLocation(), c.radius())) hit(c, t);
                if (hits > 0) heal(p, (u ? 6 : 3) * c.power());
            }
            case DRAGON_SLAYER -> {
                for (LivingEntity t : u ? around(p, p.getLocation(), c.radius()) : cone(p, c.radius() + 1)) {
                    if (hit(c, t)) knock(p, t, u ? 0.9 : 0.5, 0.3);
                }
                plugin.effects().ring(p.getLocation(), c.particle(), c.radius() / 2);
            }
            case CRYSTAL_EDGE -> {
                crystalUntil.put(p.getUniqueId(), System.currentTimeMillis() + (u ? 8000 : 5000));
                plugin.effects().ring(p.getLocation().add(0, 1, 0), c.particle(), 1.2);
                if (u) for (LivingEntity t : around(p, p.getLocation(), c.radius())) hit(c, t);
            }
            case WINDPIERCER -> {
                for (LivingEntity t : u ? around(p, p.getLocation(), c.radius()) : cone(p, c.radius() + 2)) {
                    if (!hit(c, t)) continue;
                    if (u) t.setVelocity(new Vector(0, t instanceof Player ? 0.7 : 1.0, 0));
                    else knock(p, t, 1.2, 0.35);
                }
                plugin.effects().particle(p.getLocation().add(p.getLocation().getDirection().multiply(2)).add(0, 1, 0),
                        c.particle(), 30, 1);
            }
            case KINGS_AUTHORITY -> {
                int duration = (int) ((u ? 160 : 120) * c.power());
                effect(p, PotionEffectType.STRENGTH, duration, 0);
                effect(p, PotionEffectType.RESISTANCE, duration, 0);
                if (u) {
                    effect(p, PotionEffectType.SPEED, duration, 0);
                    effect(p, PotionEffectType.ABSORPTION, duration, 1);
                    for (LivingEntity t : around(p, p.getLocation(), c.radius())) if (hit(c, t)) knock(p, t, 0.8, 0.4);
                }
                plugin.effects().ring(p.getLocation().add(0, 2.2, 0), c.particle(), 0.8);
            }
        }
    }

    /** Damages through the normal event pipeline so protection plugins can cancel it. */
    private boolean hit(Cast c, LivingEntity target) {
        double damage = c.config().getDouble(c.ultimate() ? "ultimate-damage" : "damage", 4) * c.power();
        if (target instanceof Player) {
            damage = Math.min(damage * plugin.getConfig().getDouble("balance.pvp-multiplier", 0.6),
                    plugin.getConfig().getDouble("balance.max-pvp-damage", 8));
        }
        double before = target.getHealth() + target.getAbsorptionAmount();
        dealing = true;
        try {
            if (damage > 0) target.damage(damage, c.player());
        } finally {
            dealing = false;
        }
        boolean landed = damage > 0 && (target.isDead() || target.getHealth() + target.getAbsorptionAmount() < before);
        if (landed) {
            if (target instanceof Player || (target instanceof Enemy && !plugin.rewards().isFarmed(target))) hits++;
            plugin.effects().particle(target.getLocation().add(0, 1, 0), c.particle(), 8, 0.3);
        }
        return landed;
    }

    private void pull(Cast c, Location center) {
        plugin.effects().particle(center, c.particle(), 30, 0.6);
        for (LivingEntity t : around(c.player(), center, c.radius())) {
            // Every pulse needs a landed hit, so protected targets are never moved.
            if (!hit(c, t)) continue;
            Vector v = center.toVector().subtract(t.getLocation().toVector());
            if (v.lengthSquared() > 1) t.setVelocity(v.normalize().multiply(t instanceof Player ? 0.45 : 0.7).setY(0.2));
        }
    }

    private List<LivingEntity> around(Player caster, Location center, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (e instanceof LivingEntity t && !e.equals(caster) && !t.isDead() && !(t instanceof ArmorStand)
                    && !(t instanceof Tameable pet && caster.getUniqueId().equals(pet.getOwnerUniqueId()))
                    && !(t instanceof Player o && (o.getGameMode() == GameMode.CREATIVE || o.getGameMode() == GameMode.SPECTATOR))
                    && !(t instanceof Villager)
                    && caster.hasLineOfSight(t)) out.add(t);
        }
        out.sort(Comparator.comparingDouble(t -> t.getLocation().distanceSquared(center)));
        return out;
    }

    private List<LivingEntity> cone(Player caster, double range) {
        Vector look = caster.getEyeLocation().getDirection();
        List<LivingEntity> out = around(caster, caster.getLocation(), range);
        out.removeIf(t -> {
            Vector to = t.getEyeLocation().toVector().subtract(caster.getEyeLocation().toVector());
            return to.lengthSquared() > 0.01 && to.normalize().dot(look) < 0.5;
        });
        return out;
    }

    private Location aim(Player p, int range) {
        Block b = p.getTargetBlockExact(range);
        return b != null ? b.getLocation().add(0.5, 1, 0.5)
                : p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(range / 2.0));
    }

    private void knock(Player from, LivingEntity t, double strength, double up) {
        Vector v = t.getLocation().toVector().subtract(from.getLocation().toVector()).setY(0);
        if (v.lengthSquared() < 0.01) return;
        t.setVelocity(v.normalize().multiply(t instanceof Player ? strength * 0.7 : strength).setY(up));
    }

    private int ticks(LivingEntity t, int base) { return t instanceof Player ? base / 2 : base; }

    private void effect(LivingEntity t, PotionEffectType type, int duration, int amplifier) {
        t.addPotionEffect(new PotionEffect(type, duration, amplifier));
    }

    private void heal(Player p, double amount) {
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && !p.isDead()) p.setHealth(Math.min(max.getValue(), p.getHealth() + amount));
    }

    private void repeat(int times, long period, Runnable action) {
        new BukkitRunnable() {
            int left = times;
            @Override public void run() {
                action.run();
                if (--left <= 0) cancel();
            }
        }.runTaskTimer(plugin, period, period);
    }
}
