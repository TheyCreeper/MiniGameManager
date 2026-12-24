package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.models.EmptyWorldGenerator;
import dev.theycreeper.miniGameManager.MiniGameManager;
import org.bukkit.*;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.stream.Stream;

public class MapManager {
    private static MapManager instance;
    private final ExecutorService cleanup = Executors.newSingleThreadExecutor();

    private MapManager() {
    }

    public static MapManager getInstance() {
        if (instance == null) instance = new MapManager();
        return instance;
    }

    private void addGameFolder(String folderName) {
        File gameFolder = new File("originMap/" + folderName.trim());
        gameFolder.mkdirs();
    }

    public World addMapToGame(String gameName) {
        File parentDir = new File("originMap/" + gameName);
        if (!parentDir.exists()) {
            parentDir.mkdirs();
        }

        UUID mapName = UUID.randomUUID();
        String fullWorldPath = "originMap/" + gameName + "/" + mapName;
        WorldCreator creator = new WorldCreator(fullWorldPath);
        creator.type(WorldType.FLAT);
        creator.generator(new EmptyWorldGenerator());

        World world = creator.createWorld();
        if (world != null) {
            world.getBlockAt(0, 64, 0).setType(Material.BEDROCK);
            world.setSpawnLocation(0, 65, 0);
        }

        return world;
    }

    public String CopyMap(String mapName, String gameName) {
        String worldName = "originMap/" + gameName + "/" + mapName;
        World world = Bukkit.getWorld(worldName);
        Path dimensionsRoot = Bukkit.getServer().getLevelDirectory().resolve("dimensions");
        Path source = world != null
                ? world.getWorldPath()
                : dimensionPath(dimensionsRoot, worldName);
        Path destinationDirectory = dimensionPath(dimensionsRoot, "destinationMap/" + gameName);

        try {
            if (!Files.isDirectory(source)) {
                throw new IOException("Map folder not found: " + source);
            }
            if (world != null) {
                world.save();
            }

            Files.createDirectories(destinationDirectory);
            String copiedName = nextCopyName(destinationDirectory, mapName);
            Path destination = destinationDirectory.resolve(copiedName);
            copyDirectory(source, destination);
            return destination.toString();
        } catch (IOException | UncheckedIOException e) {
            throw new IllegalStateException("Failed to copy map " + worldName, e);
        }
    }

    private static Path dimensionPath(Path dimensionsRoot, String worldName) {
        Path namespaceRoot = dimensionsRoot.resolve("minecraft").normalize();
        Path path = namespaceRoot.resolve(worldName.toLowerCase(Locale.ROOT).replace(' ', '_')).normalize();
        if (!path.startsWith(namespaceRoot)) {
            throw new IllegalArgumentException("Invalid world path: " + worldName);
        }
        return path;
    }

    private static String nextCopyName(Path destinationDirectory, String mapName) throws IOException {
        String prefix = mapName + "_";
        try (Stream<Path> paths = Files.list(destinationDirectory)) {
            int highest = paths
                    .filter(Files::isDirectory)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(prefix) && name.substring(prefix.length()).matches("\\d+"))
                    .mapToInt(name -> Integer.parseInt(name.substring(prefix.length())))
                    .max()
                    .orElse(-1);
            return prefix + (highest + 1);
        }
    }

    static void copyDirectory(Path source, Path destination) throws IOException {
        // Paper assigns a new world UUID when this metadata is absent.
        Path worldMetadata = source.resolve("data/paper/metadata.dat");
        try (Stream<Path> paths = Files.walk(source)) {
            paths.filter(path -> !path.equals(worldMetadata)).forEach(path -> {
                Path target = destination.resolve(source.relativize(path));
                try {
                    if (Files.isDirectory(path)) {
                        Files.createDirectories(target);
                    } else {
                        Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
                    }

                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }

    public void deleteCopiedWorld(String gameId, World world) {
        Path root = dimensionPath(Bukkit.getServer().getLevelDirectory().resolve("dimensions"),
                "destinationMap/" + gameId).toAbsolutePath().normalize();
        Path directory = world.getWorldPath().toAbsolutePath().normalize();
        if (!root.equals(directory.getParent())
                || !directory.getFileName().toString().matches("[0-9a-fA-F-]{36}_\\d+")) {
            throw new IllegalStateException("Refusing to delete unexpected world directory: " + directory);
        }
        if (!world.getPlayers().isEmpty() || !Bukkit.unloadWorld(world, false)) {
            throw new IllegalStateException("Could not unload copied world " + directory);
        }
        cleanup.execute(() -> {
            try {
                deleteDirectory(directory);
            } catch (IOException | RuntimeException e) {
                MiniGameManager.getInstance().getLogger().log(Level.SEVERE,
                        "Could not delete copied world " + directory, e);
            }
        });
    }

    static void deleteDirectory(Path directory) throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    public void shutdown() {
        cleanup.shutdown();
        try {
            if (!cleanup.awaitTermination(30, TimeUnit.SECONDS)) {
                MiniGameManager.getInstance().getLogger().warning("Copied world cleanup is still running");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            MiniGameManager.getInstance().getLogger().log(Level.WARNING, "Interrupted waiting for world cleanup", e);
        }
        instance = null;
    }

    public void moveToGameMap(Player player, String gameName, String mapName) {
        String mapUuid = SQLHandler.getInstance().getMapUuid(gameName, mapName);
        String worldPath = "originMap/" + gameName + "/" + mapUuid;
        moveToGameMap(player, worldPath);
    }

    public void moveToGameMap(Player player, String gameName, UUID mapUuid) {
        String worldPath = "originMap/" + gameName + "/" + mapUuid.toString();
        moveToGameMap(player, worldPath);
    }

    public void moveParyToMap(List<UUID> players, String gameName, String mapUuid) {
        String worldPath = "destinationMap/" + gameName + "/" + mapUuid;
        for (UUID player : players) {
            moveToGameMap(Bukkit.getPlayer(player), worldPath);
        }
    }

    public void moveToGameMap(Player player, String mapName) {
        World world;
        try {
            world = loadGameWorld(mapName);
        } catch (IllegalStateException e) {
            player.sendMessage(e.getMessage());
            return;
        }
        if (world != null) {
            Location spawn = world.getSpawnLocation();
            player.teleport(spawn);
        } else {
            player.sendMessage("Unable to load map: " + mapName);
        }
    }

    public World loadGameWorld(String mapName) {
        World world = Bukkit.getWorld(mapName);

        if (world == null) {
            WorldCreator creator = new WorldCreator(mapName);
            world = Bukkit.getWorld(creator.key());
            if (world == null) {
                Path dimensionsRoot = Bukkit.getServer().getLevelDirectory().resolve("dimensions");
                Path worldFolder = dimensionPath(dimensionsRoot, mapName);
                if (!Files.isDirectory(worldFolder)) {
                    throw new IllegalStateException("Map folder not found: " + worldFolder);
                }

                world = Bukkit.createWorld(creator);
            }
        }
        return world;
    }
}
