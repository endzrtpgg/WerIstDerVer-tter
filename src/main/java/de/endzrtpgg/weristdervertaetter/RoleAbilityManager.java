package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;

/**
 * Cooldown-based active abilities for roles that have a concrete vanilla
 * implementation. Other roles retain their passive/meeting/vent mechanics.
 */
public final class RoleAbilityManager {
    private final JavaPlugin plugin;
    private final GameManager game;
    private final Map<UUID, Long> readyAt = new HashMap<>();
    private final Set<UUID> hiddenPhantoms = new HashSet<>();

    public RoleAbilityManager(JavaPlugin plugin, GameManager game) {
        this.plugin = plugin;
        this.game = game;
    }

    public void use(Player player) {
        if (!game.isRunning() || !game.isAlivePlayer(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Fähigkeiten sind nur lebend während einer Runde verfügbar.");
            return;
        }
        GameManager.Role role = game.getRole(player.getUniqueId());
        if (role == null) return;
        long now = System.currentTimeMillis();
        long ready = readyAt.getOrDefault(player.getUniqueId(), 0L);
        if (now < ready) {
            player.sendMessage(ChatColor.YELLOW + "Fähigkeit bereit in " + ((ready - now + 999) / 1000) + " Sekunden.");
            return;
        }

        switch (role) {
            case PHANTOM -> {
                UUID phantomId = player.getUniqueId();
                hiddenPhantoms.add(phantomId);
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 100, 0, true, false, false));
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                    if (!viewer.getUniqueId().equals(phantomId)) viewer.hidePlayer(plugin, player);
                }
                player.sendMessage(ChatColor.LIGHT_PURPLE + "Phantom: Du bist 5 Sekunden unsichtbar.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> restorePhantom(phantomId), 100L);
                cooldown(player, 45);
            }
            case SCIENTIST -> {
                int alive = 0;
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (game.isAlivePlayer(online.getUniqueId())) alive++;
                }
                player.sendMessage(ChatColor.AQUA + "Vitals: " + alive + " Spieler leben noch.");
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online != player && game.isAlivePlayer(online.getUniqueId())) {
                        online.sendActionBar(ChatColor.DARK_GRAY + "Vitals werden geprüft ...");
                    }
                }
                cooldown(player, 15);
            }
            case TRACKER -> {
                Player nearest = null;
                double best = Double.MAX_VALUE;
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online == player || !game.isAlivePlayer(online.getUniqueId())
                            || online.getWorld() != player.getWorld()) continue;
                    double distance = player.getLocation().distanceSquared(online.getLocation());
                    if (distance < best) {
                        best = distance;
                        nearest = online;
                    }
                }
                if (nearest == null) {
                    player.sendMessage(ChatColor.GRAY + "Kein lebender Spieler in deiner Welt.");
                    return;
                }
                Location target = nearest.getLocation();
                player.setCompassTarget(target);
                player.sendMessage(ChatColor.AQUA + "Tracker: Kompass zeigt zum nächsten Spieler (" +
                        (int) Math.sqrt(best) + " Blöcke entfernt).");
                cooldown(player, 25);
            }
            case DETECTIVE -> {
                org.bukkit.entity.ArmorStand nearestBody = null;
                double bestDistance = 144.0;
                for (org.bukkit.World world : Bukkit.getWorlds()) {
                    if (world != player.getWorld()) continue;
                    for (org.bukkit.entity.Entity entity : world.getEntities()) {
                        if (!(entity instanceof org.bukkit.entity.ArmorStand body)
                                || !body.getScoreboardTags().contains("amongus_corpse")) continue;
                        double distance = player.getLocation().distanceSquared(body.getLocation());
                        if (distance <= bestDistance) {
                            bestDistance = distance;
                            nearestBody = body;
                        }
                    }
                }
                if (nearestBody == null) {
                    player.sendMessage(ChatColor.GRAY + "Detective: Keine Leiche innerhalb von 12 Blöcken gefunden.");
                    return;
                }
                long ageSeconds = Math.max(0, nearestBody.getTicksLived() / 20L);
                String age = ageSeconds < 10 ? "sehr frisch" : ageSeconds < 30 ? "frisch" : "schon länger hier";
                player.sendMessage(ChatColor.YELLOW + "Forensik: Die Leiche ist " + age +
                        " (ungefähr " + ageSeconds + " Sekunden).");
                cooldown(player, 15);
            }
            case ENGINEER -> player.sendMessage(ChatColor.GREEN + "Engineer: Rechtsklick auf einen registrierten Vent-Block zum Reisen.");
            case NOISEMAKER -> player.sendMessage(ChatColor.YELLOW + "Noisemaker: Deine Ausscheidung alarmiert die Crew.");
            case SHAPESHIFTER -> {
                Player disguise = null;
                java.util.List<Player> candidates = new java.util.ArrayList<>();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online != player && game.isAlivePlayer(online.getUniqueId())
                            && online.getWorld() == player.getWorld()) candidates.add(online);
                }
                if (candidates.isEmpty()) {
                    player.sendMessage(ChatColor.GRAY + "Kein Spieler in deiner Welt, dessen Aussehen du übernehmen kannst.");
                    return;
                }
                disguise = candidates.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(candidates.size()));
                String assumedName = disguise.getName();
                player.setCustomName(ChatColor.WHITE + assumedName);
                player.setCustomNameVisible(true);
                player.sendMessage(ChatColor.RED + "Shapeshifter: Du gibst dich 10 Sekunden als " + assumedName + " aus.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        player.setCustomName(null);
                        player.setCustomNameVisible(false);
                    }
                }, 200L);
                cooldown(player, 35);
            }
            case VIPER -> player.sendMessage(ChatColor.DARK_GREEN + "Viper: Deine Opfer-Leichen verschwinden nach kurzer Zeit.");
            case IMPOSTOR -> player.sendMessage(ChatColor.RED + "Impostor: Nutze dein Sabotage-Item und töte aus kurzer Distanz.");
            case CREWMATE -> player.sendMessage(ChatColor.GREEN + "Crewmate: Erledige deine Aufgaben und melde Leichen.");
        }
    }

    public void clear() {
        readyAt.clear();
        for (UUID phantomId : new HashSet<>(hiddenPhantoms)) restorePhantom(phantomId);
    }

    private void restorePhantom(UUID phantomId) {
        if (!hiddenPhantoms.remove(phantomId)) return;
        Player phantom = Bukkit.getPlayer(phantomId);
        if (phantom == null) return;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.getUniqueId().equals(phantomId)) viewer.showPlayer(plugin, phantom);
        }
        phantom.removePotionEffect(PotionEffectType.INVISIBILITY);
    }

    private void cooldown(Player player, int seconds) {
        readyAt.put(player.getUniqueId(), System.currentTimeMillis() + seconds * 1000L);
        player.sendActionBar(ChatColor.GRAY + "Fähigkeit: " + seconds + "s Cooldown");
    }
}
