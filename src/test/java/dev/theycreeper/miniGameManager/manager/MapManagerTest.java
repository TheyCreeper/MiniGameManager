package dev.theycreeper.miniGameManager.manager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.World;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MapManagerTest {
    @Test
    void unloadsAndDeletesOnlyTheCopiedWorld(@TempDir Path tempDir) throws IOException {
        Path copies = tempDir.resolve("dimensions/minecraft/destinationmap/example");
        Path copy = copies.resolve(UUID.randomUUID() + "_0");
        Path origin = tempDir.resolve("dimensions/minecraft/originmap/example/map");
        Files.createDirectories(copy.resolve("region"));
        Files.createDirectories(origin);
        Files.writeString(copy.resolve("region/data"), "copy");
        World world = mock(World.class);
        Server server = mock(Server.class);
        when(server.getLevelDirectory()).thenReturn(tempDir);
        when(world.getWorldPath()).thenReturn(copy);
        when(world.getPlayers()).thenReturn(List.of());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            bukkit.when(() -> Bukkit.unloadWorld(world, false)).thenReturn(true);
            MapManager manager = MapManager.getInstance();
            manager.deleteCopiedWorld("example", world);
            manager.shutdown();
            assertFalse(Files.exists(copy));
            assertTrue(Files.exists(origin));
        }
    }

    @Test
    void refusesToDeleteAnOriginOrOccupiedWorld(@TempDir Path tempDir) {
        World world = mock(World.class);
        Server server = mock(Server.class);
        when(server.getLevelDirectory()).thenReturn(tempDir);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            MapManager manager = MapManager.getInstance();
            when(world.getWorldPath()).thenReturn(tempDir.resolve("originmap/example/" + UUID.randomUUID()));
            assertThrows(IllegalStateException.class, () -> manager.deleteCopiedWorld("example", world));
            when(world.getWorldPath()).thenReturn(tempDir.resolve("dimensions/minecraft/destinationmap/example/"
                    + UUID.randomUUID() + "_0"));
            when(world.getPlayers()).thenReturn(List.of(mock(org.bukkit.entity.Player.class)));
            assertThrows(IllegalStateException.class, () -> manager.deleteCopiedWorld("example", world));
            bukkit.verify(() -> Bukkit.unloadWorld(any(World.class), eq(false)), never());
            manager.shutdown();
        }
    }

    @Test
    void copiesWorldWithoutDuplicatingPaperWorldIdentity(@TempDir Path tempDir) throws IOException {
        Path source = tempDir.resolve("source");
        Path metadata = source.resolve("data/paper/metadata.dat");
        Path persistentData = source.resolve("data/paper/persistent_data_container.dat");
        Path region = source.resolve("region/r.0.0.mca");
        Path otherMetadata = source.resolve("data/other/metadata.dat");
        Files.createDirectories(metadata.getParent());
        Files.createDirectories(region.getParent());
        Files.createDirectories(otherMetadata.getParent());
        Files.writeString(metadata, "world identity");
        Files.writeString(persistentData, "persistent data");
        Files.writeString(region, "map data");
        Files.writeString(otherMetadata, "other metadata");

        Path destination = tempDir.resolve("copy");
        MapManager.copyDirectory(source, destination);

        assertTrue(Files.exists(metadata));
        assertFalse(Files.exists(destination.resolve("data/paper/metadata.dat")));
        assertEquals("persistent data", Files.readString(destination.resolve("data/paper/persistent_data_container.dat")));
        assertEquals("map data", Files.readString(destination.resolve("region/r.0.0.mca")));
        assertEquals("other metadata", Files.readString(destination.resolve("data/other/metadata.dat")));
    }
}
