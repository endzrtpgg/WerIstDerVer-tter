package de.endzrtpgg.weristdervertaetter;

import org.bukkit.ChatColor;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;

public final class GameInteractionListener implements Listener {
    private final GameManager gameManager;
    private final Set<ArmorStand> bodies = new HashSet<>();

    public GameInteractionListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEntityEvent event) {
        Player actor = event.getPlayer();
        Entity clicked = event.getRightClicked();

        if (clicked instanceof ArmorStand body && body.getScoreboardTags().contains("amongus_corpse")) {
            event.setCancelled(true);
            if (!gameManager.isAlivePlayer(actor.getUniqueId())) return;
            if (gameManager.getPhase() != GameManager.Phase.RUNNING) return;
            gameManager.report(actor);
            for (ArmorStand corpse : Set.copyOf(bodies)) {
                if (corpse.isValid()) corpse.remove();
            }
            bodies.clear();
            return;
        }

        if (!(clicked instanceof Player target)) return;
        if (!gameManager.isImpostorPlayer(actor.getUniqueId())) return;
        if (!gameManager.isAlivePlayer(actor.getUniqueId())) return;
        if (actor.getWorld() != target.getWorld() || actor.getLocation().distanceSquared(target.getLocation()) > 9.0) return;

        event.setCancelled(true);
        if (gameManager.kill(actor, target)) {
            ArmorStand body = target.getWorld().spawn(target.getLocation(), ArmorStand.class, stand -> {
                stand.addScoreboardTag("amongus_corpse");
                stand.setCustomName(ChatColor.RED + "Leiche - Rechtsklick zum Melden");
                stand.setCustomNameVisible(true);
                stand.setArms(true);
                stand.setBasePlate(false);
                stand.setInvulnerable(true);
                stand.setPersistent(false);
            });
            bodies.add(body);
            if (gameManager.getRole(actor.getUniqueId()) == GameManager.Role.VIPER) {
                actor.sendMessage(ChatColor.DARK_GREEN + "Viper-Kill: Die Leiche verschwindet in 5 Sekunden.");
                Bukkit.getScheduler().runTaskLater(
                        org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass()),
                        () -> {
                            if (body.isValid()) body.remove();
                            bodies.remove(body);
                        }, 100L
                );
            } else {
                actor.sendMessage(ChatColor.RED + "Kill ausgeführt. Cooldown läuft.");
            }
        }
    }
}
