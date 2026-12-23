package dev.theycreeper.miniGameManager.commands;

import dev.theycreeper.miniGameManager.manager.MiniGameRepository;
import dev.theycreeper.miniGameManager.manager.QueueManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class QueueCommand implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Must be player to run action!");
            return false;
        }
        // Call the queue manager to create a new queue/join a new queue
        QueueManager.getInstance().QueuePlayers(player.getUniqueId(),
                CommandUtils.getSanitizedArgsList(args).getFirst());
        return false;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        List<String> stringArg = CommandUtils.getSanitizedArgsList(args);
        if (stringArg.size() > 1) return List.of();
        List<String> gameNames = MiniGameRepository.getInstance().getAllGameNames();
        return gameNames;
    }
}
