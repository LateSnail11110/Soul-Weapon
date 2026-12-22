package de.latesmp.lateweapons.gui;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import de.latesmp.lateweapons.weapon.WeaponService;
import de.latesmp.lateweapons.weapon.WeaponType;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/** Builds all menus. A non-null altar block enables crafting, upgrading and awakening. */
public final class Menus {
    private static final int[] WEAPON_SLOTS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};

    private final LateWeapons plugin;

    public Menus(LateWeapons plugin) { this.plugin = plugin; }

    private Component title(String key, Object... pairs) {
        return plugin.text().parse(plugin.getConfig().getString("gui.titles." + key, key), pairs);
    }

    private ItemStack icon(String key, Component name, List<Component> lore) {
        Material m = Material.matchMaterial(plugin.getConfig().getString("gui.items." + key, "PAPER"));
        ItemStack item = new ItemStack(m == null || !m.isItem() || m.isAir() ? Material.PAPER : m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(String key, Object... pairs) {
        return icon(key, plugin.text().msg("gui." + key + "-name", pairs), plugin.text().lines("gui." + key + "-lore", pairs));
    }

    private Menu menu(int size, String titleKey, Object... pairs) { return new Menu(size, title(titleKey, pairs)); }

    private void open(Player player, Menu menu) {
        menu.fill(icon("filler", Component.empty(), List.of()));
        player.openInventory(menu.getInventory());
    }

    private Profile profile(Player player) {
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) plugin.text().send(player, "loading");
        return p;
    }

    public void soul(Player player) {
        Profile p = profile(player);
        if (p == null) return;
        plugin.soul().refreshDay(p);
        Menu menu = menu(36, "soul");

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta skull = (SkullMeta) head.getItemMeta();
        skull.setOwningPlayer(player);
        skull.displayName(plugin.text().msg("gui.profile-name", "player", player.getName()));
        skull.lore(plugin.text().lines("gui.profile-lore", "level", p.level, "points", p.points,
                "owned", p.weapons.size(), "total", WeaponType.values().length));
        head.setItemMeta(skull);
        menu.set(4, head);

        boolean max = p.level >= plugin.soul().maxLevel();
        long need = plugin.soul().required(p.level);
        int filled = max ? 20 : (int) Math.min(20, p.xp * 20 / need);
        menu.set(11, button("level", "level", p.level, "xp", max ? "MAX" : p.xp + "/" + need,
                "bar", "|".repeat(filled) + ".".repeat(20 - filled)));
        menu.set(13, button("points", "points", p.points));
        menu.set(15, button("statistics", "mobs", p.mobKills, "pvp", p.pvpKills, "deaths", p.deaths,
                "abilities", p.abilityUses, "crafted", p.crafted));
        menu.set(20, button("collection", "owned", p.weapons.size()), x -> weapons(x, null));

        List<Component> weaponStats = new ArrayList<>();
        p.weapons.forEach((id, w) -> {
            WeaponType type = WeaponType.of(id);
            if (type != null) weaponStats.add(plugin.text().msg("gui.weapon-stat", "weapon",
                    plugin.weapons().name(type, w.awakened), "level", w.level, "kills", w.kills, "uses", w.uses));
        });
        if (weaponStats.isEmpty()) weaponStats.add(plugin.text().msg("gui.no-weapons"));
        menu.set(22, icon("weaponstats", plugin.text().msg("gui.weaponstats-name"), weaponStats));

        List<Component> challenges = new ArrayList<>();
        ConfigurationSection all = plugin.getConfig().getConfigurationSection("challenges");
        if (all != null) for (String id : all.getKeys(false)) {
            challenges.add(plugin.text().msg("gui.challenge", "name", all.getString(id + ".name", id),
                    "progress", p.challenges.getOrDefault(id, 0), "goal", all.getInt(id + ".goal"),
                    "xp", all.getLong(id + ".xp"), "points", all.getLong(id + ".points")));
        }
        menu.set(24, icon("challenges", plugin.text().msg("gui.challenges-name"), challenges));
        menu.set(31, button("leaderboard"), x -> { x.closeInventory(); plugin.commands().top(x); });
        open(player, menu);
    }

    public void weapons(Player player, Block altar) {
        Profile p = profile(player);
        if (p == null) return;
        Menu menu = menu(36, altar == null ? "weapons" : "altar");
        int i = 0;
        for (WeaponType type : WeaponType.values()) {
            Profile.OwnedWeapon w = p.weapons.get(type.id());
            menu.set(WEAPON_SLOTS[i++], preview(type, w), x -> detail(x, type, altar));
        }
        if (altar == null) menu.set(31, button("back"), this::soul);
        else menu.set(31, button("points", "points", p.points));
        open(player, menu);
    }

    public void altar(Player player, Block block) { weapons(player, block); }

    /** Display copy without the weapon tags. */
    private ItemStack preview(WeaponType type, Profile.OwnedWeapon w) {
        ItemStack item = new ItemStack(plugin.weapons().material(type));
        ItemMeta meta = item.getItemMeta();
        boolean awakened = w != null && w.awakened;
        meta.displayName(plugin.weapons().name(type, awakened));
        List<Component> lore = plugin.weapons().lore(type, w);
        if (w == null) lore.add(plugin.text().msg("gui.not-owned"));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (awakened) meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private void detail(Player player, WeaponType type, Block altar) {
        Profile p = profile(player);
        if (p == null) return;
        Profile.OwnedWeapon w = p.weapons.get(type.id());
        Menu menu = menu(27, "detail", "weapon", plugin.weapons().name(type, w != null && w.awakened));
        menu.set(4, preview(type, w));

        List<Component> recipe = new ArrayList<>();
        plugin.weapons().recipe(type).forEach((m, amount) -> recipe.add(plugin.text().msg("gui.ingredient",
                "amount", amount, "have", plugin.weapons().count(player, m),
                "item", Component.translatable(m.translationKey()))));
        recipe.add(plugin.text().msg("gui.required-level",
                "level", plugin.weapons().config(type).getInt("required-soul-level", 1)));
        recipe.add(plugin.text().msg(altar == null ? "gui.go-to-altar" : w == null ? "gui.click-craft" : "gui.click-recover"));
        ItemStack craft = icon("craft", plugin.text().msg(w == null ? "gui.craft-name" : "gui.recover-name"), recipe);

        if (altar == null) {
            menu.set(11, craft);
        } else {
            menu.set(11, craft, x -> atAltar(x, altar, () -> { plugin.weapons().craft(x, type); detail(x, type, altar); }));
            menu.set(13, button("upgrade", "cost", plugin.getConfig().getLong("altar.upgrade-cost", 10),
                            "xp", plugin.getConfig().getLong("altar.upgrade-xp", 100), "points", p.points),
                    x -> atAltar(x, altar, () -> { plugin.weapons().upgrade(x, type); detail(x, type, altar); }));
            menu.set(15, button("awaken", "cost", plugin.weapons().awakeningCost(type), "points", p.points),
                    x -> atAltar(x, altar, () -> { x.closeInventory(); plugin.weapons().awaken(x, type); }));
        }
        menu.set(22, button("back"), x -> weapons(x, altar));
        open(player, menu);
    }

    private void atAltar(Player player, Block altar, Runnable action) {
        if (plugin.altar().stillThere(player, altar)) action.run();
        else player.closeInventory();
    }
}
