package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.models.GameQueue;
import dev.theycreeper.miniGameManager.utils.ConfigHandler;
import org.bukkit.entity.Player;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

public final class MiniGameRepository {
    private Connection connection;
    private static MiniGameRepository instance;

    public MiniGameRepository() {
        this(MiniGameRepository::openConnection);
    }

    MiniGameRepository(ConnectionProvider connections) {
        try {
            connection = connections.get();
            init();
        } catch (SQLException | RuntimeException e) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException closeError) {
                    e.addSuppressed(closeError);
                }
            }
            throw new IllegalStateException("Failed to initialize the minigame database", e);
        }
    }

    public static MiniGameRepository getInstance() {
        if (instance == null) instance = new MiniGameRepository();
        return instance;
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection get() throws SQLException;
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(Connection connection) throws SQLException;
    }

    public synchronized void init() {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS game (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        name VARCHAR(36) NOT NULL
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS origin_map (
                        id VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        name VARCHAR(36) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES game(uuid)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS running_game (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        map_uuid VARCHAR(36) NOT NULL,
                        map_variation VARCHAR(4) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES game(uuid),
                        FOREIGN KEY (map_uuid) REFERENCES origin_map(id)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_game (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        running_game_uuid VARCHAR(36) NOT NULL,
                        FOREIGN KEY (running_game_uuid) REFERENCES running_game(uuid)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS queue (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        map_uuid VARCHAR(36) NOT NULL,
                        map_variation VARCHAR(4) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES game(uuid),
                        FOREIGN KEY (map_uuid) REFERENCES origin_map(id)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_queue (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        queue_uuid VARCHAR(36) NOT NULL,
                        FOREIGN KEY (queue_uuid) REFERENCES queue(uuid)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_return (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        world_uuid VARCHAR(36) NOT NULL,
                        x DOUBLE NOT NULL,
                        y DOUBLE NOT NULL,
                        z DOUBLE NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL
                    )""");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize minigame tables", e);
        }
    }

    // Game methods
    public synchronized void saveReturnLocations(Map<UUID, Location> locations) {
        transact("save player return locations", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO player_return (player_uuid, world_uuid, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                for (Map.Entry<UUID, Location> entry : locations.entrySet()) {
                    Location location = entry.getValue();
                    World world = Objects.requireNonNull(location.getWorld(), "return world");
                    insert.setString(1, entry.getKey().toString());
                    insert.setString(2, world.getUID().toString());
                    insert.setDouble(3, location.getX());
                    insert.setDouble(4, location.getY());
                    insert.setDouble(5, location.getZ());
                    insert.setFloat(6, location.getYaw());
                    insert.setFloat(7, location.getPitch());
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return null;
        });
    }

    public synchronized boolean hasReturnLocation(UUID playerId) {
        return transact("check player return location", connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT 1 FROM player_return WHERE player_uuid = ?")) {
                query.setString(1, playerId.toString());
                try (ResultSet row = query.executeQuery()) {
                    return row.next();
                }
            }
        });
    }

    public synchronized Location getReturnLocation(UUID playerId) {
        return transact("get player return location", connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT world_uuid, x, y, z, yaw, pitch FROM player_return WHERE player_uuid = ?")) {
                query.setString(1, playerId.toString());
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) return null;
                    UUID worldId = UUID.fromString(row.getString(1));
                    World world = Bukkit.getWorld(worldId);
                    if (world == null) throw new IllegalStateException("Return world is not loaded: " + worldId);
                    return new Location(world, row.getDouble(2), row.getDouble(3), row.getDouble(4),
                            row.getFloat(5), row.getFloat(6));
                }
            }
        });
    }

    public synchronized void removeReturnLocation(UUID playerId) {
        transact("remove player return location", connection -> {
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM player_return WHERE player_uuid = ?")) {
                delete.setString(1, playerId.toString());
                delete.executeUpdate();
            }
            return null;
        });
    }

    public synchronized void addGame(String name) {
        Objects.requireNonNull(name, "name");
        UUID id = UUID.randomUUID();
        transact("add game", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO game (uuid, name) VALUES (?, ?)")) {
                insert.setString(1, id.toString());
                insert.setString(2, name);
                insert.executeUpdate();
            }
            return null;
        });
    }

    public synchronized String getGameUuid(String name) {
        Objects.requireNonNull(name, "name");
        return transact("get map name from uuid", connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT uuid " +
                            "FROM game " +
                            "WHERE name = ?")) {
                query.setString(1, name);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Game does not exist: " + name);
                    return row.getString(1);
                }
            }
        });
    }

    public synchronized String getGameName(String uuid) {
        Objects.requireNonNull(uuid, "uuid");
        return transact("get map name from uuid", connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT name " +
                            "FROM game " +
                            "WHERE uuid = ?")) {
                query.setString(1, uuid);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Game does not exist: " + uuid);
                    return row.getString(1);
                }
            }
        });
    }

    public synchronized List<String> getAllGameNames() {
        return transact("get all game names", connection -> {
            List<String> nameList = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT name " +
                            "FROM game")) {
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        nameList.add(row.getString(1));
                    }
                }
            }
            return nameList;
        });
    }

    // Map methods
    public synchronized String getMapName(UUID id) {
        Objects.requireNonNull(id, "id");
        return transact("get map name", connection -> {
            try (PreparedStatement query = connection.prepareStatement("SELECT name FROM origin_map WHERE id = ?")) {
                query.setString(1, id.toString());
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Map does not exist: " + id);
                    return row.getString(1);
                }
            }
        });
    }

    public synchronized void addNewMap(UUID mapUuid, UUID gameId, String name) {
        Objects.requireNonNull(gameId, "game_id");
        transact("create origin_map", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO origin_map (id, game_id, name) VALUES (?, ?, ?)")) {
                insert.setString(1, mapUuid.toString());
                insert.setString(2, gameId.toString());
                insert.setString(3, name);
                insert.executeUpdate();
            }
            return null;
        });
    }

    public synchronized void renameMap(String name, UUID id) {
        Objects.requireNonNull(name, "name");
        transact("add game", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "UPDATE origin_map SET name = ? WHERE id = ?")) {
                insert.setString(1, name);
                insert.setString(2, id.toString());
                insert.executeUpdate();
            }
            return null;
        });
    }

    public synchronized String getMapPath(UUID id) {
        Objects.requireNonNull(id, "id");
        return transact("get map path", connection -> {
            String mapName;
            String gameName;
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT g.name, m.name " +
                            "FROM origin_map m " +
                            "JOIN game g ON m.game_id = g.uuid " +
                            "WHERE m.id = ?")) {
                query.setString(1, id.toString());
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Map does not exist: " + id);
                    gameName = row.getString(1);
                    mapName = row.getString(2);
                }
            }
            return gameName + "/" + mapName;
        });
    }

    public @Nullable String getMapUuid(String gameName, String mapName) {
        return transact("get all map names", connection -> {
            String gameUuid = getGameUuid(gameName);
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT id " +
                            "FROM origin_map " +
                            "WHERE game_id = ? AND name = ?")) {
                query.setString(1, gameUuid);
                query.setString(2, mapName);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Map does not exist: " + mapName);
                    return row.getString(1);
                }
            }
        });
    }

    public @Nullable List<String> getAllMapNames(String gameName) {
        return transact("get all map names", connection -> {
            List<String> mapList = new ArrayList<>();
            String gameUuid = getGameUuid(gameName);
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT name " +
                            "FROM origin_map " +
                            "WHERE game_id = ?")) {
                query.setString(1, gameUuid);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        mapList.add(row.getString(1));
                    }
                }
            }
            return mapList;
        });
    }

    public @Nullable List<String> getAllMapUuid(String gameName) {
        return transact("get all map names", connection -> {
            List<String> mapList = new ArrayList<>();
            String gameUuid = getGameUuid(gameName);
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT id " +
                            "FROM origin_map " +
                            "WHERE game_id = ?")) {
                query.setString(1, gameUuid);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        mapList.add(row.getString(1));
                    }
                }
            }
            return mapList;
        });
    }

    // Queue methods
    public synchronized void addNewQueue(UUID queueId, UUID gameId, String mapId) {
        Objects.requireNonNull(queueId, "queueId");
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(mapId, "mapId");
        transact("add queue", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO queue (uuid, game_id, map_uuid, map_variation) VALUES (?, ?, ?, ?)")) {
                insert.setString(1, queueId.toString());
                insert.setString(2, gameId.toString());

                String mapUuid = Arrays.stream(mapId.split("_")).toList().getFirst();
                String mapVariation = Arrays.stream(mapId.split("_")).toList().getLast();
                insert.setString(3, mapUuid);
                insert.setString(4, mapVariation);
                insert.executeUpdate();
            }
            return null;
        });
    }

    public synchronized void addPlayerQueue(List<UUID> players, UUID queueUuid) {
        Objects.requireNonNull(players, "players");
        transact("add players to queue", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO player_queue (player_uuid, queue_uuid) VALUES (?, ?)")) {
                insert.setString(2, queueUuid.toString());
                for (UUID id : players) {
                    insert.setString(1, id.toString());
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return null;
        });
    }

    public synchronized void removePlayerQueue(List<UUID> players, UUID queueUuid) {
        Objects.requireNonNull(players, "players");
        transact("add game", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "DELETE FROM player_queue WHERE queue_uuid = ? AND player_uuid = ?")) {
                insert.setString(1, queueUuid.toString());
                for (UUID id : players) {
                    insert.setString(2, id.toString());
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return null;
        });
    }

    public synchronized @Nullable List<GameQueue> getAllQueueForGame(String gameName) {
        return transact("get all available queues for the given game", connection -> {
            List<GameQueue> queueList = new ArrayList<>();
            String gameUuid = getGameUuid(gameName);
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT * " +
                            "FROM queue " +
                            "WHERE game_id = ?")) {
                query.setString(1, gameUuid);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        List<UUID> playerList = getQueuedPlayersForQueue(row.getString(1));
                        queueList.add(new GameQueue(row.getString(1), playerList, row.getString(2), row.getString(3) + "_" + row.getString(4)));
                    }
                }
            }
            return queueList;
        });
    }

    public synchronized @Nullable List<UUID> getQueuedPlayersForQueue(String queueUuid) {
        return transact("get all available queues for the given game", connection -> {
            List<UUID> playerList = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT player_uuid " +
                            "FROM player_queue " +
                            "WHERE queue_uuid = ?")) {
                query.setString(1, queueUuid);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        playerList.add(UUID.fromString(row.getString(1)));
                    }
                }
            }
            return playerList;
        });
    }

    private <T> T transact(String description, Operation<T> operation) {
        try {
            boolean autoCommit = connection.getAutoCommit();
            Savepoint savepoint = null;
            if (autoCommit) connection.setAutoCommit(false);
            else savepoint = connection.setSavepoint();
            T result;
            try {
                result = operation.run(connection);
                if (autoCommit) connection.commit();
                else connection.releaseSavepoint(savepoint);
            } catch (SQLException | RuntimeException e) {
                try {
                    if (autoCommit) connection.rollback();
                    else connection.rollback(savepoint);
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                if (autoCommit) connection.setAutoCommit(true);
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to " + description, e);
        }
    }

    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) connection.close();
        if (instance == this) instance = null;
    }

    private static Connection openConnection() throws SQLException {
        if (ConfigHandler.getInstance().isUsingMysql()) {
            return DriverManager.getConnection(
                    "jdbc:mysql://" + ConfigHandler.getInstance().getIp() + "/" + ConfigHandler.getInstance().getName(),
                    ConfigHandler.getInstance().getUsername(), ConfigHandler.getInstance().getPassword());
        }

        Path dataFolder = MiniGameManager.getInstance().getDataFolder().toPath();
        try {
            Files.createDirectories(dataFolder);
        } catch (IOException e) {
            throw new SQLException("Failed to create the plugin data folder", e);
        }
        return DriverManager.getConnection("jdbc:sqlite:" + dataFolder.resolve("parties.db"));
    }
}
