package dev.theycreeper.miniGameManager.models;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class GameQueue {
    private UUID queueUuid;
    private List<UUID> queuedPlayers = new ArrayList<>();
    private UUID gameUuid;
    private String mapName;

    public GameQueue(String queueUuid, List<UUID> queuedPlayers, String gameUuid, String mapUuid) {
        this.queueUuid = UUID.fromString(queueUuid);
        this.queuedPlayers = queuedPlayers;
        this.gameUuid = UUID.fromString(gameUuid);
        this.mapName = mapUuid;
    }
    public UUID getQueueUuid() {
        return queueUuid;
    }
    public int getQueuedCount() {
        return queuedPlayers.size();
    }
    public UUID getGameUuid() {
        return gameUuid;
    }
    public String getMapName() {
        return mapName;
    }
}
