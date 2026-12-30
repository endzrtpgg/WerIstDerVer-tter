package de.endzrtpgg.weristdervertaetter;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;

public final class GameInteractionListener implements Listener {
    private final GameManager gameManager;

    public GameInteractionListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player target)) return;
        Player actor = event.getPlayer();
        if (!gameManager.isImpostorPlayer(actor.getUniqueId())) return;
        if (!gameManager.isAlivePlayer(actor.getUniqueId())) return;
        if (actor.getWorld() != target.getWorld() || actor.getLocation().distanceSquared(target.getLocation()) > 9.0) return;
        event.setCancelled(true);
        if (gameManager.kill(actor, target)) {
            actor.sendMessage(ChatColor.RED + "Kill ausgeführt. Cooldown läuft.");
        }
    }
}
