package dev.theycreeper.miniGameManager.manager;

import dev.theycreeper.miniGameManager.Listeners.TabListener;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShowEntityEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TabListenerTest {
    private Player player(World world) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.canSee(any(Player.class))).thenReturn(true);
        when(player.unlistPlayer(any(Player.class))).thenReturn(true);
        when(player.listPlayer(any(Player.class))).thenReturn(true);
        return player;
    }

    @Test
    void joinUnlistsOnlyPlayersInOtherWorldsInBothDirections() {
        World world = mock(World.class);
        World otherWorld = mock(World.class);
        Player joining = player(world);
        Player same = player(world);
        Player other = player(otherWorld);
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        when(event.getPlayer()).thenReturn(joining);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(joining, same, other));
            new TabListener().onJoin(event);
        }
        verify(joining).unlistPlayer(other);
        verify(other).unlistPlayer(joining);
        verify(joining, never()).unlistPlayer(same);
        verify(same, never()).unlistPlayer(joining);
    }

    @Test
    void changingWorldUpdatesOnlyOldAndNewWorldsAndRespectsExistingUnlists() {
        World oldWorld = mock(World.class);
        World newWorld = mock(World.class);
        World thirdWorld = mock(World.class);
        Player moving = player(oldWorld);
        Player oldPlayer = player(oldWorld);
        Player newPlayer = player(newWorld);
        Player thirdPlayer = player(thirdWorld);
        when(moving.unlistPlayer(newPlayer)).thenReturn(false);
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(moving);
        TabListener listener = new TabListener();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(moving, oldPlayer, newPlayer, thirdPlayer));
            listener.onJoin(join);
        }
        clearInvocations(moving, oldPlayer, newPlayer, thirdPlayer);
        when(moving.getWorld()).thenReturn(newWorld);
        when(oldWorld.getPlayers()).thenReturn(List.of(oldPlayer));
        when(newWorld.getPlayers()).thenReturn(List.of(moving, newPlayer));
        PlayerChangedWorldEvent change = mock(PlayerChangedWorldEvent.class);
        when(change.getPlayer()).thenReturn(moving);
        when(change.getFrom()).thenReturn(oldWorld);

        listener.onWorldChange(change);

        verify(moving).unlistPlayer(oldPlayer);
        verify(oldPlayer).unlistPlayer(moving);
        verify(newPlayer).listPlayer(moving);
        verify(moving, never()).listPlayer(newPlayer);
        verifyNoInteractions(thirdPlayer);
    }

    @Test
    void reconnectRestoresOwnedUnlistingWhenPlayerReturnsToSameWorld() {
        World world = mock(World.class);
        World otherWorld = mock(World.class);
        Player viewer = player(world);
        Player target = player(otherWorld);
        UUID targetId = target.getUniqueId();
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(target);
        TabListener listener = new TabListener();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(viewer, target));
            listener.onJoin(join);
            PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
            when(quit.getPlayer()).thenReturn(target);
            listener.onQuit(quit);
            Player returning = player(world);
            when(returning.getUniqueId()).thenReturn(targetId);
            when(join.getPlayer()).thenReturn(returning);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(viewer, returning));
            listener.onJoin(join);
            verify(viewer).listPlayer(returning);
        }
    }

    @Test
    void showingAPlayerRespectsTheirWorldAndRestoresWhenVisibleAgain() {
        World world = mock(World.class);
        World otherWorld = mock(World.class);
        Player viewer = player(world);
        Player target = player(otherWorld);
        PlayerShowEntityEvent event = mock(PlayerShowEntityEvent.class);
        when(event.getPlayer()).thenReturn(viewer);
        when(event.getEntity()).thenReturn(target);
        TabListener listener = new TabListener();

        listener.onShow(event);
        verify(viewer).unlistPlayer(target);
        when(target.getWorld()).thenReturn(world);
        listener.onShow(event);
        verify(viewer).listPlayer(target);
    }

    @Test
    void initializesOnlinePlayersAndRestoresOnlyOwnedEntriesOnShutdown() {
        World world = mock(World.class);
        World otherWorld = mock(World.class);
        Player first = player(world);
        Player second = player(otherWorld);
        when(second.unlistPlayer(first)).thenReturn(false);
        TabListener listener = new TabListener();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(first, second));
            bukkit.when(() -> Bukkit.getPlayer(second.getUniqueId())).thenReturn(second);
            listener.initialize();
            listener.shutdown();
        }
        verify(first).unlistPlayer(second);
        verify(second).unlistPlayer(first);
        verify(first).listPlayer(second);
        verify(second, never()).listPlayer(first);
    }

    @Test
    void waitsForHiddenPlayerToBeShownBeforeRestoringTheirEntry() {
        World oldWorld = mock(World.class);
        World newWorld = mock(World.class);
        Player viewer = player(oldWorld);
        Player target = player(newWorld);
        PlayerShowEntityEvent show = mock(PlayerShowEntityEvent.class);
        when(show.getPlayer()).thenReturn(viewer);
        when(show.getEntity()).thenReturn(target);
        TabListener listener = new TabListener();
        listener.onShow(show);
        when(viewer.canSee(target)).thenReturn(false);
        when(viewer.getWorld()).thenReturn(newWorld);
        when(oldWorld.getPlayers()).thenReturn(List.of());
        when(newWorld.getPlayers()).thenReturn(List.of(viewer, target));
        PlayerChangedWorldEvent change = mock(PlayerChangedWorldEvent.class);
        when(change.getPlayer()).thenReturn(viewer);
        when(change.getFrom()).thenReturn(oldWorld);
        listener.onWorldChange(change);
        verify(viewer, never()).listPlayer(target);
        when(viewer.canSee(target)).thenReturn(true);
        listener.onShow(show);
        verify(viewer).listPlayer(target);
    }
}
