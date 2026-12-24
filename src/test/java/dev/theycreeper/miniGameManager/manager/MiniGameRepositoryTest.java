package dev.theycreeper.miniGameManager.manager;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniGameRepositoryTest {
    @Test
    void storesTheLatestGamemodeForExistingPlayers() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID worldId = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        UUID uuid = UUID.randomUUID();
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        Location first = new Location(world, -3.25, 70.5, 6, 90, -15);
        Location second = new Location(world, 10, 64, -2, 20, 5);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("player");
        when(player.getInventory()).thenReturn(inventory);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE, GameMode.SURVIVAL);
        when(player.getLocation()).thenReturn(first, second);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            repository.storeInventory(player);
            assertEquals(GameMode.CREATIVE, repository.getPlayerGameMode(uuid));
            assertEquals(first, repository.getPlayerLocation(uuid));
            repository.storeInventory(player);
            assertEquals(GameMode.SURVIVAL, repository.getPlayerGameMode(uuid));
            assertEquals(second, repository.getPlayerLocation(uuid));
        } finally {
            repository.close();
        }
    }

    @Test
    void playerLocationsCanBeSetAndRetrievedByUuid() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID uuid = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID worldId = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        Location first = new Location(world, -1.25, 72.5, 3.75, 35, -12);
        Location second = new Location(world, 4, 5, 6, -90, 30);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            assertThrows(IllegalStateException.class, () -> repository.getPlayerLocation(uuid));
            repository.setPlayerLocation(uuid, first);
            repository.setPlayerLocation(other, second);
            repository.setPlayerLocation(uuid, second);
            assertEquals(second, repository.getPlayerLocation(uuid));
            assertEquals(second, repository.getPlayerLocation(other));
            assertThrows(IllegalArgumentException.class,
                    () -> repository.setPlayerLocation(uuid, new Location(world, Double.NaN, 1, 2)));
            assertEquals(second, repository.getPlayerLocation(uuid));
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(null);
            assertThrows(IllegalStateException.class, () -> repository.getPlayerLocation(uuid));
        } finally {
            repository.close();
        }
    }

    @Test
    void inventoryFailureRollsBackLocationAndGamemode() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID worldId = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        ItemStack item = mock(ItemStack.class);
        UUID uuid = UUID.randomUUID();
        Location first = new Location(world, 1, 2, 3);
        Location second = new Location(world, 8, 9, 10);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("player");
        when(player.getInventory()).thenReturn(inventory);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL, GameMode.CREATIVE);
        when(player.getLocation()).thenReturn(first, second);
        when(inventory.getSize()).thenReturn(0, 1);
        when(inventory.getItem(0)).thenReturn(item);
        when(item.getType()).thenReturn(Material.GOLD_INGOT);
        when(item.getAmount()).thenReturn(1);
        when(item.serializeAsBytes()).thenReturn(new byte[]{1});
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            repository.storeInventory(player);
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TRIGGER fail_inventory BEFORE INSERT ON mgm_inventory_item BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            }
            assertThrows(IllegalStateException.class, () -> repository.storeInventory(player));
            assertEquals(first, repository.getPlayerLocation(uuid));
            assertEquals(GameMode.SURVIVAL, repository.getPlayerGameMode(uuid));
        } finally {
            repository.close();
        }
    }

    @Test
    void persistsPlayerGamemodeLocationAndInventory() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID playerId = UUID.randomUUID();
        UUID worldId = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        Location location = new Location(world, 10.5, 70.25, -4.75, 135, -20);
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        Inventory storedInventory = mock(Inventory.class);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("TestPlayer");
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        when(player.getLocation()).thenReturn(location);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSize()).thenReturn(45);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            bukkit.when(() -> Bukkit.createInventory(null, 45))
                    .thenReturn(storedInventory);
            repository.storeInventory(player);
            assertEquals(GameMode.CREATIVE, repository.getPlayerGameMode(playerId));
            assertEquals(location, repository.getPlayerLocation(playerId));
            assertNotNull(repository.getStoredInventory(playerId));
        } finally {
            repository.close();
        }
    }

    @Test
    void retrievesStoredPlayerFieldsAndRejectsMissingValues() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID playerId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        try {
            try (var insert = connection.prepareStatement(
                    "INSERT INTO mgm_player (uuid, gamemode, can_fly, health, food_level) VALUES (?, ?, ?, ?, ?)")) {
                insert.setString(1, playerId.toString());
                insert.setString(2, "SURVIVAL");
                insert.setBoolean(3, true);
                insert.setDouble(4, 17.5);
                insert.setInt(5, 13);
                insert.executeUpdate();
            }
            assertEquals(GameMode.SURVIVAL, repository.getPlayerGameMode(playerId));
            assertTrue(repository.getPlayerCouldFly(playerId));
            assertEquals(17.5, repository.getPlayerHealth(playerId));
            assertEquals(13, repository.getPlayerFoodLevel(playerId));
            assertThrows(IllegalStateException.class, () -> repository.getPlayerGameMode(missingId));
            try (var update = connection.prepareStatement("UPDATE mgm_player SET gamemode = NULL WHERE uuid = ?")) {
                update.setString(1, playerId.toString());
                update.executeUpdate();
            }
            assertThrows(IllegalStateException.class, () -> repository.getPlayerGameMode(playerId));
        } finally {
            repository.close();
        }
    }

    @Test
    void persistsReturnLocationsAndRollsBackConflictingBatches() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID worldId = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        Location original = new Location(world, 1.5, 65.25, -3.75, 90, 12);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            repository.saveReturnLocations(Map.of(player, original));
            assertTrue(repository.hasReturnLocation(player));
            assertEquals(original, repository.getReturnLocation(player));
            assertThrows(IllegalStateException.class,
                    () -> repository.saveReturnLocations(Map.of(player, original, other, original)));
            assertFalse(repository.hasReturnLocation(other));
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(null);
            assertThrows(IllegalStateException.class, () -> repository.getReturnLocation(player));
            assertTrue(repository.hasReturnLocation(player));
            repository.removeReturnLocation(player);
            assertFalse(repository.hasReturnLocation(player));
        } finally {
            repository.close();
        }
    }

    @Test
    void retrievesAllGameNames() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        try {
            assertTrue(repository.getAllGameNames().isEmpty());

            repository.addGame("First");
            repository.addGame("Second");

            List<String> names = repository.getAllGameNames();
            assertEquals(2, names.size());
            assertTrue(names.containsAll(List.of("First", "Second")));
        } finally {
            repository.close();
        }
    }

    @Test
    void retrievesMapUuidByGameAndMapName() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        try {
            repository.addGame("First");
            UUID gameUuid = UUID.fromString(repository.getGameUuid("First"));
            UUID firstMapUuid = UUID.randomUUID();
            UUID secondMapUuid = UUID.randomUUID();
            repository.addNewMap(firstMapUuid, gameUuid, "First map");
            repository.addNewMap(secondMapUuid, gameUuid, "Second map");

            assertEquals(firstMapUuid.toString(), repository.getMapUuid("First", "First map"));
            assertEquals(secondMapUuid.toString(), repository.getMapUuid("First", "Second map"));
        } finally {
            repository.close();
        }
    }

    @Test
    void initializesSqliteTables() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        SQLHandler repository = new SQLHandler(() -> connection);
        try {
            try (var tables = connection.getMetaData().getTables(null, null, "mgm_game", null)) {
                assertTrue(tables.next());
            }
            try (var tables = connection.getMetaData().getTables(null, null, "mgm_origin_map", null)) {
                assertTrue(tables.next());
            }
        } finally {
            repository.close();
        }
        assertTrue(connection.isClosed());
    }

    @Test
    void closesConnectionWhenTableInitializationFails() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        Connection failingConnection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("createStatement")) throw new SQLException("schema failure");
                    if (method.getName().equals("close")) {
                        connection.close();
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new SQLHandler(() -> failingConnection));
        assertTrue(error.getCause().getCause() instanceof SQLException);
        assertTrue(connection.isClosed());
    }

    @Test
    void reportsConnectionFailure() {
        SQLException failure = new SQLException("connection failure");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new SQLHandler(() -> { throw failure; }));
        assertSame(failure, error.getCause());
    }
}
