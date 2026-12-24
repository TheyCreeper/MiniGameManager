package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.models.GameQueue;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.sql.*;
import java.util.*;

public final class SQLHandler {
    private Connection connection;
    private static SQLHandler instance;

    public SQLHandler() {
        this(() -> dev.theycreeper.partyLib.manager.SQLHandler.getInstance().openConnection());
    }

    SQLHandler(ConnectionProvider connections) {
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

    public static SQLHandler getInstance() {
        if (instance == null) instance = new SQLHandler();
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
            boolean mysql = isMysql(connection);
            String autoIncrement = mysql ? "INT AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";
            String engine = mysql ? " ENGINE=InnoDB" : "";
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_game (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        name VARCHAR(36) NOT NULL
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_origin_map (
                        id VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        name VARCHAR(36) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES mgm_game(uuid)
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_running_game (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        map_uuid VARCHAR(36) NOT NULL,
                        map_variation VARCHAR(4) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES mgm_game(uuid),
                        FOREIGN KEY (map_uuid) REFERENCES mgm_origin_map(id)
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_player_game (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        running_game_uuid VARCHAR(36) NOT NULL,
                        FOREIGN KEY (running_game_uuid) REFERENCES mgm_running_game(uuid)
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_queue (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        game_id VARCHAR(36) NOT NULL,
                        map_uuid VARCHAR(36) NOT NULL,
                        map_variation VARCHAR(4) NOT NULL,
                        FOREIGN KEY (game_id) REFERENCES mgm_game(uuid),
                        FOREIGN KEY (map_uuid) REFERENCES mgm_origin_map(id)
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_player_queue (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        queue_uuid VARCHAR(36) NOT NULL,
                        FOREIGN KEY (queue_uuid) REFERENCES mgm_queue(uuid)
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_player_return (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        world_uuid VARCHAR(36) NOT NULL,
                        x DOUBLE NOT NULL,
                        y DOUBLE NOT NULL,
                        z DOUBLE NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL
                    )""" + engine);
            /// Data saving tables for players
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_player (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        realname TEXT,
                        gamemode TEXT,
                        can_fly BOOLEAN,
                        health DOUBLE,
                        food_level INT
                    )""" + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_inventory_item (
                        id %s,
                        uuid VARCHAR(36) NOT NULL,
                        slot INTEGER NOT NULL,
                        material TEXT NOT NULL,
                        amount INTEGER NOT NULL DEFAULT 1,
                        item_data BLOB NOT NULL,
                        FOREIGN KEY(uuid) REFERENCES mgm_player(uuid)
                    )""".formatted(autoIncrement) + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mgm_player_location (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        world TEXT NOT NULL,
                        x DOUBLE NOT NULL,
                        y DOUBLE NOT NULL,
                        z DOUBLE NOT NULL,
                        yaw DOUBLE NOT NULL,
                        pitch DOUBLE NOT NULL
                    )""" + engine);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize minigame tables", e);
        }
    }

    /// Game methods
    public synchronized void saveReturnLocations(Map<UUID, Location> locations) {
        transact("save player return locations", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO mgm_player_return (player_uuid, world_uuid, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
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
                    "SELECT 1 FROM mgm_player_return WHERE player_uuid = ?")) {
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
                    "SELECT world_uuid, x, y, z, yaw, pitch FROM mgm_player_return WHERE player_uuid = ?")) {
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
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM mgm_player_return WHERE player_uuid = ?")) {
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
                    "INSERT INTO mgm_game (uuid, name) VALUES (?, ?)")) {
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
                            "FROM mgm_game " +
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
                            "FROM mgm_game " +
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
                            "FROM mgm_game")) {
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        nameList.add(row.getString(1));
                    }
                }
            }
            return nameList;
        });
    }

    /// Map methods
    public synchronized String getMapName(UUID id) {
        Objects.requireNonNull(id, "id");
        return transact("get map name", connection -> {
            try (PreparedStatement query = connection.prepareStatement("SELECT name FROM mgm_origin_map WHERE id = ?")) {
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
                    "INSERT INTO mgm_origin_map (id, game_id, name) VALUES (?, ?, ?)")) {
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
                    "UPDATE mgm_origin_map SET name = ? WHERE id = ?")) {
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
                            "FROM mgm_origin_map m " +
                            "JOIN mgm_game g ON m.game_id = g.uuid " +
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
                            "FROM mgm_origin_map " +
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
                            "FROM mgm_origin_map " +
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
                            "FROM mgm_origin_map " +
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

    /// Queue methods
    public synchronized void addNewQueue(UUID queueId, UUID gameId, String mapId) {
        Objects.requireNonNull(queueId, "queueId");
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(mapId, "mapId");
        transact("add queue", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO mgm_queue (uuid, game_id, map_uuid, map_variation) VALUES (?, ?, ?, ?)")) {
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
                    "INSERT INTO mgm_player_queue (player_uuid, queue_uuid) VALUES (?, ?)")) {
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
                    "DELETE FROM mgm_player_queue WHERE queue_uuid = ? AND player_uuid = ?")) {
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
                            "FROM mgm_queue " +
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
                            "FROM mgm_player_queue " +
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

    /// Player data saving
    /// / Get specific player rows and stuff.
    public synchronized GameMode getPlayerGameMode(UUID uuid) {
        return GameMode.valueOf(getPlayerData(uuid, "gamemode"));
    }

    public synchronized Boolean getPlayerCouldFly(UUID uuid) {
        return "1".equals(getPlayerData(uuid, "can_fly"));
    }

    public synchronized Double getPlayerHealth(UUID uuid) {
        return Double.parseDouble(getPlayerData(uuid, "health"));
    }

    public synchronized int getPlayerFoodLevel(UUID uuid) {
        return Integer.parseInt(getPlayerData(uuid, "food_level"));
    }

    private synchronized String getPlayerData(UUID uuid, String rowToGet) {
        Objects.requireNonNull(uuid, "uuid");
        switch (rowToGet) {
            case "gamemode", "can_fly", "health", "food_level" -> { }
            default -> throw new IllegalArgumentException("Invalid player data column: " + rowToGet);
        }
        return transact("retrieve " + rowToGet + " for " + uuid, database -> {
            try (PreparedStatement statement = database.prepareStatement(
                    "SELECT " + rowToGet + " FROM mgm_player WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet row = statement.executeQuery()) {
                    if (!row.next()) throw new SQLException("No stored " + rowToGet + " for " + uuid);
                    String value = row.getString(1);
                    if (value == null) throw new SQLException("No stored " + rowToGet + " for " + uuid);
                    return value;
                }
            }
        });
    }

    public synchronized void setPlayerLocation(UUID uuid, Location location) {
        Objects.requireNonNull(uuid, "Player UUID must not be null");
        validatePlayerLocation(location);
        transact("store location for " + uuid, database -> {
            setPlayerLocation(database, uuid, location);
            return null;
        });
    }

    public synchronized Location getPlayerLocation(UUID uuid) {
        Objects.requireNonNull(uuid, "Player UUID must not be null");
        return transact("retrieve location for " + uuid, database -> {
            try (PreparedStatement statement = database.prepareStatement(
                    "SELECT world, x, y, z, yaw, pitch FROM mgm_player_location WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet row = statement.executeQuery()) {
                    if (row.next()) return readLocation(row, "");
                }
            }
            throw new SQLException("No stored location for " + uuid);
        });
    }

    private void validatePlayerLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            throw new IllegalArgumentException("Player location must have a loaded world");
        }
        location.checkFinite();
    }

    private void setPlayerLocation(Connection database, UUID uuid, Location location) throws SQLException {
        String sql = isMysql(database) ?
                "INSERT INTO mgm_player_location (uuid, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world = VALUES(world), x = VALUES(x), y = VALUES(y), z = VALUES(z), yaw = VALUES(yaw), pitch = VALUES(pitch)" :
                "INSERT INTO mgm_player_location (uuid, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch";
        try (PreparedStatement statement = database.prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, location.getWorld().getUID().toString());
            statement.setDouble(3, location.getX());
            statement.setDouble(4, location.getY());
            statement.setDouble(5, location.getZ());
            statement.setFloat(6, location.getYaw());
            statement.setFloat(7, location.getPitch());
            statement.executeUpdate();
        }
    }

    private Location readLocation(ResultSet row, String prefix) throws SQLException {
        String worldId = row.getString(prefix + "world");
        if (worldId == null) throw new IllegalStateException("Stored location has no world");
        UUID worldUuid;
        try {
            worldUuid = UUID.fromString(worldId);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Stored location has invalid world UUID: " + worldId, e);
        }
        World world = Bukkit.getWorld(worldUuid);
        if (world == null) throw new IllegalStateException("World is not loaded: " + worldUuid);
        return new Location(world, row.getDouble(prefix + "x"), row.getDouble(prefix + "y"),
                row.getDouble(prefix + "z"), row.getFloat(prefix + "yaw"), row.getFloat(prefix + "pitch"));
    }

    private boolean isMysql(Connection database) throws SQLException {
        String product = database.getMetaData().getDatabaseProductName();
        if ("MySQL".equalsIgnoreCase(product) || "MariaDB".equalsIgnoreCase(product)) return true;
        if ("SQLite".equalsIgnoreCase(product)) return false;
        throw new SQLException("Unsupported database: " + product);
    }

    public synchronized Inventory getStoredInventory(UUID uuid) {
        Objects.requireNonNull(uuid, "uuid");
        return transact("retrieve inventory for " + uuid, database -> {
            Inventory inventory = Bukkit.createInventory(null, 45);
            String query = "SELECT slot, item_data FROM mgm_inventory_item WHERE uuid = ? ORDER BY slot";
            try (PreparedStatement statement = database.prepareStatement(query)) {
                statement.setString(1, uuid.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        int slot = resultSet.getInt("slot");
                        if (slot < 0 || slot >= inventory.getSize()) {
                            throw new SQLException("Stored inventory contains invalid slot " + slot);
                        }
                        inventory.setItem(slot, ItemStack.deserializeBytes(resultSet.getBytes("item_data")));
                    }
                }
            }
            return inventory;
        });
    }

    public synchronized void storeInventory(Player player) {
        Objects.requireNonNull(player, "player");
        UUID uuid = player.getUniqueId();
        Location location = player.getLocation();
        validatePlayerLocation(location);
        transact("store inventory for " + uuid, database -> {
            String ensurePlayerSql = isMysql(database) ?
                    "INSERT INTO mgm_player (uuid, realname, gamemode, can_fly, health, food_level) VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE realname = VALUES(realname), gamemode = VALUES(gamemode)" :
                    "INSERT INTO mgm_player (uuid, realname, gamemode, can_fly, health, food_level) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET realname = excluded.realname, gamemode = excluded.gamemode";
            try (PreparedStatement ensurePlayer = database.prepareStatement(ensurePlayerSql); PreparedStatement deleteInventory = database.prepareStatement("DELETE FROM mgm_inventory_item WHERE uuid = ?"); PreparedStatement insertItem = database.prepareStatement("INSERT INTO mgm_inventory_item (uuid, slot, material, amount, item_data) VALUES (?, ?, ?, ?, ?)")) {
                ensurePlayer.setString(1, uuid.toString());
                ensurePlayer.setString(2, player.getName());
                ensurePlayer.setString(3, player.getGameMode().name());
                ensurePlayer.setInt(4, player.getAllowFlight() ? 1 : 0);
                ensurePlayer.setDouble(5, player.getHealth());
                ensurePlayer.setInt(6, player.getFoodLevel());
                ensurePlayer.executeUpdate();
                setPlayerLocation(database, uuid, location);

                deleteInventory.setString(1, uuid.toString());
                deleteInventory.executeUpdate();

                for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
                    ItemStack item = player.getInventory().getItem(slot);
                    if (item == null || item.isEmpty()) {
                        continue;
                    }

                    insertItem.setString(1, uuid.toString());
                    insertItem.setInt(2, slot);
                    insertItem.setString(3, item.getType().name());
                    insertItem.setInt(4, item.getAmount());
                    insertItem.setBytes(5, item.serializeAsBytes());
                    insertItem.addBatch();
                }
                insertItem.executeBatch();
            }
            return null;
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

}
