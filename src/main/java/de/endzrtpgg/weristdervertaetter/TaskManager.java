package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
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
    private static final Map<String, String> TASK_NAMES = Map.of(\n            "kabel", "Kabel verbinden", "daten", "Daten hochladen",\n            "schilde", "Schilde kalibrieren", "proben", "Proben sortieren",\n            "asteroiden", "Asteroiden prüfen", "sicherung", "Sicherung zurücksetzen"\n    );\n    private static final List<String> TASK_IDS = List.of("kabel", "daten", "schilde", "proben", "asteroiden", "sicherung");\n    private static final List<String> TASKS = List.of(
            "Kabel verbinden", "Daten hochladen", "Schilde kalibrieren",
            "Proben sortieren", "Asteroiden prüfen", "Sicherung zurücksetzen"
    );

    private final GameManager game;
    private final JavaPlugin plugin;
    private String activeSabotage;
    private int sabotageSeconds;
    private BukkitTask sabotageTask;
    private final java.util.Set<UUID> repairs = new java.util.HashSet<>();
    private final Map<Location, BlockData> closedDoors = new HashMap<>();
    private final Map<UUID, Map<String, Integer>> progress = new HashMap<>();
    private final BossBar taskBar = Bukkit.createBossBar(
            ChatColor.GREEN + "Crew-Aufgaben", BarColor.GREEN, BarStyle.SOLID
    );

    public TaskManager(GameManager game, JavaPlugin plugin) {
        this.game = game;
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (game.getPhase() == GameManager.Phase.RUNNING) {
                pruneEliminatedTaskAssignments();
                updateBar();
            } else {
                taskBar.removeAll();
                if (activeSabotage != null) clearSabotage();
            }
        }, 20L, 20L);
    }

    private void pruneEliminatedTaskAssignments() {
        for (Map.Entry<UUID, Map<String, Integer>> entry : progress.entrySet()) {
            if (game.isAlivePlayer(entry.getKey())) continue;
            entry.getValue().entrySet().removeIf(task -> task.getValue() < 5);
        }
    }

    public void startRound() {
        clearSabotage();
        progress.clear();
        taskBar.removeAll();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!game.isCrewPlayer(player.getUniqueId())) continue;
            List<String> pool = new ArrayList<>(TASKS);
            Collections.shuffle(pool);
            Map<String, Integer> assigned = new java.util.LinkedHashMap<>();
            for (int i = 0; i < 5; i++) assigned.put(pool.get(i), 0);
            progress.put(player.getUniqueId(), assigned);
            taskBar.addPlayer(player);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (game.getRole(player.getUniqueId()) == null) continue;
            player.getInventory().setItem(0, namedItem(Material.BOOK, ChatColor.GREEN + "Aufgaben"));
            if (game.isImpostorPlayer(player.getUniqueId())) {
                player.getInventory().setItem(1, namedItem(Material.REDSTONE, ChatColor.RED + "Sabotage"));
            } else {
                player.getInventory().setItem(1, namedItem(Material.BELL, ChatColor.GOLD + "Notfallmeeting"));
            }
            player.getInventory().setItem(2, namedItem(Material.BLAZE_POWDER, ChatColor.LIGHT_PURPLE + "Fähigkeit"));
            updateScoreboard(player);
        }
        updateBar();
    }

    public void openTasks(Player player) {
        if (!game.isRunning() || !game.isAlivePlayer(player.getUniqueId())
                || !game.isCrewPlayer(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Aufgaben sind nur für lebende Crewmitglieder während einer laufenden Runde verfügbar.");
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


    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onRoundItemUse(PlayerInteractEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (!game.isRunning()) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        if ("Aufgaben".equals(name) && game.isCrewPlayer(player.getUniqueId())) {
            event.setCancelled(true);
            openTasks(player);
        } else if ("Sabotage".equals(name) && game.isAlivePlayer(player.getUniqueId()) && game.isImpostorPlayer(player.getUniqueId())) {
            event.setCancelled(true);
            openSabotageMenu(player);
        } else if ("Notfallmeeting".equals(name) && game.isAlivePlayer(player.getUniqueId())) {
            event.setCancelled(true);
            game.emergency(player);
        } else if ("Fähigkeit".equals(name) && game.isAlivePlayer(player.getUniqueId())) {
            event.setCancelled(true);
            player.performCommand("amongus ability");
        }
    }

    private void startSabotage(Player impostor, String choice) {
        if (activeSabotage != null) {
            impostor.sendMessage(ChatColor.RED + "Es läuft bereits eine Sabotage: " + activeSabotage);
            return;
        }
        if (!game.isRunning()) return;
        activeSabotage = choice;
        sabotageSeconds = (choice.contains("Reaktor") || choice.contains("Sauerstoff")) ? 30 : 45;
        repairs.clear();
        if (choice.contains("Türen")) closeNearbyDoors(impostor);
        Bukkit.broadcastMessage(ChatColor.RED + "☠ Sabotage: " + choice + "! Crew, behebt sie mit /amongus fix.");
        impostor.sendMessage(ChatColor.GREEN + "Sabotage aktiviert: " + choice);
        sabotageTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!game.isRunning() || activeSabotage == null) {
                clearSabotage();
                return;
            }
            if ((activeSabotage.contains("Licht") || activeSabotage.contains("Elektrik"))) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (game.isCrewPlayer(online.getUniqueId()) && game.isAlivePlayer(online.getUniqueId()))
                        online.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0, true, false, false));
                }
            } else if ((activeSabotage.contains("Kommunikation") || activeSabotage.contains("Weitere Sabotage"))) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (game.isCrewPlayer(online.getUniqueId()) && game.isAlivePlayer(online.getUniqueId()))
                        online.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 0, true, false, false));
                }
            } else if (activeSabotage.contains("Mushroom")) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (game.isCrewPlayer(online.getUniqueId()) && game.isAlivePlayer(online.getUniqueId())) {
                        online.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 50, 0, true, false, false));
                        online.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, true, false, false));
                    }
                }
            }
            sabotageSeconds--;
            if (sabotageSeconds <= 0) {
                boolean critical = activeSabotage.contains("Reaktor") || activeSabotage.contains("Sauerstoff");
                String failed = activeSabotage;
                clearSabotage();
                if (critical) game.finishByImpostors("Die Crew hat " + failed + " nicht rechtzeitig repariert.");
                else Bukkit.broadcastMessage(ChatColor.YELLOW + "Die Sabotage " + failed + " ist ausgelaufen.");
            }
        }, 0L, 20L);
    }

    public void fixSabotage(Player player) {
        if (!game.isRunning() || !game.isCrewPlayer(player.getUniqueId()) || !game.isAlivePlayer(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Nur lebende Crewmitglieder können Sabotagen beheben.");
            return;
        }
        if (activeSabotage == null) {
            player.sendMessage(ChatColor.GRAY + "Aktuell gibt es keine aktive Sabotage.");
            return;
        }
        if (!repairs.add(player.getUniqueId())) {
            player.sendMessage(ChatColor.YELLOW + "Du hast bei dieser Sabotage bereits geholfen.");
            return;
        }
        int needed = (activeSabotage.contains("Reaktor") || activeSabotage.contains("Sauerstoff")) ? 2 : 1;
        Bukkit.broadcastMessage(ChatColor.GREEN + player.getName() + " hilft bei der Reparatur (" + repairs.size() + "/" + needed + ").");
        if (repairs.size() >= needed) {
            String fixed = activeSabotage;
            clearSabotage();
            Bukkit.broadcastMessage(ChatColor.GREEN + "Sabotage behoben: " + fixed + "!");
        }
    }

    private void closeNearbyDoors(Player impostor) {
        Location center = impostor.getLocation();
        for (int x = -12; x <= 12; x++) {
            for (int y = -5; y <= 5; y++) {
                for (int z = -12; z <= 12; z++) {
                    Block block = center.getWorld().getBlockAt(center.getBlockX() + x,
                            center.getBlockY() + y, center.getBlockZ() + z);
                    if (!(block.getBlockData() instanceof Door door) || !door.isOpen()) continue;
                    closedDoors.putIfAbsent(block.getLocation(), block.getBlockData().clone());
                    door.setOpen(false);
                    block.setBlockData(door, false);
                }
            }
        }
        impostor.sendMessage(ChatColor.RED + "Türen in deiner Nähe wurden verriegelt.");
    }

    private void restoreDoors() {
        for (Map.Entry<Location, BlockData> entry : closedDoors.entrySet()) {
            entry.getKey().getBlock().setBlockData(entry.getValue(), false);
        }
        closedDoors.clear();
    }

    private void clearSabotage() {
        restoreDoors();
        activeSabotage = null;
        sabotageSeconds = 0;
        repairs.clear();
        if (sabotageTask != null) {
            sabotageTask.cancel();
            sabotageTask = null;
        }
    }

    private void openSabotageMenu(Player player) {
        Inventory inventory = Bukkit.createInventory(new SabotageMenuHolder(), 27, ChatColor.DARK_RED + "Impostor - Sabotage");
        Material[] icons = {Material.REDSTONE_TORCH, Material.IRON_DOOR, Material.COMPARATOR, Material.TNT,
                Material.WATER_BUCKET, Material.BROWN_MUSHROOM, Material.LEVER, Material.REPEATER};
        String[] names = {"Licht sabotieren", "Türen schließen", "Kommunikation sabotieren", "Reaktor sabotieren",
                "Sauerstoff sabotieren", "Mushroom Mixup", "Elektrik sabotieren", "Weitere Sabotage"};
        for (int i = 0; i < names.length; i++) {
            ItemStack item = new ItemStack(icons[i]);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.RED + names[i]);
            meta.setLore(List.of(ChatColor.GRAY + "Sabotage auswählen"));
            item.setItemMeta(meta);
            inventory.setItem(i + 9, item);
        }
        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder(false) instanceof SabotageMenuHolder) {
            event.setCancelled(true);
            if (!game.isRunning()) {
                if (event.getWhoClicked() instanceof Player player) player.closeInventory();
                return;
            }
            if (event.getWhoClicked() instanceof Player player && game.isAlivePlayer(player.getUniqueId()) && game.isImpostorPlayer(player.getUniqueId()) && event.getRawSlot() >= 9 && event.getRawSlot() <= 16) {
                ItemStack selected = event.getInventory().getItem(event.getRawSlot());
                if (selected != null && selected.hasItemMeta()) startSabotage(player, ChatColor.stripColor(selected.getItemMeta().getDisplayName()));
                player.closeInventory();
            }
            return;
        }
        if (!(event.getInventory().getHolder(false) instanceof TaskMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!game.isRunning()) {
            player.closeInventory();
            return;
        }
        if (!game.isAlivePlayer(player.getUniqueId()) || !game.isCrewPlayer(player.getUniqueId())) {
            player.closeInventory();
            return;
        }
        if (holder.taskName == null) {
            String task = holder.taskBySlot.get(event.getRawSlot());
            if (task == null) return;
            openChallenge(player, task);
        } else {
            int clicked = event.getRawSlot();
            if (clicked < 9 || clicked > 17 || clicked % 2 == 0) return;

            if (holder.taskName.equals("Asteroiden prüfen")) {
                if (!holder.clickedSlots.add(clicked)) return;
                ItemStack asteroid = event.getInventory().getItem(clicked);
                if (asteroid != null) {
                    ItemStack cleared = new ItemStack(Material.GRAY_CONCRETE);
                    ItemMeta clearedMeta = cleared.getItemMeta();
                    clearedMeta.setDisplayName(ChatColor.GRAY + "Asteroid geprüft");
                    cleared.setItemMeta(clearedMeta);
                    event.getInventory().setItem(clicked, cleared);
                }
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.2f);
                player.sendActionBar(ChatColor.AQUA + "Asteroiden geprüft: " + holder.clickedSlots.size() + "/5");
                if (holder.clickedSlots.size() < 5) return;
            } else {
                if (clicked != holder.sequence[holder.sequenceIndex]) {
                    holder.sequenceIndex = 0;
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.7f);
                    player.sendActionBar(ChatColor.RED + "Falsche Reihenfolge! Versuch es erneut.");
                    return;
                }
                holder.sequenceIndex++;
                player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.0f + holder.sequenceIndex * 0.15f);
                if (holder.sequenceIndex < holder.sequence.length) {
                    player.sendActionBar(ChatColor.AQUA + "Fortschritt: " + holder.sequenceIndex + "/5");
                    return;
                }
            }

            Map<String, Integer> assigned = progress.get(player.getUniqueId());
            if (assigned == null || assigned.getOrDefault(holder.taskName, 5) >= 5) return;
            int next = assigned.get(holder.taskName) + 1;
            assigned.put(holder.taskName, next);
            updateBar();
            updateScoreboard(player);
            player.sendActionBar(ChatColor.AQUA + holder.taskName + ": " + next + "/5");
            if (next >= 5) {
                player.sendMessage(ChatColor.GREEN + "Aufgabe erledigt: " + holder.taskName);
                player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                player.sendTitle(ChatColor.GREEN + "Aufgabe erledigt!", ChatColor.YELLOW + holder.taskName, 5, 35, 10);
                if (game.isRunning()) openTasks(player); else player.closeInventory();
            } else {
                player.sendMessage(ChatColor.YELLOW + "Minispiel geschafft! Öffne die Aufgabe erneut für den nächsten Durchgang.");
                openTasks(player);
            }
        }
    }

    public void openChallenge(Player player, String task) {
        TaskMenuHolder holder = new TaskMenuHolder(task);
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_GREEN + "Minispiel: " + task);
        holder.inventory = inventory;
        int[] slots = {9, 11, 13, 15, 17};
        List<Integer> order = new ArrayList<>(List.of(9, 11, 13, 15, 17));
        Collections.shuffle(order);

        Material[] materials;
        String[] labels;
        String instruction;
        if (task.equals("Daten hochladen")) {
            materials = new Material[]{Material.LIME_STAINED_GLASS, Material.LIME_STAINED_GLASS_PANE,
                    Material.EMERALD, Material.GREEN_CONCRETE, Material.LIME_CONCRETE};
            labels = new String[]{"Paket A", "Paket B", "Paket C", "Paket D", "Paket E"};
            instruction = "Lade die Datenpakete in der Reihenfolge hoch:";
        } else if (task.equals("Schilde kalibrieren")) {
            materials = new Material[]{Material.SHIELD, Material.SHIELD, Material.SHIELD, Material.SHIELD, Material.SHIELD};
            labels = new String[]{"Schild Nord", "Schild Ost", "Schild Süd", "Schild West", "Kern"};
            instruction = "Kalibriere die Schilde in der angezeigten Reihenfolge:";
        } else if (task.equals("Proben sortieren")) {
            materials = new Material[]{Material.REDSTONE, Material.AMETHYST_SHARD, Material.QUARTZ,
                    Material.GLOWSTONE_DUST, Material.DIAMOND};
            labels = new String[]{"Probe 1", "Probe 2", "Probe 3", "Probe 4", "Probe 5"};
            order = new ArrayList<>(List.of(9, 11, 13, 15, 17));
            instruction = "Sortiere die Proben von 1 bis 5:";
        } else if (task.equals("Asteroiden prüfen")) {
            materials = new Material[]{Material.FIRE_CHARGE, Material.FIRE_CHARGE, Material.FIRE_CHARGE,
                    Material.FIRE_CHARGE, Material.FIRE_CHARGE};
            labels = new String[]{"Asteroid A", "Asteroid B", "Asteroid C", "Asteroid D", "Asteroid E"};
            instruction = "Zerstöre die markierten Asteroiden in dieser Reihenfolge:";
        } else if (task.equals("Sicherung zurücksetzen")) {
            materials = new Material[]{Material.LEVER, Material.LEVER, Material.LEVER, Material.LEVER, Material.LEVER};
            labels = new String[]{"Schalter 1", "Schalter 2", "Schalter 3", "Schalter 4", "Schalter 5"};
            instruction = "Schalte die Sicherungen in der richtigen Reihenfolge:";
        } else {
            materials = new Material[]{Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE,
                    Material.GREEN_CONCRETE, Material.PURPLE_CONCRETE};
            labels = new String[]{"Rot", "Blau", "Gelb", "Grün", "Lila"};
            instruction = "Verbinde die Kabel in der angezeigten Reihenfolge:";
        }

        for (int i = 0; i < holder.sequence.length; i++) holder.sequence[i] = order.get(i);
        for (int i = 0; i < slots.length; i++) {
            ItemStack item = new ItemStack(materials[i]);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.WHITE + labels[i]);
            meta.setLore(List.of(ChatColor.GRAY + "Station " + (i + 1), ChatColor.YELLOW + "Klicken zum Ausführen"));
            item.setItemMeta(meta);
            inventory.setItem(slots[i], item);
        }

        ItemStack info = new ItemStack(Material.PAPER);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.setDisplayName(ChatColor.YELLOW + task);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + instruction);
        lore.add(ChatColor.AQUA + order.stream()
                .map(slot -> labels[slotsIndex(slot)])
                .collect(java.util.stream.Collectors.joining(" → ")));
        lore.add(ChatColor.GRAY + "Falscher Klick setzt die Reihenfolge zurück.");
        infoMeta.setLore(lore);
        info.setItemMeta(infoMeta);
        inventory.setItem(4, info);
        player.openInventory(inventory);
    }

    private int slotsIndex(int slot) {
        return switch (slot) { case 9 -> 0; case 11 -> 1; case 13 -> 2; case 15 -> 3; default -> 4; };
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
        int[] overall = getOverallProgress();
        objective.getScore(ChatColor.AQUA + "Gesamt: " + overall[0] + "/" + overall[1]).setScore(score--);
        Map<String, Integer> assigned = progress.get(player.getUniqueId());
        if (assigned != null) {
            for (Map.Entry<String, Integer> entry : assigned.entrySet()) {
                String line = (entry.getValue() >= 5 ? ChatColor.GREEN : ChatColor.RED) + "- " + entry.getKey() + ChatColor.values()[Math.floorMod(entry.getKey().hashCode(), ChatColor.values().length)];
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

    private int[] getOverallProgress() {
        int total = 0;
        int done = 0;
        for (Map<String, Integer> assigned : progress.values()) {
            total += assigned.size() * 5;
            for (int value : assigned.values()) done += Math.min(5, value);
        }
        return new int[]{done, total};
    }

    private void updateBar() {
        int[] overall = getOverallProgress();
        int done = overall[0];
        int total = overall[1];
        taskBar.setProgress(total == 0 ? 0.0 : Math.min(1.0, (double) done / total));
        taskBar.setTitle(ChatColor.GREEN + "Crew-Aufgaben: " + done + "/" + total);
        if (total > 0 && done >= total) game.finishByTasks();
        for (Player player : Bukkit.getOnlinePlayers()) updateScoreboard(player);
        if (game.getPhase() == GameManager.Phase.ENDED) taskBar.removeAll();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (progress.remove(playerId) != null) {
            taskBar.removePlayer(event.getPlayer());
            if (game.isRunning()) updateBar();
        }
    }

    private boolean isRoundItem(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        return name.equals("Aufgaben") || name.equals("Sabotage") || name.equals("Notfallmeeting")
                || name.equals("Fähigkeit");
    }

    @EventHandler
    public void protectRoundItems(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || game.getRole(player.getUniqueId()) == null) return;
        if (event.getClickedInventory() == player.getInventory() && event.getSlot() <= 2) {
            event.setCancelled(true);
        }
        if (event.getHotbarButton() >= 0 && event.getHotbarButton() <= 2) event.setCancelled(true);
        if (isRoundItem(event.getCurrentItem()) || isRoundItem(event.getCursor())) event.setCancelled(true);
    }

    @EventHandler
    public void protectRoundItemDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || game.getRole(player.getUniqueId()) == null) return;
        if (event.getRawSlots().stream().anyMatch(slot -> slot < player.getInventory().getSize() && (slot == 0 || slot == 1 || slot == 2))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void protectRoundItemDrop(PlayerDropItemEvent event) {
        if (game.getRole(event.getPlayer().getUniqueId()) != null && isRoundItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "Runden-Items können nicht weggeworfen werden.");
        }
    }

    @EventHandler
    public void protectRoundItemSwap(PlayerSwapHandItemsEvent event) {
        if (game.getRole(event.getPlayer().getUniqueId()) != null &&
                (isRoundItem(event.getMainHandItem()) || isRoundItem(event.getOffHandItem()))) {
            event.setCancelled(true);
        }
    }

    private static final class SabotageMenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private static final class TaskMenuHolder implements InventoryHolder {
        private final String taskName;
        private final Map<Integer, String> taskBySlot = new HashMap<>();
        private final int[] sequence = new int[5];
        private int sequenceIndex;
        private final java.util.Set<Integer> clickedSlots = new java.util.HashSet<>();
        private Inventory inventory;

        private TaskMenuHolder(String taskName) { this.taskName = taskName; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
