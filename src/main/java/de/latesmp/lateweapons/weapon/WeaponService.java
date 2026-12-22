package de.latesmp.lateweapons.weapon;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import de.latesmp.lateweapons.data.Profile.OwnedWeapon;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

/**
 * Weapons are soulbound, one per type and player. The item only carries type + instance id;
 * level, XP and awakening live in the database, so copied or edited items gain nothing.
 */
public final class WeaponService {
    public static final int MAX_LEVEL = 10;

    /** A valid weapon held by its owner. */
    public record Held(WeaponType type, OwnedWeapon data) {}

    private final LateWeapons plugin;
    private final NamespacedKey typeKey, instanceKey;

    public WeaponService(LateWeapons plugin) {
        this.plugin = plugin;
        this.typeKey = new NamespacedKey(plugin, "weapon");
        this.instanceKey = new NamespacedKey(plugin, "instance");
    }

    public ConfigurationSection config(WeaponType type) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("weapons." + type.id());
        return s != null ? s : plugin.getConfig().createSection("weapons." + type.id());
    }

    public Material material(WeaponType type) {
        Material m = Material.matchMaterial(config(type).getString("material", "IRON_SWORD"));
        return m != null && m.isItem() && !m.isAir() ? m : Material.IRON_SWORD;
    }

    public long awakeningCost(WeaponType type) {
        return config(type).getLong("awakening-cost", plugin.getConfig().getLong("awakening.default-cost", 100));
    }

    public long xpFor(int level) {
        return Math.max(1, plugin.getConfig().getLong("weapon-xp.per-level", 100) * level);
    }

    public Component name(WeaponType type, boolean awakened) {
        return plugin.text().parse(config(type).getString(awakened ? "awakened-name" : "name", type.name()));
    }

    public List<Component> lore(WeaponType type, OwnedWeapon w) {
        ConfigurationSection c = config(type);
        String rarity = c.getString("rarity", "COMMON").toUpperCase(Locale.ROOT);
        Component rarityText = plugin.text().parse(plugin.getConfig().getString("rarities." + rarity, rarity));
        List<Component> lore = new ArrayList<>(plugin.text().lines("weapon-lore",
                "rarity", rarityText,
                "description", c.getString("description", ""),
                "ability", c.getString("ability", ""),
                "ultimate", c.getString("ultimate", ""),
                "cooldown", c.getInt("cooldown", 10),
                "ultimatecooldown", c.getInt("ultimate-cooldown", 60)));
        if (w != null) {
            lore.addAll(plugin.text().lines("weapon-progress",
                    "level", w.level,
                    "xp", w.level >= MAX_LEVEL ? "MAX" : w.xp + "/" + xpFor(w.level),
                    "kills", w.kills, "uses", w.uses));
            if (w.awakened) lore.add(plugin.text().msg("awakened-tag"));
        }
        return lore;
    }

    public ItemStack create(WeaponType type, OwnedWeapon w) {
        ItemStack item = new ItemStack(material(type));
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name(type, w.awakened));
        meta.lore(lore(type, w));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        if (w.awakened) meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type.id());
        meta.getPersistentDataContainer().set(instanceKey, PersistentDataType.STRING, w.instance.toString());
        item.setItemMeta(meta);
        return item;
    }

    public WeaponType typeOf(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        return WeaponType.of(item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING));
    }

    private boolean matches(ItemStack item, OwnedWeapon w) {
        return w.instance.toString().equals(
                item.getItemMeta().getPersistentDataContainer().get(instanceKey, PersistentDataType.STRING));
    }

    /** Server-side validation: owner, instance id and material must match. */
    public Held resolve(Player player, ItemStack item) {
        WeaponType type = typeOf(item);
        Profile p = plugin.data().get(player.getUniqueId());
        if (type == null || p == null || item.getType() != material(type) || item.getAmount() != 1) return null;
        OwnedWeapon w = p.weapons.get(type.id());
        return w != null && matches(item, w) ? new Held(type, w) : null;
    }

    public Held held(Player player) { return resolve(player, player.getInventory().getItemInMainHand()); }

    /** Removes foreign, outdated and duplicate copies and rewrites valid items (undoes manipulation). */
    public void clean(Player player) {
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) return;
        PlayerInventory inv = player.getInventory();
        Set<WeaponType> seen = EnumSet.noneOf(WeaponType.class);
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack item = inv.getItem(slot);
            WeaponType type = typeOf(item);
            if (type == null) continue;
            OwnedWeapon w = p.weapons.get(type.id());
            // Soulbound: foreign, outdated and duplicate copies are removed (the owner can recover for free).
            if (w == null || !matches(item, w) || !seen.add(type)) {
                inv.setItem(slot, null);
                continue;
            }
            ItemStack fresh = create(type, w);
            if (!fresh.equals(item)) inv.setItem(slot, fresh);
        }
    }

    /** Hands out the item with a new instance id, which invalidates every older copy. */
    public boolean deliver(Player player, Profile p, WeaponType type) {
        OwnedWeapon w = p.weapons.get(type.id());
        if (w == null) return false;
        PlayerInventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            if (typeOf(inv.getItem(slot)) == type && matches(inv.getItem(slot), w)) inv.setItem(slot, null);
        }
        if (inv.firstEmpty() < 0) {
            clean(player);
            plugin.text().send(player, "inventory-full");
            return false;
        }
        w.instance = UUID.randomUUID();
        inv.addItem(create(type, w));
        plugin.data().saveNow(p);
        return true;
    }

    public Map<Material, Integer> recipe(WeaponType type) {
        Map<Material, Integer> out = new LinkedHashMap<>();
        ConfigurationSection r = config(type).getConfigurationSection("recipe");
        if (r != null) for (String key : r.getKeys(false)) {
            Material m = Material.matchMaterial(key);
            if (m != null && m.isItem() && r.getInt(key) > 0) out.put(m, r.getInt(key));
        }
        return out;
    }

    public int count(Player player, Material m) {
        ItemStack plain = new ItemStack(m);
        int total = 0;
        for (ItemStack i : player.getInventory().getStorageContents()) if (i != null && i.isSimilar(plain)) total += i.getAmount();
        return total;
    }

    public void craft(Player player, WeaponType type) {
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) return;
        if (p.weapons.containsKey(type.id())) { // lost item: recovery is free
            if (deliver(player, p, type)) plugin.text().send(player, "recovered", "weapon", name(type, p.weapons.get(type.id()).awakened));
            return;
        }
        int needed = config(type).getInt("required-soul-level", 1);
        if (p.level < needed) { plugin.text().send(player, "need-level", "level", needed); return; }
        Map<Material, Integer> recipe = recipe(type);
        if (recipe.isEmpty()) { plugin.text().send(player, "no-recipe"); return; }
        for (var e : recipe.entrySet()) {
            if (count(player, e.getKey()) < e.getValue()) { plugin.text().send(player, "missing-ingredients"); return; }
        }
        if (player.getInventory().firstEmpty() < 0) { plugin.text().send(player, "inventory-full"); return; }
        recipe.forEach((m, amount) -> player.getInventory().removeItem(new ItemStack(m, amount)));
        p.weapons.put(type.id(), new OwnedWeapon());
        p.crafted++;
        deliver(player, p, type);
        plugin.text().send(player, "crafted", "weapon", name(type, false));
        plugin.effects().sound(player.getLocation(), plugin.getConfig().getString("altar.craft-sound"));
    }

    public void onKill(Player player, Profile p, long xp) {
        Held held = held(player);
        if (held == null) return;
        held.data().kills++;
        addXp(player, p, held, xp);
    }

    public void addXp(Player player, Profile p, Held held, long xp) {
        OwnedWeapon w = held.data();
        if (w.level < MAX_LEVEL) {
            w.xp += Math.max(0, xp);
            boolean up = false;
            while (w.level < MAX_LEVEL && w.xp >= xpFor(w.level)) {
                w.xp -= xpFor(w.level);
                w.level++;
                up = true;
            }
            if (w.level >= MAX_LEVEL) w.xp = 0;
            if (up) {
                plugin.text().send(player, "weapon-level-up", "weapon", name(held.type(), w.awakened), "level", w.level);
                if (w.level == MAX_LEVEL) plugin.text().send(player, "awakening-available");
                plugin.effects().spiral(player, config(held.type()).getString("particle"), 30);
                clean(player);
            }
        }
        plugin.data().dirty(p);
    }

    public void upgrade(Player player, WeaponType type) {
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) return;
        OwnedWeapon w = p.weapons.get(type.id());
        long cost = plugin.getConfig().getLong("altar.upgrade-cost", 10);
        if (w == null) { plugin.text().send(player, "not-owned"); return; }
        if (w.level >= MAX_LEVEL) { plugin.text().send(player, "max-level"); return; }
        if (p.points < cost) { plugin.text().send(player, "not-enough-points", "cost", cost); return; }
        p.points -= cost;
        addXp(player, p, new Held(type, w), plugin.getConfig().getLong("altar.upgrade-xp", 100));
        plugin.data().saveNow(p);
        clean(player);
    }

    public void awaken(Player player, WeaponType type) {
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) return;
        OwnedWeapon w = p.weapons.get(type.id());
        if (w == null) { plugin.text().send(player, "not-owned"); return; }
        if (w.awakened) { plugin.text().send(player, "already-awakened"); return; }
        if (w.level < MAX_LEVEL) { plugin.text().send(player, "awaken-needs-level"); return; }
        long cost = awakeningCost(type);
        if (p.points < cost) { plugin.text().send(player, "not-enough-points", "cost", cost); return; }
        p.points -= cost;
        w.awakened = true;
        plugin.data().saveNow(p);
        clean(player);
        plugin.text().send(player, "awakened", "weapon", name(type, true));
        animate(player, type);
    }

    private void animate(Player player, WeaponType type) {
        String particle = config(type).getString("awakened-particle");
        String sound = plugin.getConfig().getString("awakening.sound");
        plugin.effects().spiral(player, particle, 80);
        new BukkitRunnable() {
            int step;
            @Override public void run() {
                if (!player.isOnline() || step >= 8) { cancel(); return; }
                plugin.effects().ring(player.getLocation().add(0, step * 0.3, 0), particle, 2.5 - step * 0.25);
                if (step == 0) plugin.effects().sound(player.getLocation(), sound);
                if (step == 7) {
                    plugin.effects().particle(player.getLocation().add(0, 1, 0), "EXPLOSION_EMITTER", 1, 0);
                    plugin.effects().sound(player.getLocation(), plugin.getConfig().getString("awakening.finish-sound"));
                    player.showTitle(net.kyori.adventure.title.Title.title(
                            plugin.text().msg("awakened-title"), name(type, true)));
                }
                step++;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }
}
