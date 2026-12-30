package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Configurable paired vents. Admins register existing vent blocks with
 * /amongus vent add <id>; players use the registered blocks in-game.
 */
public final class VentManager implements Listener {
    private final JavaPlugin plugin;
    private final GameManager game;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public VentManager(JavaPlugin plugin, GameManager game) {
        this.plugin = plugin;
        this.game = game;
    }

    public void addVent(Player admin, String id) {
        if (!id.matches("[a-zA-Z0-9_-]+")) {
            admin.sendMessage(ChatColor.RED + "Vent-ID: nur Buchstaben, Zahlen, _ und -.");
            return;
        }
        Block block = admin.getTargetBlockExact(6);
        if (block == null) {
            admin.sendMessage(ChatColor.RED + "Schaue innerhalb von 6 Blöcken auf einen Vent-Block.");
            return;
        }
        String base = "vents." + id;
        List<Map<?, ?>> raw = plugin.getConfig().getMapList(base + ".points");
        List<Map<String, Object>> points = new ArrayList<>();
        for (Map<?, ?> point : raw) {
            Map<String, Object> copy = new HashMap<>();
            for (Map.Entry<?, ?> entry : point.entrySet()) {
                copy.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            points.add(copy);
        }
        Location loc = block.getLocation();
        Map<String, Object> point = new HashMap<>();
        point.put("world", loc.getWorld().getName());
        point.put("x", loc.getBlockX());
        point.put("y", loc.getBlockY());
        point.put("z", loc.getBlockZ());
        points.add(point);
        plugin.getConfig().set(base + ".points", points);
        plugin.saveConfig();
        admin.sendMessage(ChatColor.GREEN + "Vent '" + id + "' registriert (" + points.size()
                + " Verbindungspunkt/e). Mindestens 2 Punkte verbinden den Vent.");
    }

    @EventHandler
    public void onVentUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Player player = event.getPlayer();
        if (!game.isRunning() || !game.isAlivePlayer(player.getUniqueId())) return;
        Block clicked = event.getClickedBlock();
        for (String id : plugin.getConfig().getConfigurationSection("vents") == null
                ? List.<String>of()
                : plugin.getConfig().getConfigurationSection("vents").getKeys(false)) {
            List<Map<?, ?>> points = plugin.getConfig().getMapList("vents." + id + ".points");
            int current = -1;
            for (int i = 0; i < points.size(); i++) {
                Map<?, ?> p = points.get(i);
                if (clicked.getWorld().getName().equals(String.valueOf(p.get("world")))
                        && number(p.get("x")) == clicked.getX()
                        && number(p.get("y")) == clicked.getY()
                        && number(p.get("z")) == clicked.getZ()) {
                    current = i;
                    break;
                }
            }
            if (current < 0 || points.size() < 2) continue;
            GameManager.Role role = game.getRole(player.getUniqueId());
            boolean impostor = role == GameManager.Role.IMPOSTOR || role == GameManager.Role.SHAPESHIFTER
                    || role == GameManager.Role.PHANTOM || role == GameManager.Role.VIPER;
            boolean engineer = role == GameManager.Role.ENGINEER;
            if (!impostor && !engineer) {
                player.sendMessage(ChatColor.RED + "Deine Rolle kann keine Vents benutzen.");
                return;
            }
            long now = System.currentTimeMillis();
            long ready = cooldowns.getOrDefault(player.getUniqueId(), 0L);
            if (now < ready) {
                player.sendMessage(ChatColor.RED + "Vent-Cooldown: " + ((ready - now + 999) / 1000) + "s.");
                return;
            }
            int next = (current + 1) % points.size();
            Map<?, ?> destination = points.get(next);
            World world = Bukkit.getWorld(String.valueOf(destination.get("world")));
            if (world == null) return;
            Location target = new Location(world, number(destination.get("x")) + 0.5,
                    number(destination.get("y")) + 1.0, number(destination.get("z")) + 0.5,
                    player.getLocation().getYaw(), player.getLocation().getPitch());
            event.setCancelled(true);
            player.teleport(target);
            cooldowns.put(player.getUniqueId(), now + (engineer ? 30_000L : 10_000L));
            player.sendMessage(ChatColor.DARK_GRAY + "Du hast Vent '" + id + "' benutzt.");
            return;
        }
    }

    private int number(Object value) {
        return value instanceof Number n ? n.intValue() : Integer.MIN_VALUE;
    }
}
