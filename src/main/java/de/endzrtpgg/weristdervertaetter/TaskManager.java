package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TaskManager implements Listener {
    private static final List<String> TASKS = List.of(
            "Kabel verbinden", "Daten hochladen", "Schilde kalibrieren",
            "Proben sortieren", "Asteroiden prüfen", "Sicherung zurücksetzen"
    );

    private final GameManager game;
    private final Map<UUID, Map<String, Integer>> progress = new HashMap<>();
    private final BossBar taskBar = Bukkit.createBossBar(
            ChatColor.GREEN + "Crew-Aufgaben", BarColor.GREEN, BarStyle.SOLID
    );

    public TaskManager(GameManager game) {
        this.game = game;
    }

    public void startRound() {
        progress.clear();
        List<String> pool = new ArrayList<>(TASKS);
        Collections.shuffle(pool);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!game.isCrewPlayer(player.getUniqueId())) continue;
            Map<String, Integer> assigned = new HashMap<>();
            for (int i = 0; i < 3; i++) assigned.put(pool.get(i), 0);
            progress.put(player.getUniqueId(), assigned);
            taskBar.addPlayer(player);
        }
        for (Player player : Bukkit.getOnlinePlayers()) updateScoreboard(player);
        updateBar();
    }

    public void openTasks(Player player) {
        if (!game.isRunning() || !game.isCrewPlayer(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Aufgaben sind nur für Crewmitglieder während einer laufenden Runde verfügbar.");
            return;
        }
        Map<String, Integer> assigned = progress.get(player.getUniqueId());
        if (assigned == null) {
            player.sendMessage(ChatColor.RED + "Dir wurden keine Aufgaben zugewiesen.");
            return;
        }
        TaskMenuHolder holder = new TaskMenuHolder(null);
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_GREEN + "Deine Aufgaben");
        holder.inventory = inventory;
        int slot = 10;
        for (Map.Entry<String, Integer> entry : assigned.entrySet()) {
            ItemStack item = new ItemStack(entry.getValue() >= 5 ? Material.LIME_CONCRETE : Material.YELLOW_CONCRETE);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName((entry.getValue() >= 5 ? ChatColor.GREEN : ChatColor.YELLOW) + entry.getKey());
            meta.setLore(List.of(ChatColor.GRAY + "Fortschritt: " + Math.min(5, entry.getValue()) + "/5",
                    ChatColor.AQUA + "Klicken zum Bearbeiten"));
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            holder.taskBySlot.put(slot, entry.getKey());
            slot += 2;
        }
        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof TaskMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (holder.taskName == null) {
            String task = holder.taskBySlot.get(event.getRawSlot());
            if (task == null) return;
            openChallenge(player, task);
        } else if (event.getRawSlot() == 13) {
            Map<String, Integer> assigned = progress.get(player.getUniqueId());
            if (assigned == null || assigned.getOrDefault(holder.taskName, 5) >= 5) return;
            int next = assigned.get(holder.taskName) + 1;
            assigned.put(holder.taskName, next);
            updateBar();
            updateScoreboard(player);
            if (next >= 5) {
                player.sendMessage(ChatColor.GREEN + "Aufgabe erledigt: " + holder.taskName);
                if (game.isRunning()) openTasks(player); else player.closeInventory();
            } else {
                ItemStack item = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
                ItemMeta meta = item.getItemMeta();
                meta.setDisplayName(ChatColor.YELLOW + holder.taskName + " (" + next + "/5)");
                item.setItemMeta(meta);
                event.getInventory().setItem(13, item);
            }
        }
    }

    private void openChallenge(Player player, String task) {
        TaskMenuHolder holder = new TaskMenuHolder(task);
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_GREEN + "Aufgabe: " + task);
        holder.inventory = inventory;
        ItemStack item = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GREEN + "Klicke 5-mal zum Abschließen (0/5)");
        item.setItemMeta(meta);
        inventory.setItem(13, item);
        player.openInventory(inventory);
    }

    private void updateScoreboard(Player player) {
        GameManager.Role role = game.getRole(player.getUniqueId());
        if (role == null) return;
        var manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        Scoreboard board = manager.getNewScoreboard();
        Objective objective = board.registerNewObjective("amongus_hud", "dummy", ChatColor.RED + "" + ChatColor.BOLD + "IMPOSTER");
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        int score = 15;
        objective.getScore(ChatColor.DARK_GRAY + "----------------").setScore(score--);
        objective.getScore(ChatColor.YELLOW + "Rolle:").setScore(score--);
        objective.getScore(ChatColor.WHITE + "- " + role.name()).setScore(score--);
        objective.getScore(ChatColor.DARK_GRAY + "---------------- ").setScore(score--);
        objective.getScore(ChatColor.GREEN + "Aufgaben").setScore(score--);
        Map<String, Integer> assigned = progress.get(player.getUniqueId());
        if (assigned != null) {
            for (Map.Entry<String, Integer> entry : assigned.entrySet()) {
                String line = (entry.getValue() >= 5 ? ChatColor.GREEN : ChatColor.RED) + "- " + entry.getKey();
                objective.getScore(line).setScore(score--);
            }
        }
        while (score > 4) objective.getScore(ChatColor.GRAY + "-").setScore(score--);
        objective.getScore(ChatColor.DARK_GRAY + "----------------  ").setScore(score--);
        ItemStack chest = player.getInventory().getChestplate();
        String color = "Unbekannt";
        if (chest != null && chest.hasItemMeta() && chest.getItemMeta().hasDisplayName()) {
            color = ChatColor.stripColor(chest.getItemMeta().getDisplayName()).replace(" Crewmate", "");
        }
        objective.getScore(ChatColor.GOLD + "Farbe:").setScore(score--);
        objective.getScore(ChatColor.WHITE + "- " + color).setScore(score);
        player.setScoreboard(board);
        if (assigned != null) {
            long done = assigned.values().stream().filter(value -> value >= 5).count();
            player.sendActionBar(ChatColor.AQUA + "Aufgaben: " + done + "/" + assigned.size());
        } else {
            player.sendActionBar(ChatColor.RED + "Rolle: " + role.name());
        }
    }

    private void updateBar() {
        int total = 0;
        int done = 0;
        for (Map<String, Integer> assigned : progress.values()) {
            total += assigned.size() * 5;
            for (int value : assigned.values()) done += Math.min(5, value);
        }
        taskBar.setProgress(total == 0 ? 0.0 : Math.min(1.0, (double) done / total));
        taskBar.setTitle(ChatColor.GREEN + "Crew-Aufgaben: " + done + "/" + total);
        if (total > 0 && done >= total) game.finishByTasks();
        for (Player player : Bukkit.getOnlinePlayers()) updateScoreboard(player);
    }

    private static final class TaskMenuHolder implements InventoryHolder {
        private final String taskName;
        private final Map<Integer, String> taskBySlot = new HashMap<>();
        private Inventory inventory;

        private TaskMenuHolder(String taskName) { this.taskName = taskName; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
