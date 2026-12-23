package dev.theycreeper.miniGameManager.manager;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class QueueScoreboardTest {
    @Test
    void updatesMapPlayerCountAndQueueStateWithoutStaleLines() {
        ScoreboardManager manager = mock(ScoreboardManager.class);
        Scoreboard board = mock(Scoreboard.class);
        Objective objective = mock(Objective.class);
        when(manager.getNewScoreboard()).thenReturn(board);
        when(board.registerNewObjective(eq("queue"), eq("dummy"), anyString())).thenReturn(objective);
        when(objective.getScore(anyString())).thenAnswer(ignored -> mock(Score.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScoreboardManager).thenReturn(manager);
            QueueScoreboard scoreboard = new QueueScoreboard();
            scoreboard.update("house", 1, 2, 16, true, 15);
            verify(objective).getScore(ChatColor.YELLOW + "Map: " + ChatColor.GREEN + "house");
            verify(objective).getScore(ChatColor.YELLOW + "Players: " + ChatColor.GREEN + "1/16");
            verify(objective).getScore(ChatColor.GRAY + "Need 1 more");
            scoreboard.update("house", 2, 2, 16, true, 15);
            verify(board).resetScores(ChatColor.GRAY + "Need 1 more");
            verify(objective).getScore(ChatColor.YELLOW + "Starting in: " + ChatColor.GREEN + "15s");
            scoreboard.update("house", 2, 2, 16, false, 15);
            verify(board).resetScores(ChatColor.YELLOW + "Starting in: " + ChatColor.GREEN + "15s");
            verify(objective).getScore(ChatColor.GRAY + "Waiting for a game...");
        }
    }
}
