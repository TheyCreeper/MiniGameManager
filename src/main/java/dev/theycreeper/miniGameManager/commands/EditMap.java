package dev.theycreeper.miniGameManager.commands;

import dev.theycreeper.miniGameManager.manager.MapManager;
import dev.theycreeper.miniGameManager.manager.MiniGameRepository;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class EditMap implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Must be player to run action!");
            return false;
        }
        List<String> stringArg = CommandUtils.getSanitizedArgsList(args);
        MapManager.getInstance().moveToGameMap(player, stringArg.getFirst(), stringArg.getLast());
        sender.sendMessage("Moving to " + stringArg.getLast());
        return false;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        List<String> stringArg = CommandUtils.getSanitizedArgsList(args);
        if (stringArg.size() > 1) return MiniGameRepository.getInstance().getAllMapNames(stringArg.getFirst());
        return MiniGameRepository.getInstance().getAllGameNames();
    }
}
