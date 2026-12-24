package dev.theycreeper.miniGameManager.Listeners;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.miniGameManager.manager.QueueManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import javax.swing.text.html.Option;
import java.util.Objects;
import java.util.Optional;

public class ItemClickListener implements Listener {
    @EventHandler
    public void onItemClickListener(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        Optional<GameSession> gameSession = QueueManager.getInstance().getPlayerActiveSession(e.getPlayer().getUniqueId());
        if (gameSession.isPresent() && gameSession.get() instanceof QueueManager.ActiveSession activeSession) {
            switch (Objects.requireNonNull(item).getType()) {
                case RED_BED:
                    MiniGameManager.getInstance().getQueueManager().leaveQueue(e.getPlayer().getUniqueId());
                    e.setCancelled(true);
                    break;
                case PAPER:
                    MiniGameManager.getInstance().getQueueManager().queuePlayers(e.getPlayer().getUniqueId(), activeSession.gameId());
                    e.setCancelled(true);
                    break;
            }
        }
    }
}
