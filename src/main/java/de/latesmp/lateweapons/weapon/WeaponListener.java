package de.latesmp.lateweapons.weapon;

import de.latesmp.lateweapons.LateWeapons;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class WeaponListener implements Listener {
    private final LateWeapons plugin;
    private final Set<UUID> auras = new HashSet<>();

    public WeaponListener(LateWeapons plugin) { this.plugin = plugin; }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = e.getPlayer();
        if (plugin.weapons().typeOf(e.getItem()) == null || e.useItemInHand() == Event.Result.DENY) return;
        // Opening chests, doors etc. has priority unless the player sneaks.
        if (e.getClickedBlock() != null && !player.isSneaking() && e.getClickedBlock().getType().isInteractable()) return;
        e.setUseItemInHand(Event.Result.DENY); // no log stripping, path making ...
        if (!player.hasPermission(plugin.permission("use"))) { plugin.text().send(player, "no-permission"); return; }
        WeaponService.Held held = plugin.weapons().resolve(player, e.getItem());
        if (held == null) { plugin.text().send(player, "invalid-weapon"); return; }
        plugin.abilities().use(player, held, player.isSneaking() && held.data().awakened);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (plugin.abilities().dealing() || e.getCause() != DamageCause.ENTITY_ATTACK) return;
        if (!(e.getDamager() instanceof Player player) || !(e.getEntity() instanceof LivingEntity target)) return;
        if (!player.hasPermission(plugin.permission("use")) || plugin.disabledWorld(player.getWorld())) return;
        WeaponService.Held held = plugin.weapons().held(player);
        if (held == null) return;
        var c = plugin.weapons().config(held.type());
        double bonus = c.getDouble("bonus-damage", 0) + (held.data().level - 1)
                * plugin.getConfig().getDouble("balance.damage-per-level", 0.15)
                + (held.data().awakened ? plugin.getConfig().getDouble("balance.awakened-damage", 0.5) : 0);
        double damage = e.getDamage() + bonus * player.getAttackCooldown();
        if (held.type() == WeaponType.DRAGON_SLAYER && (target instanceof Enemy || target instanceof EnderDragon)) {
            damage *= c.getDouble("monster-multiplier", 1.3);
        }
        if (held.type() == WeaponType.CRYSTAL_EDGE) {
            boolean buffed = plugin.abilities().crystalActive(player) && player.getAttackCooldown() > 0.9f;
            if (e.isCritical() || buffed) {
                damage *= target instanceof Player ? c.getDouble("crit-multiplier-pvp", 1.1) : c.getDouble("crit-multiplier", 1.25);
                plugin.effects().particle(target.getLocation().add(0, 1, 0), c.getString("particle"), 12, 0.3);
            }
        }
        e.setDamage(Math.max(0, damage));
        if (held.type() == WeaponType.SOUL_EATER && player.getAttackCooldown() > 0.9f
                && (target instanceof Player || (target instanceof Enemy && !plugin.rewards().isFarmed(target)))) {
            plugin.abilities().addEnergy(player, c.getInt("energy-per-hit", 10));
        }
        if (held.data().level >= 3) {
            plugin.effects().particle(target.getLocation().add(0, 1, 0),
                    c.getString(held.data().awakened ? "awakened-particle" : "particle"), held.data().level, 0.3);
        }
    }

    // ---- held aura (level 8+ or awakened); the task ends itself when the weapon is put away ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            plugin.weapons().clean(e.getPlayer());
            startAura(e.getPlayer());
        });
    }

    @EventHandler
    public void onSlotChange(PlayerInventorySlotChangeEvent e) {
        if (e.getSlot() == e.getPlayer().getInventory().getHeldItemSlot()) startAura(e.getPlayer());
    }

    private boolean glows(WeaponService.Held h) { return h != null && (h.data().awakened || h.data().level >= 8); }

    private void startAura(Player player) {
        if (!player.isOnline() || !glows(plugin.weapons().held(player)) || !auras.add(player.getUniqueId())) return;
        new BukkitRunnable() {
            @Override public void run() {
                WeaponService.Held held = player.isOnline() ? plugin.weapons().held(player) : null;
                if (!glows(held)) {
                    auras.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                if (player.isInvisible() || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
                var c = plugin.weapons().config(held.type());
                plugin.effects().particle(player.getLocation().add(0, 1, 0),
                        c.getString(held.data().awakened ? "awakened-particle" : "particle"),
                        held.data().awakened ? 4 : 2, 0.35);
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    // ---- soulbound and duplication protection ----

    /** Only the owner can pick a weapon up; mobs never can. */
    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        ItemStack item = e.getItem().getItemStack();
        if (plugin.weapons().typeOf(item) == null) return;
        if (!(e.getEntity() instanceof Player p) || plugin.weapons().resolve(p, item) == null) e.setCancelled(true);
    }

    /** No attacks with foreign or outdated weapons, so stale copies are worthless. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onForeignAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || plugin.abilities().dealing()) return;
        if (plugin.weapons().typeOf(p.getInventory().getItemInMainHand()) == null || plugin.weapons().held(p) != null) return;
        e.setCancelled(true);
        plugin.text().send(p, "invalid-weapon");
    }

    /** Iron weapons must not be smeltable into nuggets (recovery is free). */
    @EventHandler(ignoreCancelled = true)
    public void onSmelt(FurnaceSmeltEvent e) {
        if (custom(e.getSource())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        if (e.getKeepInventory()) return;
        e.getDrops().removeIf(item -> {
            if (plugin.weapons().resolve(e.getEntity(), item) == null) return false;
            e.getItemsToKeep().add(item);
            return true;
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p && plugin.isEnabled()) plugin.getServer().getScheduler().runTask(plugin, () -> plugin.weapons().clean(p));
    }

    private boolean custom(ItemStack item) {
        return plugin.weapons().typeOf(item) != null || plugin.altar().isAltarItem(item);
    }

    private boolean anyCustom(ItemStack[] items) {
        for (ItemStack i : items) if (custom(i)) return true;
        return false;
    }

    @EventHandler public void onCraft(PrepareItemCraftEvent e) {
        if (anyCustom(e.getInventory().getMatrix())) e.getInventory().setResult(null);
    }

    @EventHandler(ignoreCancelled = true) public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter c && anyCustom(c.getInventory().getContents())) e.setCancelled(true);
    }

    @EventHandler public void onSmith(PrepareSmithingEvent e) {
        if (anyCustom(e.getInventory().getContents())) e.setResult(null);
    }

    @EventHandler public void onAnvil(PrepareAnvilEvent e) {
        if (custom(e.getInventory().getItem(0)) || custom(e.getInventory().getItem(1))) e.setResult(null);
    }

    @EventHandler public void onGrindstone(PrepareGrindstoneEvent e) {
        if (custom(e.getInventory().getItem(0)) || custom(e.getInventory().getItem(1))) e.setResult(null);
    }

    @EventHandler(ignoreCancelled = true) public void onEnchant(PrepareItemEnchantEvent e) {
        if (custom(e.getItem())) e.setCancelled(true);
    }
}
