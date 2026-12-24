package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.miniGameManager.api.MiniGameProvider;
import dev.theycreeper.partyLib.PartyLib;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class QueueManagerTest {
    @Test
    void startsAfterCountdownAndReturnsPlayersWhenFinished() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            verify(f.provider, never()).start(any());
            f.manager.tick();

            ArgumentCaptor<GameSession> session = ArgumentCaptor.forClass(GameSession.class);
            verify(f.provider).start(session.capture());
            assertEquals(List.of(f.firstId, f.secondId), session.getValue().players());
            assertEquals("house", session.getValue().mapName());
            assertSame(f.gameWorld, session.getValue().world());
            assertSame(session.getValue(), f.manager.getPlayerActiveSession(f.firstId).orElseThrow());
            assertTrue(f.manager.getPlayerActiveSession(UUID.randomUUID()).isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> session.getValue().players().clear());
            verify(f.repository, times(2)).saveReturnLocations(anyMap());
            verify(f.first).teleport(f.gameSpawn);
            verify(f.first).setScoreboard(f.firstBoard);
            f.first.setScoreboard(mock(Scoreboard.class));
            session.getValue().finish();
            session.getValue().finish();
            verify(f.maps).deleteCopiedWorld("example", f.gameWorld);
            verify(f.first).teleport(f.firstOrigin);
            verify(f.second).teleport(f.secondOrigin);
            verify(f.first, times(2)).setScoreboard(f.firstBoard);
            verify(f.repository, times(1)).removeReturnLocation(f.firstId);
            assertTrue(f.manager.getPlayerActiveSession(f.firstId).isEmpty());
        }
    }

    @Test
    void requeuesPartyMembersFromAnActiveGameWithoutReturningThemAgain() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            ArgumentCaptor<GameSession> session = ArgumentCaptor.forClass(GameSession.class);
            verify(f.provider).start(session.capture());
            when(f.provider.canRemovePlayer()).thenReturn(true);
            when(f.party.getMembers(f.firstId)).thenReturn(Optional.of(List.of(f.firstId, f.secondId)));

            f.manager.queuePlayers(f.firstId, "example");

            verify(f.provider).removePlayer(session.getValue(), f.first);
            verify(f.provider).removePlayer(session.getValue(), f.second);
            assertTrue(f.manager.getPlayerActiveSession(f.firstId).isEmpty());
            session.getValue().finish();
            verify(f.first, times(1)).teleport(f.firstOrigin);
            verify(f.second, times(1)).teleport(f.secondOrigin);
        }
    }

    @Test
    void doesNotRemovePartyMembersWhenTheirGameCannotReleaseThem() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            when(f.party.getMembers(f.firstId)).thenReturn(Optional.of(List.of(f.firstId, f.secondId)));
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.firstId, "example"));
            verify(f.provider, never()).removePlayer(any(), any());
        }
    }

    @Test
    void requeuesPartyWhenRemovingAPlayerEndsTheirGame() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            ArgumentCaptor<GameSession> session = ArgumentCaptor.forClass(GameSession.class);
            verify(f.provider).start(session.capture());
            when(f.provider.canRemovePlayer()).thenReturn(true);
            when(f.party.getMembers(f.firstId)).thenReturn(Optional.of(List.of(f.firstId, f.secondId)));
            doAnswer(invocation -> {
                session.getValue().finish();
                return null;
            }).when(f.provider).removePlayer(session.getValue(), f.first);

            f.manager.queuePlayers(f.firstId, "example");

            verify(f.provider, never()).removePlayer(session.getValue(), f.second);
            verify(f.first, times(1)).teleport(f.firstOrigin);
            verify(f.second, times(1)).teleport(f.secondOrigin);
        }
    }

    @Test
    void retriesReturnWithoutRemovingPlayerFromTheGameTwice() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            when(f.provider.canRemovePlayer()).thenReturn(true);
            when(f.first.teleport(f.firstOrigin)).thenReturn(false, true);

            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.firstId, "example"));
            f.manager.queuePlayers(f.firstId, "example");

            verify(f.provider, times(1)).removePlayer(any(), eq(f.first));
            verify(f.first, times(2)).teleport(f.firstOrigin);
        }
    }

    @Test
    void joinsLobbyImmediatelyAndRestoresLocationAndScoreboardOnLeave() {
        try (Fixture f = new Fixture()) {
            f.manager.queuePlayers(f.firstId, "example");
            verify(f.maps).CopyMap(f.mapId.toString(), "example");
            verify(f.first).teleport(f.gameSpawn);
            verify(f.first).setScoreboard(f.queueBoard);
            verify(f.repository).saveReturnLocations(argThat(locations ->
                    locations.size() == 1 && f.firstOrigin.equals(locations.get(f.firstId))));
            verify(f.provider, never()).start(any());
            f.manager.queuePlayers(f.secondId, "example");
            verify(f.maps, times(1)).CopyMap(anyString(), anyString());
            f.manager.leaveQueue(f.firstId);
            verify(f.first).setScoreboard(f.firstBoard);
            verify(f.first).teleport(f.firstOrigin);
            verify(f.repository).removeReturnLocation(f.firstId);
            f.manager.unregister(f.owner, "example");
            verify(f.second).setScoreboard(f.secondBoard);
            verify(f.second).teleport(f.secondOrigin);
        }
    }

    @Test
    void failedPartyTeleportReturnsAllMembersAndKeepsExistingQueue() {
        try (Fixture f = new Fixture()) {
            f.manager.queuePlayers(f.firstId, "example");
            UUID thirdId = UUID.randomUUID();
            Player third = mock(Player.class);
            when(third.getUniqueId()).thenReturn(thirdId);
            when(third.getLocation()).thenReturn(f.secondOrigin);
            when(third.getScoreboard()).thenReturn(f.secondBoard);
            when(third.teleport(any(Location.class))).thenReturn(false);
            f.bukkit.when(() -> Bukkit.getPlayer(thirdId)).thenReturn(third);
            when(f.provider.maxPlayers()).thenReturn(3);
            when(f.party.getMembers(f.secondId)).thenReturn(Optional.of(List.of(f.secondId, thirdId)));
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.secondId, "example"));
            verify(f.second).teleport(f.secondOrigin);
            verify(f.second).setScoreboard(f.secondBoard);
            verify(f.repository).removeReturnLocation(f.secondId);
            verify(f.repository, never()).removeReturnLocation(thirdId);
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.firstId, "example"));
            f.manager.unregister(f.owner, "example");
            verify(f.first).teleport(f.firstOrigin);
        }
    }

    @Test
    void waitsForAvailabilityAndResetsCountdownWhenAPlayerLeaves() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            when(f.provider.isAvailable()).thenReturn(false);
            f.manager.tick();
            f.manager.tick();
            when(f.provider.isAvailable()).thenReturn(true);
            f.manager.tick();
            PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
            when(quit.getPlayer()).thenReturn(f.second);
            f.manager.onQuit(quit);
            f.manager.tick();
            f.manager.queuePlayers(f.secondId, "example");
            f.manager.tick();
            f.manager.tick();
            verify(f.provider, never()).start(any());
            f.manager.tick();
            verify(f.provider).start(any());
        }
    }

    @Test
    void rejectsDuplicateMembershipAndOversizedParties() {
        try (Fixture f = new Fixture()) {
            f.manager.queuePlayers(f.firstId, "example");
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.firstId, "example"));
            when(f.party.getMembers(f.secondId)).thenReturn(Optional.of(List.of(f.secondId, UUID.randomUUID(), UUID.randomUUID())));
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.secondId, "example"));
            verify(f.provider, never()).start(any());
        }
    }

    @Test
    void disconnectWhileWaitingRestoresScoreboardAndReturnsOnRejoin() {
        try (Fixture f = new Fixture()) {
            f.manager.queuePlayers(f.firstId, "example");
            PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
            when(quit.getPlayer()).thenReturn(f.first);
            f.manager.onQuit(quit);
            verify(f.first).setScoreboard(f.firstBoard);
            verify(f.repository, never()).removeReturnLocation(f.firstId);

            when(f.first.isOnline()).thenReturn(true);
            when(f.repository.getReturnLocation(f.firstId)).thenReturn(f.firstOrigin);
            PlayerJoinEvent join = mock(PlayerJoinEvent.class);
            when(join.getPlayer()).thenReturn(f.first);
            f.manager.onJoin(join);
            verify(f.first).teleport(f.firstOrigin);
            verify(f.repository).removeReturnLocation(f.firstId);
        }
    }

    @Test
    void rejectsSpawnOutsideCopiedWorldBeforeMovingPlayers() {
        try (Fixture f = new Fixture()) {
            when(f.provider.queueSpawn("house", f.gameWorld)).thenReturn(f.firstOrigin);
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.firstId, "example"));
            verify(f.first, never()).teleport(any(Location.class));
            verify(f.repository, never()).saveReturnLocations(anyMap());
        }
    }

    @Test
    void rollsBackJoiningPlayerIfQueueScoreboardFails() {
        try (Fixture f = new Fixture()) {
            f.manager.queuePlayers(f.firstId, "example");
            when(f.objective.getScore(anyString())).thenThrow(new IllegalStateException("scoreboard failed"));
            assertThrows(IllegalStateException.class, () -> f.manager.queuePlayers(f.secondId, "example"));
            verify(f.second).teleport(f.secondOrigin);
            verify(f.second).setScoreboard(f.secondBoard);
            verify(f.repository).removeReturnLocation(f.secondId);
            f.manager.unregister(f.owner, "example");
            verify(f.first).teleport(f.firstOrigin);
        }
    }

    @Test
    void rollsBackFailedStartAndStopsOnUnregister() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            doThrow(new IllegalStateException("start failed")).when(f.provider).start(any());
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            verify(f.provider).stop(any());
            verify(f.first).teleport(f.firstOrigin);
            verify(f.second).teleport(f.secondOrigin);
            f.manager.queuePlayers(f.firstId, "example");
            f.manager.queuePlayers(f.secondId, "example");
            doNothing().when(f.provider).start(any());
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            f.manager.unregister(f.owner, "example");
            verify(f.provider, times(2)).stop(any());
            verify(f.repository, times(2)).removeReturnLocation(f.firstId);
        }
    }

    @Test
    void restoresDisconnectedPlayerOnJoinAfterSessionEnds() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            ArgumentCaptor<GameSession> session = ArgumentCaptor.forClass(GameSession.class);
            verify(f.provider).start(session.capture());
            f.bukkit.when(() -> Bukkit.getPlayer(f.secondId)).thenReturn(null);
            session.getValue().finish();
            verify(f.repository, never()).removeReturnLocation(f.secondId);

            when(f.second.isOnline()).thenReturn(true);
            when(f.repository.getReturnLocation(f.secondId)).thenReturn(f.secondOrigin);
            PlayerJoinEvent join = mock(PlayerJoinEvent.class);
            when(join.getPlayer()).thenReturn(f.second);
            QueueManager restarted = new QueueManager(f.plugin);
            restarted.onJoin(join);
            verify(f.second).teleport(f.secondOrigin);
            verify(f.repository).removeReturnLocation(f.secondId);
        }
    }

    @Test
    void returnsRejoinedPlayerWithoutTeleportingThemAgainAtSessionEnd() {
        try (Fixture f = new Fixture()) {
            f.joinBoth();
            f.manager.tick();
            f.manager.tick();
            f.manager.tick();
            ArgumentCaptor<GameSession> session = ArgumentCaptor.forClass(GameSession.class);
            verify(f.provider).start(session.capture());
            PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
            when(quit.getPlayer()).thenReturn(f.second);
            f.manager.onQuit(quit);
            when(f.second.isOnline()).thenReturn(true);
            when(f.repository.getReturnLocation(f.secondId)).thenReturn(f.secondOrigin);
            PlayerJoinEvent join = mock(PlayerJoinEvent.class);
            when(join.getPlayer()).thenReturn(f.second);
            f.manager.onJoin(join);
            session.getValue().finish();
            verify(f.second, times(1)).teleport(f.secondOrigin);
            verify(f.repository, times(1)).removeReturnLocation(f.secondId);
        }
    }

    private static final class Fixture implements AutoCloseable {
        final MiniGameManager plugin = mock(MiniGameManager.class);
        final Plugin owner = mock(Plugin.class);
        final MiniGameProvider provider = mock(MiniGameProvider.class);
        final SQLHandler repository = mock(SQLHandler.class);
        final MapManager maps = mock(MapManager.class);
        final PartyLib party = mock(PartyLib.class);
        final BukkitScheduler scheduler = mock(BukkitScheduler.class);
        final Player first = mock(Player.class);
        final Player second = mock(Player.class);
        final World origin = mock(World.class);
        final World gameWorld = mock(World.class);
        final ScoreboardManager scoreboards = mock(ScoreboardManager.class);
        final Scoreboard queueBoard = mock(Scoreboard.class);
        final Scoreboard firstBoard = mock(Scoreboard.class);
        final Scoreboard secondBoard = mock(Scoreboard.class);
        final Objective objective = mock(Objective.class);
        final Score score = mock(Score.class);
        final Map<Player, Scoreboard> playerBoards = new IdentityHashMap<>();
        final UUID firstId = UUID.randomUUID();
        final UUID secondId = UUID.randomUUID();
        final UUID mapId = UUID.randomUUID();
        final Location firstOrigin = new Location(origin, 1, 2, 3);
        final Location secondOrigin = new Location(origin, 4, 5, 6);
        final Location gameSpawn = new Location(gameWorld, 0, 64, 0);
        final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        final MockedStatic<PartyLib> partyLib = mockStatic(PartyLib.class);
        final MockedStatic<SQLHandler> repositoryStatic = mockStatic(SQLHandler.class);
        final MockedStatic<MapManager> mapsStatic = mockStatic(MapManager.class);
        final QueueManager manager;

        Fixture() {
            YamlConfiguration config = new YamlConfiguration();
            config.set("queue-countdown-seconds", 2);
            when(plugin.getConfig()).thenReturn(config);
            when(plugin.getLogger()).thenReturn(Logger.getLogger("queue-test"));
            when(owner.getName()).thenReturn("Example");
            when(provider.id()).thenReturn("example");
            when(provider.minPlayers()).thenReturn(2);
            when(provider.maxPlayers()).thenReturn(2);
            when(provider.isAvailable()).thenReturn(true);
            when(first.getUniqueId()).thenReturn(firstId);
            when(second.getUniqueId()).thenReturn(secondId);
            when(first.getLocation()).thenReturn(firstOrigin);
            when(second.getLocation()).thenReturn(secondOrigin);
            when(first.teleport(any(Location.class))).thenReturn(true);
            when(second.teleport(any(Location.class))).thenReturn(true);
            playerBoards.put(first, firstBoard);
            playerBoards.put(second, secondBoard);
            when(first.getScoreboard()).thenAnswer(ignored -> playerBoards.get(first));
            when(second.getScoreboard()).thenAnswer(ignored -> playerBoards.get(second));
            doAnswer(invocation -> {
                playerBoards.put(first, invocation.getArgument(0));
                return null;
            }).when(first).setScoreboard(any(Scoreboard.class));
            doAnswer(invocation -> {
                playerBoards.put(second, invocation.getArgument(0));
                return null;
            }).when(second).setScoreboard(any(Scoreboard.class));
            when(scoreboards.getNewScoreboard()).thenReturn(queueBoard);
            when(queueBoard.registerNewObjective(eq("queue"), eq("dummy"), anyString())).thenReturn(objective);
            when(objective.getScore(anyString())).thenReturn(score);
            when(gameWorld.getSpawnLocation()).thenReturn(gameSpawn);
            when(provider.queueSpawn("house", gameWorld)).thenReturn(gameSpawn);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(Bukkit::getScoreboardManager).thenReturn(scoreboards);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
                invocation.getArgument(1, Runnable.class).run();
                return null;
            });
            bukkit.when(() -> Bukkit.getPlayer(firstId)).thenReturn(first);
            bukkit.when(() -> Bukkit.getPlayer(secondId)).thenReturn(second);
            partyLib.when(PartyLib::getInstance).thenReturn(party);
            when(party.getMembers(any())).thenReturn(Optional.empty());
            repositoryStatic.when(SQLHandler::getInstance).thenReturn(repository);
            mapsStatic.when(MapManager::getInstance).thenReturn(maps);
            when(repository.getAllGameNames()).thenReturn(List.of("example"));
            when(repository.getAllMapUuid("example")).thenReturn(List.of(mapId.toString()));
            when(repository.getMapName(mapId)).thenReturn("house");
            when(maps.CopyMap(mapId.toString(), "example")).thenReturn("/copies/" + mapId + "_0");
            when(maps.loadGameWorld("destinationMap/example/" + mapId + "_0")).thenReturn(gameWorld);
            manager = new QueueManager(plugin);
            manager.register(owner, provider);
        }

        void joinBoth() {
            manager.queuePlayers(firstId, "example");
            manager.queuePlayers(secondId, "example");
        }

        @Override public void close() {
            mapsStatic.close();
            repositoryStatic.close();
            partyLib.close();
            bukkit.close();
        }
    }
}
