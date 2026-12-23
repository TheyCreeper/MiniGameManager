package dev.theycreeper.miniGameManager.manager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MapManagerTest {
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
