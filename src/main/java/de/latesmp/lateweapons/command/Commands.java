package de.latesmp.lateweapons.command;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Profile;
import de.latesmp.lateweapons.weapon.WeaponType;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.*;

public final class Commands implements TabExecutor {
    private final LateWeapons plugin;

    public Commands(LateWeapons plugin) { this.plugin = plugin; }

    private boolean allowed(CommandSender s, String permission) {
        if (s.hasPermission(plugin.permission(permission))) return true;
        plugin.text().send(s, "no-permission");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] a) {
        switch (command.getName()) {
            case "soul" -> soul(s, a);
            case "weapons" -> weapons(s, a);
            case "souladmin" -> admin(s, a);
            default -> { return false; }
        }
        return true;
    }

    private void soul(CommandSender s, String[] a) {
        if (!allowed(s, "use")) return;
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("top")) { top(s); return; }
        if (!(s instanceof Player player)) { plugin.text().send(s, "players-only"); return; }
        if (!sub.equals("stats")) { plugin.menus().soul(player); return; }
        Profile p = plugin.data().get(player.getUniqueId());
        if (p == null) { plugin.text().send(s, "loading"); return; }
        plugin.text().lines("stats", "level", p.level, "xp", p.xp, "needed", plugin.soul().required(p.level),
                "points", p.points, "mobs", p.mobKills, "pvp", p.pvpKills, "deaths", p.deaths,
                "abilities", p.abilityUses, "crafted", p.crafted, "weapons", p.weapons.size()).forEach(s::sendMessage);
    }

    public void top(CommandSender s) {
        plugin.data().flush();
        plugin.data().async(db -> db.top(10), list -> {
            plugin.text().send(s, "top-header");
            int rank = 1;
            for (var e : list) s.sendMessage(plugin.text().msg("top-line", "rank", rank++, "player", e.name(),
                    "level", e.level(), "xp", e.xp()));
        });
    }

    private void weapons(CommandSender s, String[] a) {
        if (a.length == 0) {
            if (!allowed(s, "use")) return;
            if (s instanceof Player p) plugin.menus().weapons(p, null);
            else plugin.text().send(s, "players-only");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "info" -> {
                if (!allowed(s, "use")) return;
                WeaponType type = a.length < 2 ? null : WeaponType.of(a[1]);
                if (type == null) { plugin.text().send(s, "unknown-weapon"); return; }
                s.sendMessage(plugin.weapons().name(type, false));
                plugin.weapons().lore(type, null).forEach(s::sendMessage);
            }
            case "give" -> {
                if (!allowed(s, "give")) return;
                if (a.length < 3) { plugin.text().send(s, "usage-give"); return; }
                OfflinePlayer target = find(s, a[1]);
                WeaponType type = WeaponType.of(a[2]);
                if (target == null) return;
                if (type == null) { plugin.text().send(s, "unknown-weapon"); return; }
                plugin.data().modify(target.getUniqueId(), p -> {
                    if (target.getName() != null) p.name = target.getName();
                    p.weapons.computeIfAbsent(type.id(), k -> new Profile.OwnedWeapon());
                }, () -> {
                    Player online = Bukkit.getPlayer(target.getUniqueId());
                    Profile p = plugin.data().get(target.getUniqueId());
                    if (online != null && p != null) plugin.weapons().deliver(online, p, type);
                    plugin.text().send(s, online != null ? "given" : "given-offline", "player", a[1],
                            "weapon", plugin.weapons().name(type, false));
                });
            }
            default -> plugin.text().send(s, "usage-weapons");
        }
    }

    private OfflinePlayer find(CommandSender s, String name) {
        OfflinePlayer target = Bukkit.getPlayerExact(name);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(name);
        if (target == null) plugin.text().send(s, "unknown-player", "player", name);
        return target;
    }

    private void admin(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!allowed(s, "reload")) return;
            plugin.reload();
            plugin.text().send(s, "reloaded");
            return;
        }
        if (!allowed(s, "admin")) return;
        if (sub.equals("altar")) {
            if (s instanceof Player p) {
                p.getInventory().addItem(plugin.altar().item()).values()
                        .forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
            } else plugin.text().send(s, "players-only");
            return;
        }
        if (a.length < 3 || !(sub.equals("give") || sub.equals("setlevel"))) { plugin.text().send(s, "usage-admin"); return; }
        OfflinePlayer target = find(s, a[1]);
        if (target == null) return;
        long value;
        try { value = Long.parseLong(a[2]); }
        catch (NumberFormatException e) { plugin.text().send(s, "invalid-number"); return; }
        boolean give = sub.equals("give");
        if (give ? value < 1 || value > 1_000_000_000L : value < 1 || value > plugin.soul().maxLevel()) {
            plugin.text().send(s, "invalid-number");
            return;
        }
        plugin.data().modify(target.getUniqueId(), p -> {
            if (target.getName() != null) p.name = target.getName();
            if (give) p.points += value;
            else { p.level = (int) value; p.xp = 0; }
        }, () -> plugin.text().send(s, give ? "points-given" : "level-set", "player", a[1], "amount", value));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] a) {
        List<String> options = new ArrayList<>();
        String name = command.getName();
        if (a.length == 1) {
            options = switch (name) {
                case "soul" -> List.of("stats", "top");
                case "weapons" -> List.of("info", "give");
                default -> List.of("reload", "give", "setlevel", "altar");
            };
        } else if (a.length == 2 && name.equals("weapons") && a[0].equalsIgnoreCase("info")
                || a.length == 3 && name.equals("weapons") && a[0].equalsIgnoreCase("give")) {
            options = Arrays.stream(WeaponType.values()).map(WeaponType::id).toList();
        } else if (a.length == 2) {
            return null; // player names
        }
        String typed = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }
}
