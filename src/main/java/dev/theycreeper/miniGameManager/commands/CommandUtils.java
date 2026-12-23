package dev.theycreeper.miniGameManager.commands;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class CommandUtils {
    private static final List<String> OVERRIDE_ARGS = List.of("-override", "-o");

    public static List<String> getSanitizedArgsList(String[] args){
        List<String> argsList =  new ArrayList<>(List.of(args));
        argsList.removeIf(OVERRIDE_ARGS::contains);
        return argsList;
    }

    public static UUID getPlayerUUID(String playerName) {
        Player onlinePlayer = Bukkit.getPlayerExact(playerName);
        if (onlinePlayer != null) {
            return onlinePlayer.getUniqueId();
        }
        return Bukkit.getOfflinePlayer(playerName).getUniqueId();
    }

    public static Player getPlayer(String playerName) {
        Player onlinePlayer = Bukkit.getPlayerExact(playerName);
        if (onlinePlayer != null) {
            return onlinePlayer;
        }
        return Bukkit.getOfflinePlayer(playerName).getPlayer();
    }

    public static ArrayList<Player> getAllPlayers() {
        return new ArrayList<>(Bukkit.getOnlinePlayers());
    }

    public static Location MakeLocationValid(Location location) {
        while (location.getBlock().isSuffocating()) {
            location.add(0, 1, 0);
        }
        return location;
    }

    public static String getWorldName(World world) {
        return Arrays.stream(world.getName().split("/")).toList().getLast();
    }
}
