package dev.theycreeper.miniGameManager.commands;

import dev.theycreeper.miniGameManager.manager.MapManager;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class SaveExit implements CommandExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Must be player to run action!");
            return false;
        }
        World currentWorld = player.getWorld();
        if (currentWorld.getKey().equals(NamespacedKey.minecraft("overworld"))) {
            sender.sendMessage("You are already in the overworld");
            return true;
        }
        currentWorld.save();
        MapManager.getInstance().moveToGameMap(player, "overworld");
        return false;
    }
}
