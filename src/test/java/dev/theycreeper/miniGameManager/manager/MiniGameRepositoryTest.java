package dev.theycreeper.miniGameManager.manager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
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
    void persistsReturnLocationsAndRollsBackConflictingBatches() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        MiniGameRepository repository = new MiniGameRepository(() -> connection);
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
        MiniGameRepository repository = new MiniGameRepository(() -> connection);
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
        MiniGameRepository repository = new MiniGameRepository(() -> connection);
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
        MiniGameRepository repository = new MiniGameRepository(() -> connection);
        try {
            try (var tables = connection.getMetaData().getTables(null, null, "game", null)) {
                assertTrue(tables.next());
            }
            try (var tables = connection.getMetaData().getTables(null, null, "origin_map", null)) {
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
                () -> new MiniGameRepository(() -> failingConnection));
        assertTrue(error.getCause().getCause() instanceof SQLException);
        assertTrue(connection.isClosed());
    }

    @Test
    void reportsConnectionFailure() {
        SQLException failure = new SQLException("connection failure");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new MiniGameRepository(() -> { throw failure; }));
        assertSame(failure, error.getCause());
    }
}
