package dev.theycreeper.miniGameManager.Listeners;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.miniGameManager.manager.QueueManager;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

public class ItemClickListener implements Listener {
    @EventHandler
    public void onItemClickListener(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (item == null) return;
        Optional<GameSession> gameSession = QueueManager.getInstance().getPlayerActiveSession(e.getPlayer().getUniqueId());
        if (gameSession.isPresent() && gameSession.get() instanceof QueueManager.ActiveSession activeSession) {
            if (item.getType() == Material.PAPER || item.getType() == Material.RED_BED) {
                e.setCancelled(true);
                try {
                    if (item.getType() == Material.PAPER) {
                        MiniGameManager.getInstance().getQueueManager().queuePlayers(e.getPlayer().getUniqueId(), activeSession.gameId());
                    } else {
                        MiniGameManager.getInstance().getQueueManager().leaveQueue(e.getPlayer().getUniqueId());
                    }
                } catch (IllegalStateException ex) {
                    e.getPlayer().sendMessage(ex.getMessage());
                }
            }
        }
    }
}
