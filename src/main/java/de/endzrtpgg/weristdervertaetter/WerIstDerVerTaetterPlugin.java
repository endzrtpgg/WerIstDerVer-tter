package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class WerIstDerVerTaetterPlugin extends JavaPlugin
        implements Listener, CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatColor.AQUA + "[Among Us] " + ChatColor.GRAY;
    private WaitingRoomManager waitingRoomManager;
    private GameManager gameManager;
    private TaskManager taskManager;
    private VentManager ventManager;
    private RoleAbilityManager roleAbilityManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (getCommand("amongus") == null) {
            getLogger().severe("Command 'amongus' is missing from plugin.yml.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getCommand("amongus").setExecutor(this);
        getCommand("amongus").setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this, this);
        waitingRoomManager = new WaitingRoomManager(this);
        gameManager = new GameManager(this);
        taskManager = new TaskManager(gameManager, this);
        ventManager = new VentManager(this, gameManager);
        roleAbilityManager = new RoleAbilityManager(this, gameManager);
        getServer().getPluginManager().registerEvents(gameManager, this);
        getServer().getPluginManager().registerEvents(taskManager, this);
        getServer().getPluginManager().registerEvents(ventManager, this);
        getServer().getPluginManager().registerEvents(new GameInteractionListener(this, gameManager), this);
        getServer().getPluginManager().registerEvents(new MeetingInteractionListener(gameManager), this);
        getServer().getPluginManager().registerEvents(waitingRoomManager, this);

        var maps = getConfig().getConfigurationSection("maps");
        int mapCount = maps == null ? 0 : maps.getKeys(false).size();
        getLogger().info("WerIstDerVer-taetter enabled. Registered maps: " + mapCount);
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("join")) {
            joinActiveMap(sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("start")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + "Nur ein Spieler kann die Runde starten.");
                return true;
            }
            if (!player.hasPermission("amongus.admin")) {
                player.sendMessage(PREFIX + "Dafür hast du keine Berechtigung.");
                return true;
            }
            gameManager.start(player);
            if (gameManager.isRunning()) {
                roleAbilityManager.clear();
                for (Player participant : Bukkit.getOnlinePlayers()) {
                    if (gameManager.getRole(participant.getUniqueId()) != null) {
                        waitingRoomManager.beginGame(participant);
                    }
                }
                taskManager.startRound();
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("leave") && sender instanceof Player player) {
            waitingRoomManager.leave(player);
            gameManager.leave(player);
            player.sendMessage(PREFIX + "Du hast die Lobby verlassen.");
            return true;
        }

        if (args[0].equalsIgnoreCase("report") && sender instanceof Player player) {
            gameManager.report(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("emergency") && sender instanceof Player player) {
            gameManager.emergency(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("vote") && sender instanceof Player player) {
            player.sendMessage(PREFIX + "Schau im Meeting einen Spieler oder SKIP VOTING an und klicke zweimal links.");
            return true;
        }

        if (args[0].equalsIgnoreCase("tasks") && sender instanceof Player player) {
            taskManager.openTasks(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("ability") && sender instanceof Player player) {
            roleAbilityManager.use(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("fix") && sender instanceof Player player) {
            taskManager.fixSabotage(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("meeting")) {
            if (!(sender instanceof Player player) || !player.hasPermission("amongus.admin")) {
                sender.sendMessage(PREFIX + "Nur Admins können den Meeting-Skip-Punkt setzen.");
                return true;
            }
            if (args.length == 2 && args[1].equalsIgnoreCase("setskip")) {
                Location location = player.getLocation();
                getConfig().set("meeting.skip-location.world", location.getWorld().getName());
                getConfig().set("meeting.skip-location.x", location.getX());
                getConfig().set("meeting.skip-location.y", location.getY());
                getConfig().set("meeting.skip-location.z", location.getZ());
                getConfig().set("meeting.skip-location.yaw", location.getYaw());
                getConfig().set("meeting.skip-location.pitch", location.getPitch());
                saveConfig();
                player.sendMessage(PREFIX + "SKIP-VOTING-Position gespeichert.");
                return true;
            }
            sender.sendMessage(PREFIX + "Nutze /amongus meeting setskip (direkt über dem Buzzer).");
            return true;
        }

        if (args[0].equalsIgnoreCase("task")) {
            handleTaskCommand(sender, args);
            return true;
        }

        if (args[0].equalsIgnoreCase("vent")) {
            if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
                if (!(sender instanceof Player player) || !player.hasPermission("amongus.admin")) {
                    sender.sendMessage(PREFIX + "Nur Admins im Spiel können Vents registrieren.");
                    return true;
                }
                ventManager.addVent(player, args[2]);
                return true;
            }
            sender.sendMessage(PREFIX + "Admin: /amongus vent add <id> (Vent-Block ansehen).");
            return true;
        }

        if (args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(PREFIX + "Phase: " + gameManager.getPhase()
                    + " | Spieler: " + gameManager.getParticipantCount());
            return true;
        }

        if (args[0].equalsIgnoreCase("map")) {
            handleMapCommand(sender, args);
            return true;
        }

        sender.sendMessage(PREFIX + "Unbekannter Befehl. Nutze /amongus help.");
        return true;
    }

    private void handleTaskCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("amongus.admin")) {
            sender.sendMessage(PREFIX + "Nur Admins können Aufgabenstationen setzen.");
            return;
        }
        if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
            sender.sendMessage(PREFIX + "Task-IDs: kabel, daten, schilde, proben, asteroiden, sicherung");
            sender.sendMessage(PREFIX + "Setze den Block, den du ansiehst, mit /amongus task set <id>.");
            return;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("set")) {
            String id = args[2].toLowerCase();
            Map<String, String> names = Map.of(
                    "kabel", "Kabel verbinden", "daten", "Daten hochladen",
                    "schilde", "Schilde kalibrieren", "proben", "Proben sortieren",
                    "asteroiden", "Asteroiden prüfen", "sicherung", "Sicherung zurücksetzen");
            if (!names.containsKey(id)) {
                player.sendMessage(PREFIX + "Unbekannte Task-ID. Nutze /amongus task list.");
                return;
            }
            org.bukkit.block.Block block = player.getTargetBlockExact(6);
            if (block == null) {
                player.sendMessage(PREFIX + "Sieh innerhalb von 6 Blöcken direkt auf den Stationsblock.");
                return;
            }
            String path = "task-stations." + id;
            getConfig().set(path + ".world", block.getWorld().getName());
            getConfig().set(path + ".x", block.getX());
            getConfig().set(path + ".y", block.getY());
            getConfig().set(path + ".z", block.getZ());
            saveConfig();
            player.sendMessage(PREFIX + "Station '" + names.get(id) + "' gespeichert: "
                    + block.getX() + ", " + block.getY() + ", " + block.getZ());
            return;
        }
        sender.sendMessage(PREFIX + "Nutze /amongus task <list|set <id>>.");
    }

    private void handleMapCommand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + "Nutze /amongus map <list|add|set|setspawn|gui>.");
            return;
        }

        String action = args[1].toLowerCase();

        if (action.equals("list")) {
            listMaps(sender);
            return;
        }

        if (action.equals("gui")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + "Dieses Menü können nur Spieler öffnen.");
                return;
            }
            if (!sender.hasPermission("amongus.admin")) {
                sender.sendMessage(PREFIX + "Dafür hast du keine Berechtigung.");
                return;
            }
            openMapMenu(player);
            return;
        }

        if (!sender.hasPermission("amongus.admin")) {
            sender.sendMessage(PREFIX + "Dafür hast du keine Berechtigung.");
            return;
        }

        if (action.equals("add")) {
            if (args.length < 4) {
                sender.sendMessage(PREFIX + "Nutze /amongus map add <id> <weltname>.");
                return;
            }
            addMap(sender, args[2], args[3]);
            return;
        }

        if (action.equals("set")) {
            if (args.length < 3) {
                sender.sendMessage(PREFIX + "Nutze /amongus map set <id>.");
                return;
            }
            setActiveMap(sender, args[2]);
            return;
        }

        if (action.equals("setspawn")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + "Nur Spieler können einen Spawnpunkt setzen.");
                return;
            }
            if (args.length < 3) {
                sender.sendMessage(PREFIX + "Nutze /amongus map setspawn <id>.");
                return;
            }
            setMapSpawn(player, args[2]);
            return;
        }

        sender.sendMessage(PREFIX + "Unbekannte Map-Aktion. Nutze /amongus map list.");
    }

    private void addMap(CommandSender sender, String id, String worldName) {
        if (!id.matches("[a-zA-Z0-9_-]+")) {
            sender.sendMessage(PREFIX + "Die Map-ID darf nur Buchstaben, Zahlen, _ und - enthalten.");
            return;
        }

        String path = "maps." + id;
        if (getConfig().isConfigurationSection(path)) {
            sender.sendMessage(PREFIX + "Diese Map-ID ist bereits registriert.");
            return;
        }

        World world = loadExistingWorld(worldName);

        if (world == null) {
            sender.sendMessage(PREFIX + "Welt '" + worldName + "' konnte nicht geladen werden.");
            return;
        }

        getConfig().set(path + ".world", world.getName());
        getConfig().set(path + ".spawn", null);
        saveConfig();
        sender.sendMessage(PREFIX + "Map '" + id + "' wurde mit der vorhandenen Welt '"
                + world.getName() + "' registriert. Setze jetzt den Spawn mit /amongus map setspawn " + id + ".");
    }

    private void setActiveMap(CommandSender sender, String id) {
        String path = "maps." + id;
        if (!getConfig().isConfigurationSection(path)) {
            sender.sendMessage(PREFIX + "Diese Map ist nicht registriert.");
            return;
        }

        World world = getMapWorld(id);
        if (world == null) {
            sender.sendMessage(PREFIX + "Die Welt dieser Map konnte nicht geladen werden.");
            return;
        }

        getConfig().set("active-map", id);
        saveConfig();
        sender.sendMessage(PREFIX + "Aktive Map ist jetzt '" + id + "'. Welt: " + world.getName() + ".");
    }

    private void setMapSpawn(Player player, String id) {
        String path = "maps." + id;
        if (!getConfig().isConfigurationSection(path)) {
            player.sendMessage(PREFIX + "Diese Map ist nicht registriert.");
            return;
        }

        Location location = player.getLocation();
        getConfig().set(path + ".spawn.world", location.getWorld().getName());
        getConfig().set(path + ".spawn.x", location.getX());
        getConfig().set(path + ".spawn.y", location.getY());
        getConfig().set(path + ".spawn.z", location.getZ());
        getConfig().set(path + ".spawn.yaw", location.getYaw());
        getConfig().set(path + ".spawn.pitch", location.getPitch());
        saveConfig();
        player.sendMessage(PREFIX + "Spawnpunkt für '" + id + "' wurde gespeichert.");
    }

    private void listMaps(CommandSender sender) {
        var section = getConfig().getConfigurationSection("maps");
        if (section == null || section.getKeys(false).isEmpty()) {
            sender.sendMessage(PREFIX + "Es sind noch keine Maps registriert.");
            sender.sendMessage(PREFIX + "Registriere eine vorhandene Welt mit /amongus map add <id> <weltname>.");
            return;
        }

        String active = getConfig().getString("active-map", "");
        sender.sendMessage(ChatColor.AQUA + "Verfügbare Among-Us-Maps:");
        section.getKeys(false).stream().sorted().forEach(id -> {
            String worldName = getConfig().getString("maps." + id + ".world", "unbekannt");
            String marker = id.equalsIgnoreCase(active) ? ChatColor.GREEN + " (aktiv)" : "";
            sender.sendMessage(ChatColor.GRAY + " - " + ChatColor.WHITE + id
                    + ChatColor.DARK_GRAY + " → " + worldName + marker);
        });
    }

    private void joinActiveMap(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PREFIX + "Nur Spieler können einer Map beitreten.");
            return;
        }
        if (!player.hasPermission("amongus.play")) {
            player.sendMessage(PREFIX + "Du darfst diesem Spiel nicht beitreten.");
            return;
        }

        String id = getConfig().getString("active-map", "");
        if (id.isBlank() || !getConfig().isConfigurationSection("maps." + id)) {
            player.sendMessage(PREFIX + "Aktuell ist keine Map ausgewählt.");
            return;
        }

        Location spawn = getMapSpawn(id);
        if (spawn == null) {
            player.sendMessage(PREFIX + "Für diese Map wurde noch kein Spawn gesetzt.");
            player.sendMessage(PREFIX + "Ein Admin kann /amongus map setspawn " + id + " verwenden.");
            return;
        }

        if (gameManager.getPhase() == GameManager.Phase.RUNNING
                || gameManager.getPhase() == GameManager.Phase.MEETING) {
            player.sendMessage(PREFIX + "Die Runde läuft bereits. Bitte warte auf die nächste Lobby.");
            return;
        }
        if (waitingRoomManager.join(player, spawn)) {
            gameManager.join(player);
        }
    }

    private World getMapWorld(String id) {
        String worldName = getConfig().getString("maps." + id + ".world", "");
        if (worldName.isBlank()) {
            return null;
        }

        return loadExistingWorld(worldName);
    }

    private World loadExistingWorld(String worldName) {
        World loaded = Bukkit.getWorld(worldName);
        if (loaded != null) {
            return loaded;
        }

        Path worldContainer = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        Path worldFolder = worldContainer.resolve(worldName).normalize();
        if (!worldFolder.startsWith(worldContainer)
                || !Files.isRegularFile(worldFolder.resolve("level.dat"))) {
            getLogger().warning("Map world '" + worldName + "' does not exist as an installed world folder.");
            return null;
        }

        try {
            return Bukkit.createWorld(new WorldCreator(worldName));
        } catch (Exception exception) {
            getLogger().warning("Could not load existing world '" + worldName + "': " + exception.getMessage());
            return null;
        }
    }

    private Location getMapSpawn(String id) {
        String path = "maps." + id + ".spawn";
        if (!getConfig().contains(path + ".world")
                || !getConfig().contains(path + ".x")
                || !getConfig().contains(path + ".y")
                || !getConfig().contains(path + ".z")) {
            return null;
        }

        String worldName = getConfig().getString(path + ".world", "");
        World world = loadExistingWorld(worldName);
        if (world == null) {
            return null;
        }

        return new Location(
                world,
                getConfig().getDouble(path + ".x"),
                getConfig().getDouble(path + ".y"),
                getConfig().getDouble(path + ".z"),
                (float) getConfig().getDouble(path + ".yaw"),
                (float) getConfig().getDouble(path + ".pitch")
        );
    }

    private void openMapMenu(Player player) {
        var section = getConfig().getConfigurationSection("maps");
        if (section == null || section.getKeys(false).isEmpty()) {
            player.sendMessage(PREFIX + "Es sind noch keine Maps registriert.");
            return;
        }

        MapMenuHolder holder = new MapMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_AQUA + "Among Us - Maps");
        holder.setInventory(inventory);

        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.sort(Comparator.naturalOrder());
        String active = getConfig().getString("active-map", "");

        for (int slot = 0; slot < Math.min(ids.size(), inventory.getSize()); slot++) {
            String id = ids.get(slot);
            String worldName = getConfig().getString("maps." + id + ".world", "unbekannt");
            ItemStack item = new ItemStack(id.equalsIgnoreCase(active) ? Material.LIME_CONCRETE : Material.MAP);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName((id.equalsIgnoreCase(active) ? ChatColor.GREEN : ChatColor.YELLOW) + id);
            meta.setLore(List.of(ChatColor.GRAY + "Welt: " + worldName, ChatColor.AQUA + "Klicken zum Aktivieren"));
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            holder.getMapsBySlot().put(slot, id);
        }

        player.openInventory(inventory);
    }

    @EventHandler
    public void onMapMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof MapMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !player.hasPermission("amongus.admin")) {
            return;
        }

        String id = holder.getMapsBySlot().get(event.getRawSlot());
        if (id == null) {
            return;
        }

        setActiveMap(player, id);
        player.closeInventory();
    }

    private void setActiveMap(Player player, String id) {
        setActiveMap((CommandSender) player, id);
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.AQUA + "WerIstDerVer-taetter - Befehle");
        sender.sendMessage(ChatColor.GRAY + "/amongus join - Der aktiven Map beitreten");
        sender.sendMessage(ChatColor.GRAY + "/amongus leave - Lobby verlassen");
        sender.sendMessage(ChatColor.GRAY + "/amongus status - Rundenstatus anzeigen");
        sender.sendMessage(ChatColor.GRAY + "/amongus report - Meeting melden");
        sender.sendMessage(ChatColor.GRAY + "/amongus emergency - Notfallmeeting");
        sender.sendMessage(ChatColor.GRAY + "Im Meeting Spieler/SKIP VOTING ansehen + Doppelklick links");
        sender.sendMessage(ChatColor.GRAY + "/amongus tasks - Eigene Crew-Aufgaben anzeigen");
        sender.sendMessage(ChatColor.GRAY + "/amongus ability - Rollenfähigkeit verwenden");
        sender.sendMessage(ChatColor.GRAY + "/amongus fix - Aktive Sabotage reparieren");
        sender.sendMessage(ChatColor.GRAY + "/amongus vent - Vent-Hilfe");\n        sender.sendMessage(ChatColor.GRAY + "/amongus task list - Task-IDs anzeigen");
        if (sender.hasPermission("amongus.admin")) sender.sendMessage(ChatColor.GRAY + "/amongus meeting setskip - Skip-Block positionieren");
        if (sender.hasPermission("amongus.admin")) {
            sender.sendMessage(ChatColor.GRAY + "/amongus start - Runde starten");
            sender.sendMessage(ChatColor.GRAY + "/amongus map add <id> <welt> - Vorhandene Welt registrieren");
            sender.sendMessage(ChatColor.GRAY + "/amongus map set <id> - Aktive Map setzen");
            sender.sendMessage(ChatColor.GRAY + "/amongus map setspawn <id> - Map-Spawn speichern");
            sender.sendMessage(ChatColor.GRAY + "/amongus map gui - Map-GUI öffnen");
            sender.sendMessage(ChatColor.GRAY + "/amongus vent add <id> - Vent-Punkt registrieren (je ID mindestens 2 Punkte)");\n            sender.sendMessage(ChatColor.GRAY + "/amongus task set <id> - Aufgabenstation am anvisierten Block setzen");
        }
        sender.sendMessage(ChatColor.GRAY + "/amongus map list - Maps anzeigen");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("help", "join", "leave", "start", "report", "emergency", "vote", "tasks", "ability", "fix", "vent", "meeting", "status", "map", "task"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("meeting")) return filter(List.of("setskip"), args[1]);\n        if (args.length == 2 && args[0].equalsIgnoreCase("task")) return filter(List.of("list", "set"), args[1]);\n        if (args.length == 3 && args[0].equalsIgnoreCase("task") && args[1].equalsIgnoreCase("set")) return filter(List.of("kabel", "daten", "schilde", "proben", "asteroiden", "sicherung"), args[2]);
        if (args.length == 2 && args[0].equalsIgnoreCase("map")) {
            return filter(List.of("list", "add", "set", "setspawn", "gui"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("map")
                && (args[1].equalsIgnoreCase("set") || args[1].equalsIgnoreCase("setspawn"))) {
            var section = getConfig().getConfigurationSection("maps");
            return section == null ? List.of() : filter(new ArrayList<>(section.getKeys(false)), args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("map") && args[1].equalsIgnoreCase("add")) {
            return filter(Bukkit.getWorlds().stream().map(World::getName).toList(), args[3]);
        }
        return List.of();
    }

    private List<String> filter(List<String> values, String input) {
        String prefix = input.toLowerCase();
        return values.stream().filter(value -> value.toLowerCase().startsWith(prefix)).toList();
    }

    private static final class MapMenuHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, String> mapsBySlot = new HashMap<>();

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        Map<Integer, String> getMapsBySlot() {
            return mapsBySlot;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
