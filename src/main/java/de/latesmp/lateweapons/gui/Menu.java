package de.latesmp.lateweapons.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** A read-only inventory with clickable slots. */
public final class Menu implements InventoryHolder {
    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    public Menu(int size, Component title) { this.inventory = Bukkit.createInventory(this, size, title); }

    public void set(int slot, ItemStack item) { inventory.setItem(slot, item); }

    public void set(int slot, ItemStack item, Consumer<Player> action) {
        inventory.setItem(slot, item);
        actions.put(slot, action);
    }

    public void fill(ItemStack filler) {
        for (int i = 0; i < inventory.getSize(); i++) if (inventory.getItem(i) == null) inventory.setItem(i, filler);
    }

    Consumer<Player> action(int slot) { return actions.get(slot); }

    @Override public Inventory getInventory() { return inventory; }
}
