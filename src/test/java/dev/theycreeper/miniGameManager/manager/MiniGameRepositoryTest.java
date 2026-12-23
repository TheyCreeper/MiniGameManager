package dev.theycreeper.miniGameManager.manager;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MiniGameRepositoryTest {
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
