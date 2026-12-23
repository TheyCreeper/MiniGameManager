package dev.theycreeper.miniGameManager.manager;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;

import java.util.ArrayList;
import java.util.List;

final class QueueScoreboard {
    private final Scoreboard board;
    private final Objective objective;
    private final List<String> entries = new ArrayList<>();

    QueueScoreboard() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) throw new IllegalStateException("Scoreboards are not available");
        board = manager.getNewScoreboard();
        objective = board.registerNewObjective("queue", "dummy", ChatColor.GOLD + "" + ChatColor.BOLD + "MINIGAME");
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }

    Scoreboard board() {
        return board;
    }

    void update(String map, int players, int minPlayers, int maxPlayers, boolean available, int remaining) {
        entries.forEach(board::resetScores);
        entries.clear();
        add(ChatColor.YELLOW + "Map: " + ChatColor.GREEN + map, 4);
        add(ChatColor.YELLOW + "Players: " + ChatColor.GREEN + players + "/" + maxPlayers, 3);
        if (players < minPlayers) {
            add(ChatColor.GRAY + "Waiting for players...", 2);
            add(ChatColor.GRAY + "Need " + (minPlayers - players) + " more", 1);
        } else if (!available) {
            add(ChatColor.GRAY + "Waiting for a game...", 2);
        } else {
            add(ChatColor.YELLOW + "Starting in: " + ChatColor.GREEN + remaining + "s", 2);
        }
    }

    private void add(String line, int position) {
        objective.getScore(line).setScore(position);
        entries.add(line);
    }
}
