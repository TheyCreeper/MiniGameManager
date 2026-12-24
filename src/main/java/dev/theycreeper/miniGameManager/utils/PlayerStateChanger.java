package dev.theycreeper.miniGameManager.utils;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.manager.SQLHandler;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.sql.SQLException;

public class PlayerStateChanger {
    public static void normalMode(Player player, GameMode mode) {
        Inventory backedInv = SQLHandler.getInstance().getStoredInventory(player.getUniqueId());
        player.setGameMode(mode);
        player.getInventory().clear();
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            inv.setItem(i, backedInv.getItem(i));
        }
        inv.setHelmet(backedInv.getItem(36));
        inv.setChestplate(backedInv.getItem(37));
        inv.setLeggings(backedInv.getItem(38));
        inv.setBoots(backedInv.getItem(39));
        inv.setItemInOffHand(backedInv.getItem(40));

        for (Player online : Bukkit.getOnlinePlayers()) {
            player.showPlayer(MiniGameManager.getInstance(), player);
        }
        player.setAllowFlight(SQLHandler.getInstance().getPlayerCouldFly(player.getUniqueId()));
        player.setHealth(SQLHandler.getInstance().getPlayerHealth(player.getUniqueId()));
        player.setFoodLevel(SQLHandler.getInstance().getPlayerFoodLevel(player.getUniqueId()));
        player.setFireTicks(0);
    }
    
    protected static ItemStack getItem(Material material, int amount, String name, ItemMeta customMeta) {
        ItemStack item = new ItemStack(material, amount);
        ItemMeta meta = customMeta != null ? customMeta : item.getItemMeta();

        if (name != null) {
            meta.displayName(Component.text(name));
        }

        meta.setUnbreakable(true);
        item.setItemMeta(meta);

        return item;
    }

    public static void spectatePlayer(Player player) {
        player.getInventory().clear();
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setFireTicks(0);
        player.setAllowFlight(true);
        player.setFlying(true);

        // Set the play again inventory
        PlayerInventory inv = player.getInventory();
        inv.setItem(7, getItem(Material.PAPER, "Play again"));
        inv.setItem(8, getItem(Material.RED_BED, "Lobby"));

        player.setCollidable(false);
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.hidePlayer(MiniGameManager.getInstance(), player);
        }
    }
    
    protected static ItemStack getItem(Material material, String name, ItemMeta customMeta) {
        return getItem(material, 1, name, customMeta);
    }

    protected static ItemStack getItem(Material material, String name) {
        return getItem(material, 1, name, null);
    }

    protected static ItemStack getItem(Material material) {
        return getItem(material, 1, null, null);
    }

    protected static ItemStack getItem(Material material, int amount) {
        return getItem(material, amount, null, null);
    }

    protected static ItemStack getItem(Material material, int amount, String name) {
        return getItem(material, amount, name, null);
    }

    protected static void savePlayerInventory(Player p) {
        SQLHandler.getInstance().storeInventory(p);
        p.getInventory().clear();
    }
}
