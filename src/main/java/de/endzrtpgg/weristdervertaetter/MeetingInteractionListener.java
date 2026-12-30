package de.endzrtpgg.weristdervertaetter;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.scheduler.BukkitTask;

public final class MeetingInteractionListener implements Listener {
    private final GameManager game;
    private final Map<UUID, Long> firstClickAt = new HashMap<>();
    private final Map<UUID, UUID> firstTarget = new HashMap<>();
    private UUID skipInteractionId;
    private UUID skipDisplayId;
    private BukkitTask cleanupTask;

    public MeetingInteractionListener(GameManager game) {
        this.game = game;
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player voter = event.getPlayer();
        if (game.getPhase() != GameManager.Phase.MEETING || !game.isAlivePlayer(voter.getUniqueId())) return;
        ensureSkipMarker();

        RayTraceResult hit = voter.getWorld().rayTraceEntities(
                voter.getEyeLocation(), voter.getEyeLocation().getDirection(), 6.0, 0.45,
                entity -> (entity instanceof Player && !entity.equals(voter)
                        && game.isAlivePlayer(entity.getUniqueId()))
                        || entity.getScoreboardTags().contains("amongus_skip_vote")
        );
        if (hit == null || hit.getHitEntity() == null) return;

        UUID target = hit.getHitEntity().getScoreboardTags().contains("amongus_skip_vote")
                ? null : hit.getHitEntity().getUniqueId();
        long now = System.currentTimeMillis();
        Long firstAt = firstClickAt.get(voter.getUniqueId());
        UUID previous = firstTarget.get(voter.getUniqueId());
        if (firstAt != null && now - firstAt <= 650 && java.util.Objects.equals(previous, target)) {
            firstClickAt.remove(voter.getUniqueId());
            firstTarget.remove(voter.getUniqueId());
            Player selectedPlayer = target == null ? null : org.bukkit.Bukkit.getPlayer(target);
            if (target != null && selectedPlayer == null) {
                voter.sendMessage(ChatColor.RED + "Dieser Spieler ist nicht mehr verfügbar.");
                return;
            }
            String voteName = selectedPlayer == null ? "skip" : selectedPlayer.getName();
            game.vote(voter, voteName);
            voter.sendMessage(ChatColor.GREEN + "Stimme abgegeben: " +
                    (selectedPlayer == null ? "SKIP" : selectedPlayer.getName()));
        } else {
            firstClickAt.put(voter.getUniqueId(), now);
            firstTarget.put(voter.getUniqueId(), target);
            hit.getHitEntity().setGlowing(true);
            org.bukkit.entity.Entity highlighted = hit.getHitEntity();
            org.bukkit.entity.Entity skipDisplay = target == null && skipDisplayId != null
                    ? org.bukkit.Bukkit.getEntity(skipDisplayId) : null;
            if (skipDisplay != null && skipDisplay.isValid()) skipDisplay.setGlowing(true);
            org.bukkit.Bukkit.getScheduler().runTaskLater(
                    org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass()),
                    () -> {
                        if (highlighted.isValid()) highlighted.setGlowing(false);
                        if (skipDisplay != null && skipDisplay.isValid()) skipDisplay.setGlowing(false);
                    }, 12L);
            voter.sendActionBar(target == null
                    ? ChatColor.GRAY + "SKIP VOTING - erneut links klicken zum Abstimmen"
                    : ChatColor.YELLOW + "Spieler ausgewählt - erneut links klicken zum Abstimmen");
        }
    }

    private void ensureSkipMarker() {
        if (skipInteractionId != null) {
            var existing = org.bukkit.Bukkit.getEntity(skipInteractionId);
            if (existing != null && existing.isValid()) return;
        }
        var center = game.getMeetingCenter();
        if (center == null || center.getWorld() == null) return;
        Interaction interaction = center.getWorld().spawn(center, Interaction.class);
        interaction.addScoreboardTag("amongus_skip_vote");
        interaction.setInteractionWidth(1.3f);
        interaction.setInteractionHeight(0.7f);
        interaction.setResponsive(true);
        ItemDisplay display = center.getWorld().spawn(center.clone().add(0, 0.25, 0), ItemDisplay.class);
        display.setItemStack(new ItemStack(Material.GRAY_CONCRETE));
        display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        display.setCustomName(ChatColor.GRAY + "SKIP VOTING");
        display.setCustomNameVisible(true);
        skipInteractionId = interaction.getUniqueId();
        skipDisplayId = display.getUniqueId();
        if (cleanupTask != null) cleanupTask.cancel();
        cleanupTask = org.bukkit.Bukkit.getScheduler().runTaskTimer(
                org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass()), () -> {
                    if (game.getPhase() == GameManager.Phase.MEETING) return;
                    org.bukkit.entity.Entity interactionEntity = org.bukkit.Bukkit.getEntity(skipInteractionId);
                    org.bukkit.entity.Entity displayEntity = org.bukkit.Bukkit.getEntity(skipDisplayId);
                    if (interactionEntity != null) interactionEntity.remove();
                    if (displayEntity != null) displayEntity.remove();
                    skipInteractionId = null;
                    skipDisplayId = null;
                    firstClickAt.clear();
                    firstTarget.clear();
                    cleanupTask.cancel();
                    cleanupTask = null;
                }, 10L, 10L);
    }
}
