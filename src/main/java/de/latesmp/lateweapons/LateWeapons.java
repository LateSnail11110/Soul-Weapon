package de.latesmp.lateweapons;

import de.latesmp.lateweapons.altar.AltarService;
import de.latesmp.lateweapons.command.Commands;
import de.latesmp.lateweapons.data.DataService;
import de.latesmp.lateweapons.data.Profile;
import de.latesmp.lateweapons.gui.Menu;
import de.latesmp.lateweapons.gui.MenuListener;
import de.latesmp.lateweapons.gui.Menus;
import de.latesmp.lateweapons.soul.RewardListener;
import de.latesmp.lateweapons.soul.SoulService;
import de.latesmp.lateweapons.weapon.AbilityService;
import de.latesmp.lateweapons.weapon.Effects;
import de.latesmp.lateweapons.weapon.WeaponListener;
import de.latesmp.lateweapons.weapon.WeaponService;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public final class LateWeapons extends JavaPlugin implements Listener {
    private DataService data;
    private Text text;
    private SoulService soul;
    private Effects effects;
    private WeaponService weapons;
    private AbilityService abilities;
    private RewardListener rewards;
    private AltarService altar;
    private Menus menus;
    private Commands commands;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            data = new DataService(this);
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "SQLite konnte nicht geöffnet werden - Plugin wird deaktiviert", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        text = new Text(this);
        soul = new SoulService(this);
        effects = new Effects(this);
        weapons = new WeaponService(this);
        abilities = new AbilityService(this);
        rewards = new RewardListener(this);
        altar = new AltarService(this);
        menus = new Menus(this);
        commands = new Commands(this);

        var pm = getServer().getPluginManager();
        for (Listener l : new Listener[]{this, rewards, altar, new WeaponListener(this), new MenuListener(this)}) {
            pm.registerEvents(l, this);
        }
        for (String name : new String[]{"soul", "weapons", "souladmin"}) {
            var command = getCommand(name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
        registerPermissions();
        altar.registerRecipe();
        altar.load();
        getServer().getOnlinePlayers().forEach(this::prepare);
    }

    @Override
    public void onDisable() {
        if (data == null) return;
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) p.closeInventory();
        }
        data.shutdown();
    }

    public void reload() {
        reloadConfig();
        registerPermissions();
        altar.registerRecipe();
    }

    /** Node names are configurable; unknown custom names get sensible defaults. */
    private void registerPermissions() {
        var pm = getServer().getPluginManager();
        for (String key : new String[]{"use", "admin", "give", "reload"}) {
            String node = permission(key);
            if (pm.getPermission(node) == null) {
                pm.addPermission(new Permission(node, key.equals("use") ? PermissionDefault.TRUE : PermissionDefault.OP));
            }
        }
    }

    public String permission(String key) { return getConfig().getString("permissions." + key, "lateweapons." + key); }

    public boolean disabledWorld(World world) { return getConfig().getStringList("disabled-worlds").contains(world.getName()); }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        try {
            data.load(e.getUniqueId()).get(5, TimeUnit.SECONDS); // async thread: waiting is fine here
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            getLogger().log(Level.WARNING, "Profil noch nicht geladen: " + e.getName(), ex);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { prepare(e.getPlayer()); }

    private void prepare(Player player) {
        data.load(player.getUniqueId()).thenAccept(profile -> {
            if (!isEnabled()) return;
            getServer().getScheduler().runTask(this, () -> {
                Profile p = data.get(player.getUniqueId());
                if (p == null || !player.isOnline()) return;
                p.name = player.getName();
                soul.refreshDay(p);
                data.dirty(p);
                weapons.clean(player);
            });
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { data.quit(e.getPlayer()); }

    public DataService data() { return data; }
    public Text text() { return text; }
    public SoulService soul() { return soul; }
    public Effects effects() { return effects; }
    public WeaponService weapons() { return weapons; }
    public AbilityService abilities() { return abilities; }
    public RewardListener rewards() { return rewards; }
    public AltarService altar() { return altar; }
    public Menus menus() { return menus; }
    public Commands commands() { return commands; }
}
