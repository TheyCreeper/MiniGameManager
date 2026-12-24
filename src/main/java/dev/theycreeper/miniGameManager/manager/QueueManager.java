package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.miniGameManager.api.MiniGameProvider;
import dev.theycreeper.partyLib.PartyLib;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

public final class QueueManager implements Listener {
    private final MiniGameManager plugin;
    private final Map<String, Registration> providers = new LinkedHashMap<>();
    private final Map<String, WaitingQueue> queues = new LinkedHashMap<>();
    private final Map<UUID, ActiveSession> sessions = new LinkedHashMap<>();
    private final int countdownSeconds;
    private static QueueManager instance;
    public QueueManager(MiniGameManager plugin) {
        this.plugin = plugin;
        countdownSeconds = plugin.getConfig().getInt("queue-countdown-seconds", 15);
        if (countdownSeconds < 0) throw new IllegalStateException("queue-countdown-seconds must not be negative");
        instance = this;
    }

    public static QueueManager getInstance() {
        if (instance == null) throw new IllegalStateException("QueueManager instance is null, which means there's a pretty serious problem with MiniGameManager or a plugin which uses it.");
        return instance;
    }

    public void register(Plugin owner, MiniGameProvider provider) {
        requireMainThread();
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(provider, "provider");
        String id = Objects.requireNonNull(provider.id(), "game id");
        if (!id.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Invalid game id: " + id);
        if (id.equals("leave")) throw new IllegalArgumentException("Game id 'leave' is reserved");
        if (provider.minPlayers() < 1 || provider.maxPlayers() < provider.minPlayers()) {
            throw new IllegalArgumentException("Invalid player limits for " + id);
        }
        if (providers.putIfAbsent(id, new Registration(owner, provider)) != null) {
            throw new IllegalStateException("Game already registered: " + id);
        }
        plugin.getLogger().info("Registered game " + id + " from " + owner.getName());
    }

    public void unregister(Plugin owner, String gameId) {
        requireMainThread();
        Registration registration = providers.get(gameId);
        if (registration == null) return;
        if (registration.owner() != owner) throw new IllegalArgumentException("Game belongs to another plugin: " + gameId);
        providers.remove(gameId);
        WaitingQueue queue = queues.remove(gameId);
        if (queue != null) {
            tell(queue.players, "The game is no longer available.");
            returnWaitingPlayers(queue);
        }
        for (ActiveSession session : List.copyOf(sessions.values())) {
            if (session.gameId().equals(gameId)) stop(session, registration.provider());
        }
    }

    public void shutdown() {
        for (Map.Entry<String, Registration> entry : List.copyOf(providers.entrySet())) {
            unregister(entry.getValue().owner(), entry.getKey());
        }
    }

    public List<String> registeredGameIds() {
        return List.copyOf(providers.keySet());
    }

    public void queuePlayers(UUID executor, String gameId) {
        requireMainThread();
        Registration registration = providers.get(gameId);
        if (registration == null) throw new IllegalStateException("No plugin registered game: " + gameId);
        if (!SQLHandler.getInstance().getAllGameNames().contains(gameId)) {
            throw new IllegalStateException("Game has not been added: " + gameId);
        }
        List<UUID> members = PartyLib.getInstance().getMembers(executor).orElse(List.of(executor));
        if (members.isEmpty() || new LinkedHashSet<>(members).size() != members.size()) {
            throw new IllegalStateException("The party has invalid members");
        }
        if (members.size() > registration.provider().maxPlayers()) {
            throw new IllegalStateException("The party is too large for this game");
        }
        boolean requeueing = false;
        for (UUID member : members) {
            if (Bukkit.getPlayer(member) == null) throw new IllegalStateException("All party members must be online");
            if (queues.values().stream().anyMatch(waiting -> waiting.players.contains(member))) {
                throw new IllegalStateException("A party member is already queued");
            }
            ActiveSession active = activeSession(member);
            if (active != null) {
                requeueing = true;
                if (!active.departed.contains(member) && !active.removedFromGame.contains(member)) {
                    Registration current = providers.get(active.gameId());
                    if (current == null || !current.provider().canRemovePlayer()) {
                        throw new IllegalStateException("A party member's game does not support leaving early");
                    }
                }
            } else if (SQLHandler.getInstance().hasReturnLocation(member)) {
                throw new IllegalStateException("A party member must return from their previous game first");
            }
        }
        WaitingQueue queue = queues.get(gameId);
        if (queue != null && queue.players.size() + members.size() > registration.provider().maxPlayers()) {
            throw new IllegalStateException("The queue does not have room for the whole party");
        }
        for (UUID member : members) {
            ActiveSession active = activeSession(member);
            if (active != null) releasePlayer(active, Objects.requireNonNull(Bukkit.getPlayer(member)));
        }
        if (requeueing) {
            for (UUID member : members) {
                if (SQLHandler.getInstance().hasReturnLocation(member)) {
                    throw new IllegalStateException("Could not return a party member from their previous game");
                }
            }
        }
        if (queue == null) queue = createQueue(gameId, registration.provider());
        Map<UUID, Location> returns = new LinkedHashMap<>();
        Map<UUID, Scoreboard> scoreboards = new LinkedHashMap<>();
        for (UUID member : members) {
            Player player = Objects.requireNonNull(Bukkit.getPlayer(member), "online player");
            returns.put(member, player.getLocation().clone());
            scoreboards.put(member, player.getScoreboard());
        }
        SQLHandler.getInstance().saveReturnLocations(returns);
        try {
            for (UUID member : members) {
                Player player = Bukkit.getPlayer(member);
                if (player == null || !player.teleport(queue.spawn)) {
                    throw new IllegalStateException("Could not move the party to the game lobby");
                }
                player.setScoreboard(queue.scoreboard.board());
            }
            queue.players.addAll(members);
            queue.returns.putAll(returns);
            queue.previousScoreboards.putAll(scoreboards);
            queues.putIfAbsent(gameId, queue);
            updateScoreboard(queue, registration.provider());
        } catch (RuntimeException e) {
            for (UUID member : members) {
                queue.players.remove(member);
                queue.returns.remove(member);
                queue.previousScoreboards.remove(member);
                Player player = Bukkit.getPlayer(member);
                if (player != null) {
                    restoreScoreboard(player, queue.scoreboard.board(), scoreboards.get(member));
                    returnPlayer(player, returns.get(member));
                }
            }
            if (queue.players.isEmpty()) queues.remove(gameId, queue);
            else if (queue.players.size() < registration.provider().minPlayers()) queue.remaining = -1;
            throw e;
        }
        tell(queue.players, "Queued for " + gameId + " (" + queue.players.size() + "/"
                + registration.provider().maxPlayers() + ").");
    }

    public void leaveQueue(UUID playerId) {
        requireMainThread();
        for (Map.Entry<String, WaitingQueue> entry : List.copyOf(queues.entrySet())) {
            WaitingQueue queue = entry.getValue();
            if (!queue.players.remove(playerId)) continue;
            Player player = Bukkit.getPlayer(playerId);
            Location destination = queue.returns.remove(playerId);
            Scoreboard previous = queue.previousScoreboards.remove(playerId);
            if (player != null) {
                restoreScoreboard(player, queue.scoreboard.board(), previous);
                returnPlayer(player, destination);
            }
            if (queue.players.isEmpty()) queues.remove(entry.getKey(), queue);
            else {
                MiniGameProvider provider = providers.get(entry.getKey()).provider();
                if (queue.players.size() < provider.minPlayers()) queue.remaining = -1;
                updateScoreboard(queue, provider);
            }
            return;
        }
        throw new IllegalStateException("You are not in a queue");
    }

    public void tick() {
        requireMainThread();
        for (Map.Entry<String, WaitingQueue> entry : List.copyOf(queues.entrySet())) {
            String id = entry.getKey();
            WaitingQueue queue = entry.getValue();
            Registration registration = providers.get(id);
            if (registration == null) continue;
            try {
                MiniGameProvider provider = registration.provider();
                if (queue.players.size() < provider.minPlayers() || !provider.isAvailable()) {
                    queue.remaining = -1;
                    updateScoreboard(queue, provider);
                    continue;
                }
                if (queue.remaining < 0) queue.remaining = countdownSeconds;
                updateScoreboard(queue, provider);
                if (queue.remaining == 0) {
                    start(id, queue, provider);
                } else {
                    tell(queue.players, "Starting " + id + " in " + queue.remaining + " seconds.");
                    queue.remaining--;
                }
            } catch (RuntimeException e) {
                tell(queue.players, "Could not start " + id + ": " + e.getMessage());
                if (queues.remove(id, queue)) returnWaitingPlayers(queue);
                plugin.getLogger().log(Level.SEVERE, "Could not start game " + id, e);
            }
        }
    }

    private WaitingQueue createQueue(String id, MiniGameProvider provider) {
        List<String> maps = SQLHandler.getInstance().getAllMapUuid(id);
        if (maps == null || maps.isEmpty()) throw new IllegalStateException("No maps configured for " + id);
        String mapId = maps.get(ThreadLocalRandom.current().nextInt(maps.size()));
        String mapName = SQLHandler.getInstance().getMapName(UUID.fromString(mapId));
        String copied = Path.of(MapManager.getInstance().CopyMap(mapId, id)).getFileName().toString();
        World world = MapManager.getInstance().loadGameWorld("destinationMap/" + id + "/" + copied);
        if (world == null) throw new IllegalStateException("Could not load copied map " + copied);
        Location spawn = provider.queueSpawn(mapName, world);
        if (spawn == null || !world.equals(spawn.getWorld())) {
            throw new IllegalStateException("Invalid lobby spawn for map " + mapName);
        }
        return new WaitingQueue(mapName, world, spawn.clone());
    }

    private void start(String id, WaitingQueue queue, MiniGameProvider provider) {
        ActiveSession session = new ActiveSession(id, queue.mapName, queue.world, queue.returns,
                queue.previousScoreboards);
        queues.remove(id, queue);
        sessions.put(session.id(), session);
        try {
            for (UUID playerId : session.players()) {
                Player player = Bukkit.getPlayer(playerId);
                if (player == null) throw new IllegalStateException("A queued player went offline");
                restoreScoreboard(player, queue.scoreboard.board(), queue.previousScoreboards.get(playerId));
            }
            provider.start(session);
        } catch (RuntimeException e) {
            try {
                provider.stop(session);
            } catch (RuntimeException cleanupError) {
                e.addSuppressed(cleanupError);
            } finally {
                session.finish();
            }
            throw e;
        }
    }

    private void stop(ActiveSession session, MiniGameProvider provider) {
        try {
            provider.stop(session);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to stop game " + session.id(), e);
        } finally {
            session.finish();
        }
    }

    private ActiveSession activeSession(UUID player) {
        return sessions.values().stream()
                .filter(session -> session.players().contains(player) && !session.released.contains(player))
                .findFirst().orElse(null);
    }

    private void releasePlayer(ActiveSession session, Player player) {
        UUID id = player.getUniqueId();
        if (!session.departed.contains(id) && !session.removedFromGame.contains(id)) {
            providers.get(session.gameId()).provider().removePlayer(session, player);
            session.removedFromGame.add(id);
        }
        if (!sessions.containsKey(session.id())) {
            if (SQLHandler.getInstance().hasReturnLocation(id)) {
                throw new IllegalStateException("Could not return a party member from their previous game");
            }
            return;
        }
        Location destination = session.returns.get(id);
        if (destination != null && !returnPlayer(player, destination)) {
            throw new IllegalStateException("Could not return a party member from their previous game");
        }
        restoreScoreboard(player, session.previousScoreboards.remove(id));
        session.returns.remove(id);
        session.released.add(id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        for (ActiveSession session : sessions.values()) {
            if (session.players().contains(player) && !session.released.contains(player)) session.departed.add(player);
        }
        for (Map.Entry<String, WaitingQueue> entry : List.copyOf(queues.entrySet())) {
            WaitingQueue queue = entry.getValue();
            if (!queue.players.remove(player)) continue;
            restoreScoreboard(event.getPlayer(), queue.scoreboard.board(), queue.previousScoreboards.remove(player));
            queue.returns.remove(player);
            if (queue.players.isEmpty()) queues.remove(entry.getKey(), queue);
            else {
                MiniGameProvider provider = providers.get(entry.getKey()).provider();
                if (queue.players.size() < provider.minPlayers()) queue.remaining = -1;
                updateScoreboard(queue, provider);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> restoreOnJoin(player));
    }

    private void restoreOnJoin(Player player) {
        if (!player.isOnline()) return;
        ActiveSession active = activeSession(player.getUniqueId());
        if (active != null && !active.departed.contains(player.getUniqueId())) return;
        try {
            Location destination = SQLHandler.getInstance().getReturnLocation(player.getUniqueId());
            if (destination != null && returnPlayer(player, destination) && active != null) {
                active.returns.remove(player.getUniqueId());
                Scoreboard previous = active.previousScoreboards.remove(player.getUniqueId());
                restoreScoreboard(player, previous);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not load return location for " + player.getName(), e);
            player.sendMessage("Could not return you to your previous location; contact an administrator.");
        }
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        for (Map.Entry<String, Registration> entry : List.copyOf(providers.entrySet())) {
            if (entry.getValue().owner() == event.getPlugin()) unregister(event.getPlugin(), entry.getKey());
        }
    }

    private boolean returnPlayer(Player player, Location destination) {
        try {
            if (player.teleport(destination)) {
                SQLHandler.getInstance().removeReturnLocation(player.getUniqueId());
                return true;
            }
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not return " + player.getName() + " from a game", e);
        }
        plugin.getLogger().warning("Could not return " + player.getName() + " from a game");
        player.sendMessage("Could not return you to your previous location; contact an administrator.");
        return false;
    }

    private void returnWaitingPlayers(WaitingQueue queue) {
        for (UUID id : queue.players) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            restoreScoreboard(player, queue.scoreboard.board(), queue.previousScoreboards.get(id));
            returnPlayer(player, queue.returns.get(id));
        }
        queue.players.clear();
    }

    private void updateScoreboard(WaitingQueue queue, MiniGameProvider provider) {
        boolean available = provider.isAvailable();
        int remaining = queue.remaining < 0 ? countdownSeconds : queue.remaining;
        queue.scoreboard.update(queue.mapName, queue.players.size(), provider.minPlayers(),
                provider.maxPlayers(), available, remaining);
    }

    private void restoreScoreboard(Player player, Scoreboard current, Scoreboard previous) {
        try {
            if (player.getScoreboard() == current && previous != null) player.setScoreboard(previous);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not restore scoreboard for " + player.getName(), e);
        }
    }

    private void restoreScoreboard(Player player, Scoreboard previous) {
        if (previous == null) return;
        try {
            player.setScoreboard(previous);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not restore scoreboard for " + player.getName(), e);
        }
    }

    private static void tell(Iterable<UUID> players, String message) {
        for (UUID id : players) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Game operations must run on the server thread");
    }

    private record Registration(Plugin owner, MiniGameProvider provider) {}

    private static final class WaitingQueue {
        private final Set<UUID> players = new LinkedHashSet<>();
        private final Map<UUID, Location> returns = new LinkedHashMap<>();
        private final Map<UUID, Scoreboard> previousScoreboards = new LinkedHashMap<>();
        private final String mapName;
        private final World world;
        private final Location spawn;
        private final QueueScoreboard scoreboard = new QueueScoreboard();
        private int remaining = -1;

        private WaitingQueue(String mapName, World world, Location spawn) {
            this.mapName = mapName;
            this.world = world;
            this.spawn = spawn;
        }
    }

    // Public methods
    public Optional<GameSession> getPlayerActiveSession(UUID uuid) {
        requireMainThread();
        Objects.requireNonNull(uuid, "uuid");
        return Optional.ofNullable(activeSession(uuid));
    }

    public class ActiveSession implements GameSession {
        private final UUID id = UUID.randomUUID();
        private final String gameId;
        private final String mapName;
        private final World world;
        private final Map<UUID, Location> returns;
        private final Map<UUID, Scoreboard> previousScoreboards;
        private final List<UUID> players;
        private final Set<UUID> departed = new LinkedHashSet<>();
        private final Set<UUID> removedFromGame = new LinkedHashSet<>();
        private final Set<UUID> released = new LinkedHashSet<>();

        public ActiveSession(String gameId, String mapName, World world, Map<UUID, Location> returns,
                             Map<UUID, Scoreboard> previousScoreboards) {
            this.gameId = gameId;
            this.mapName = mapName;
            this.world = world;
            this.returns = returns;
            this.previousScoreboards = previousScoreboards;
            players = List.copyOf(returns.keySet());
        }

        @Override public UUID id() { return id; }
        @Override public String gameId() { return gameId; }
        @Override public String mapName() { return mapName; }
        @Override public World world() { return world; }
        @Override public List<UUID> players() { return players; }

        @Override
        public void finish() {
            requireMainThread();
            if (sessions.remove(id) == null) return;
            for (Map.Entry<UUID, Location> entry : returns.entrySet()) {
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null) {
                    Scoreboard previous = previousScoreboards.get(entry.getKey());
                    restoreScoreboard(player, previous);
                    returnPlayer(player, entry.getValue());
                }
            }
            try {
                MapManager.getInstance().deleteCopiedWorld(gameId, world);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not clean up game world for " + id, e);
            }
        }
    }

}
