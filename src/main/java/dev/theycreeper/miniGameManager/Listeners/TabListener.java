package dev.theycreeper.miniGameManager.Listeners;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShowEntityEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TabListener implements Listener {
    private final Map<UUID, Set<UUID>> unlisted = new HashMap<>();

    public void initialize() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        for (int i = 0; i < players.size(); i++) {
            Player player = players.get(i);
            for (int j = i + 1; j < players.size(); j++) {
                Player other = players.get(j);
                if (!player.getWorld().equals(other.getWorld())) {
                    unlistBoth(player, other);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        World world = player.getWorld();
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (player.equals(other)) continue;
            if (!world.equals(other.getWorld())) {
                unlistBoth(player, other);
            } else {
                restore(other, player);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        for (Player other : event.getFrom().getPlayers()) {
            if (!player.equals(other)) unlistBoth(player, other);
        }
        for (Player other : player.getWorld().getPlayers()) {
            if (!player.equals(other)) {
                restore(player, other);
                restore(other, player);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShow(PlayerShowEntityEvent event) {
        if (!(event.getEntity() instanceof Player target)) return;
        Player viewer = event.getPlayer();
        if (viewer.getWorld().equals(target.getWorld())) {
            restore(viewer, target);
        } else {
            unlist(viewer, target);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        // Other viewers retain Paper's unlisted state for this UUID across reconnects.
        unlisted.remove(event.getPlayer().getUniqueId());
    }

    public void shutdown() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Set<UUID> targets = unlisted.get(viewer.getUniqueId());
            if (targets == null) continue;
            for (UUID id : targets) {
                Player target = Bukkit.getPlayer(id);
                if (target != null && viewer.canSee(target)) viewer.listPlayer(target);
            }
        }
        unlisted.clear();
    }

    private void unlistBoth(Player first, Player second) {
        unlist(first, second);
        unlist(second, first);
    }

    private void unlist(Player viewer, Player target) {
        if (viewer.unlistPlayer(target)) {
            unlisted.computeIfAbsent(viewer.getUniqueId(), ignored -> new HashSet<>())
                    .add(target.getUniqueId());
        }
    }

    private void restore(Player viewer, Player target) {
        Set<UUID> targets = unlisted.get(viewer.getUniqueId());
        if (targets == null || !targets.contains(target.getUniqueId()) || !viewer.canSee(target)) return;
        if (viewer.listPlayer(target) || viewer.isListed(target)) {
            targets.remove(target.getUniqueId());
            if (targets.isEmpty()) unlisted.remove(viewer.getUniqueId());
        }
    }
}
