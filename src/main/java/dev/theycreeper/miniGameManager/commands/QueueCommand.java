package dev.theycreeper.miniGameManager.commands;

import dev.theycreeper.miniGameManager.MiniGameManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.ArrayList;

public class QueueCommand implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Must be player to run action!");
            return false;
        }
        List<String> arguments = CommandUtils.getSanitizedArgsList(args);
        if (arguments.size() != 1) {
            sender.sendMessage("Usage: /queue <game-id|leave>");
            return true;
        }
        try {
            if (arguments.getFirst().equalsIgnoreCase("leave")) {
                MiniGameManager.getInstance().getQueueManager().leaveQueue(player.getUniqueId());
                player.sendMessage("You left the queue.");
            } else {
                MiniGameManager.getInstance().getQueueManager().queuePlayers(player.getUniqueId(), arguments.getFirst());
            }
        } catch (IllegalStateException e) {
            sender.sendMessage(e.getMessage());
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        List<String> stringArg = CommandUtils.getSanitizedArgsList(args);
        if (stringArg.size() > 1) return List.of();
        ArrayList<String> options = new ArrayList<>(
                MiniGameManager.getInstance().getQueueManager().registeredGameIds());
        options.add("leave");
        return options;
    }
}
