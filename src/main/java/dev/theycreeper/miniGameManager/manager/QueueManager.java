package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.models.GameQueue;
import dev.theycreeper.partyLib.PartyLib;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class QueueManager {
    private static QueueManager instance;

    private QueueManager() {
    }

    public static QueueManager getInstance() {
        if (instance == null) instance = new QueueManager();
        return instance;
    }

    // Workflow:
    // 1. Get all the queues of the game you wanna play
    // 2. Get all the party members
    // 3. Check which queue has enough room for the full party
    // 4. Queue up those players and send them to the world
    public void QueuePlayers(UUID executor, String gameName) {
        if (PartyLib.getInstance().getMembers(executor).isPresent()) {
            List<UUID> partyList = PartyLib.getInstance().getMembers(executor).get();
            GameQueue validQueue = FindValidQueue(gameName, partyList);
            if (validQueue == null) {
                // Move the entire party to the lobby
                String mapName = MapManager.getInstance().CopyMap(getRandomMap(MiniGameRepository.getInstance().getAllMapUuid(gameName)), gameName);
                mapName = Arrays.stream(mapName.split("/")).toList().getLast();
                validQueue = new GameQueue(UUID.randomUUID().toString(), partyList, MiniGameRepository.getInstance().getGameUuid(gameName), mapName);
                MiniGameRepository.getInstance().addNewQueue(validQueue.getQueueUuid(), validQueue.getGameUuid(), validQueue.getMapName());
            }
            MapManager.getInstance().moveParyToMap(partyList, gameName, validQueue.getMapName());
        } else {
            // do smt idk
            return;
        }
    }

    private GameQueue FindValidQueue(String gameName, List<UUID> partyList) {
        List<GameQueue> gameQueues = MiniGameRepository.getInstance().getAllQueueForGame(gameName);
        for (GameQueue queue : gameQueues) {
            if (queue.getQueuedCount() + partyList.size() <= 16) {
                MiniGameRepository.getInstance().addPlayerQueue(partyList, queue.getQueueUuid());
                return queue;
            }
        }
        return null;
    }

    private String getRandomMap(List<String> mapList) {
        if (mapList == null || mapList.isEmpty()) {
            return null; // Or throw an IllegalArgumentException
        }

        int randomIndex = ThreadLocalRandom.current().nextInt(mapList.size());
        return mapList.get(randomIndex);
    }
}
