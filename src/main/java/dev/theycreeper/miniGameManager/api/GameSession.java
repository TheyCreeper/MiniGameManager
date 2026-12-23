package dev.theycreeper.miniGameManager.api;

import org.bukkit.World;

import java.util.List;
import java.util.UUID;

/** Information for one game instance. Players are an immutable start-time snapshot. */
public interface GameSession {
    UUID id();

    String gameId();

    String mapName();

    World world();

    List<UUID> players();

    /** Report completion after game-specific cleanup; safe to call more than once. */
    void finish();
}
