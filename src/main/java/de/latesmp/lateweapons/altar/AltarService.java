package de.latesmp.lateweapons.altar;

import de.latesmp.lateweapons.LateWeapons;
import de.latesmp.lateweapons.data.Database;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Soul Altar is a marked lodestone; positions are stored in SQLite. */
public final class AltarService implements Listener {
    private final LateWeapons plugin;
    private final NamespacedKey itemKey, recipeKey;
    private final Map<String, Database.Altar> altars = new HashMap<>();

    public AltarService(LateWeapons plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "altar");
        this.recipeKey = new NamespacedKey(plugin, "soul_altar");
    }

    public void load() {
        plugin.data().async(Database::altars, list -> list.forEach(a -> altars.put(key(a.world(), a.x(), a.y(), a.z()), a)));
    }

    public ItemStack item() {
        ItemStack item = new ItemStack(Material.LODESTONE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plugin.text().parse(plugin.getConfig().getString("altar.name", "Soul Altar")));
        meta.lore(plugin.text().lines("altar-lore"));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isAltarItem(ItemStack item) {
        return item != null && !item.isEmpty() && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    public void registerRecipe() {
        plugin.getServer().removeRecipe(recipeKey);
        if (!plugin.getConfig().getBoolean("altar.craftable", true)) return;
        List<String> shape = plugin.getConfig().getStringList("altar.recipe.shape");
        var keys = plugin.getConfig().getConfigurationSection("altar.recipe.ingredients");
        try {
            ShapedRecipe recipe = new ShapedRecipe(recipeKey, item());
            recipe.shape(shape.toArray(String[]::new));
            for (String k : keys.getKeys(false)) {
                recipe.setIngredient(k.charAt(0), Material.valueOf(keys.getString(k)));
            }
            plugin.getServer().addRecipe(recipe);
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Ungültiges Altar-Rezept: " + e.getMessage());
        }
    }

    private static String key(String world, int x, int y, int z) { return world + ":" + x + ":" + y + ":" + z; }
    private static String key(Block b) { return key(b.getWorld().getName(), b.getX(), b.getY(), b.getZ()); }

    private boolean isAltar(Block b) { return b.getType() == Material.LODESTONE && altars.containsKey(key(b)); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!isAltarItem(e.getItemInHand())) return;
        Block b = e.getBlockPlaced();
        var altar = new Database.Altar(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), e.getPlayer().getUniqueId());
        altars.put(key(b), altar);
        plugin.data().submit(d -> { d.putAltar(altar); return null; });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        Database.Altar altar = altars.get(key(b));
        if (altar == null || b.getType() != Material.LODESTONE) return;
        Player p = e.getPlayer();
        if (!altar.owner().equals(p.getUniqueId()) && !p.hasPermission(plugin.permission("admin"))) {
            e.setCancelled(true);
            plugin.text().send(p, "altar-protected");
            return;
        }
        e.setDropItems(false);
        altars.remove(key(b));
        plugin.data().submit(d -> { d.removeAltar(altar); return null; });
        if (p.getGameMode() != GameMode.CREATIVE) b.getWorld().dropItemNaturally(b.getLocation(), item());
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (b == null || !isAltar(b) || e.getPlayer().isSneaking() || e.useInteractedBlock() == Event.Result.DENY) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        if (!e.getPlayer().hasPermission(plugin.permission("use"))) { plugin.text().send(e.getPlayer(), "no-permission"); return; }
        plugin.effects().sound(b.getLocation(), plugin.getConfig().getString("altar.open-sound"));
        plugin.effects().particle(b.getLocation().add(0.5, 1.2, 0.5), plugin.getConfig().getString("altar.particle"), 30, 0.4);
        plugin.menus().altar(e.getPlayer(), b);
    }

    /** Altar menus stay usable only near an existing altar. */
    public boolean stillThere(Player player, Block b) {
        return isAltar(b) && player.getWorld().equals(b.getWorld())
                && player.getLocation().distanceSquared(b.getLocation()) <= 64;
    }

    @EventHandler(ignoreCancelled = true) public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(this::isAltar); }
    @EventHandler(ignoreCancelled = true) public void onBlockExplode(BlockExplodeEvent e) { e.blockList().removeIf(this::isAltar); }
    @EventHandler(ignoreCancelled = true) public void onEntityChange(EntityChangeBlockEvent e) { if (isAltar(e.getBlock())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPush(BlockPistonExtendEvent e) { if (e.getBlocks().stream().anyMatch(this::isAltar)) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPull(BlockPistonRetractEvent e) { if (e.getBlocks().stream().anyMatch(this::isAltar)) e.setCancelled(true); }
}
