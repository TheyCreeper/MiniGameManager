package dev.theycreeper.miniGameManager.api;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * A game registered with MiniGameManager. All methods run on the server thread.
 * A failed start must undo any game-specific changes before throwing.
 */
public interface MiniGameProvider {
    String id();

    int minPlayers();

    int maxPlayers();

    /** Whether another session can start now. */
    boolean isAvailable();

    /** Lobby spawn in the copied map. By default, use the world's spawn. */
    default Location queueSpawn(String mapName, World world) {
        return world.getSpawnLocation();
    }

    /** Start immediately; MiniGameManager has already run the countdown. */
    void start(GameSession session);

    /** Whether individual players can leave a running session. */
    default boolean canRemovePlayer() {
        return false;
    }

    /** Restore game-specific state and remove a player from a running session. */
    default void removePlayer(GameSession session, Player player) {
        throw new UnsupportedOperationException("This game cannot remove individual players");
    }

    /** Stop a session, including any partially started session. */
    void stop(GameSession session);
}
