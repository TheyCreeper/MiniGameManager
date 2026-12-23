package dev.theycreeper.miniGameManager.commands;

import dev.theycreeper.miniGameManager.manager.MapManager;
import dev.theycreeper.miniGameManager.manager.MiniGameRepository;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class AddGameMap implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Must be player to run action!");
            return false;
        }
        List<String> stringArg = CommandUtils.getSanitizedArgsList(args);

        World newWorld = MapManager.getInstance().addMapToGame(stringArg.getFirst());
        newWorld.save();
        UUID mapUuid = UUID.fromString(CommandUtils.getWorldName(newWorld));
        UUID gameUuid = UUID.fromString(MiniGameRepository.getInstance().getGameUuid(stringArg.getFirst()));

        MiniGameRepository.getInstance().addNewMap(mapUuid, gameUuid, stringArg.getLast());
        sender.sendMessage("Successfully created map " + stringArg.getLast());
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
