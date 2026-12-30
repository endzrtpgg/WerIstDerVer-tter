package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Owns the first playable round lifecycle: participants, role assignment and
 * win-state bookkeeping. Map-specific tasks and abilities are separate systems.
 */
public final class GameManager implements Listener {
    public enum Phase { WAITING, RUNNING, MEETING, ENDED }
    public enum Role {
        CREWMATE, SCIENTIST, ENGINEER, NOISEMAKER, TRACKER, DETECTIVE, JUDGE,
        IMPOSTOR, SHAPESHIFTER, PHANTOM, VIPER
    }

    private final JavaPlugin plugin;
    private final Set<UUID> participants = new HashSet<>();
    private final Map<UUID, Role> roles = new HashMap<>();
    private final Set<UUID> eliminated = new HashSet<>();
    private final Map<UUID, UUID> votes = new HashMap<>();
    private final Map<UUID, Long> killReadyAt = new HashMap<>();
    private BukkitTask meetingTask;
    private Phase phase = Phase.WAITING;

    public GameManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean join(Player player) {
        if (phase != Phase.WAITING) {
            player.sendMessage(ChatColor.RED + "Die Runde läuft bereits.");
            return false;
        }
        participants.add(player.getUniqueId());
        player.sendMessage(ChatColor.GREEN + "Du bist in der Spielerlobby. Spieler: " + participants.size());
        return true;
    }

    public void leave(Player player) {
        participants.remove(player.getUniqueId());
        roles.remove(player.getUniqueId());
        eliminated.remove(player.getUniqueId());
        if (phase == Phase.RUNNING || phase == Phase.MEETING) {
            checkWinCondition();
        }
    }

    public void start(Player starter) {
        if (phase != Phase.WAITING && phase != Phase.ENDED) {
            starter.sendMessage(ChatColor.RED + "Eine Runde läuft bereits.");
            return;
        }
        int minimum = plugin.getConfig().getInt("game.minimum-players", 4);
        List<UUID> active = onlineParticipants();
        if (active.size() < minimum) {
            starter.sendMessage(ChatColor.RED + "Mindestens " + minimum + " Spieler werden benötigt. Aktuell: " + active.size());
            return;
        }

        roles.clear();
        eliminated.clear();
        votes.clear();
        killReadyAt.clear();
        Collections.shuffle(active);
        int impostorCount = active.size() <= 6 ? 1 : active.size() <= 9 ? 2 : 3;
        impostorCount = Math.min(impostorCount, Math.max(1, active.size() - 1));

        // Rollen werden pro Runde neu gemischt. Bei wenigen Spielern bleiben
        // Spezialrollen aus, damit die Runde nicht mit zu vielen Fähigkeiten startet.
        List<Role> impostorRoles = new ArrayList<>(List.of(
                Role.IMPOSTOR, Role.SHAPESHIFTER, Role.PHANTOM, Role.VIPER
        ));
        Collections.shuffle(impostorRoles);
        List<Role> crewRoles = new ArrayList<>(List.of(
                Role.SCIENTIST, Role.ENGINEER, Role.NOISEMAKER,
                Role.TRACKER, Role.DETECTIVE, Role.JUDGE
        ));
        Collections.shuffle(crewRoles);

        for (int i = 0; i < active.size(); i++) {
            Role role;
            if (i < impostorCount) {
                role = impostorRoles.get(i);
            } else {
                int crewIndex = i - impostorCount;
                role = crewIndex < crewRoles.size() ? crewRoles.get(crewIndex) : Role.CREWMATE;
            }
            roles.put(active.get(i), role);
        }

        phase = Phase.RUNNING;
        for (UUID id : active) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            Role role = roles.get(id);
            player.setGameMode(GameMode.SURVIVAL);
            player.setAllowFlight(false);
            player.setFlying(false);
            player.setFireTicks(0);
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
            player.setSaturation(20.0f);
            player.sendTitle(ChatColor.GOLD + "Runde gestartet", ChatColor.WHITE + "Deine Rolle: " + roleName(role), 10, 70, 20);
            player.sendMessage(ChatColor.AQUA + "Deine Rolle: " + roleName(role));
            player.sendMessage(role == Role.IMPOSTOR
                    ? ChatColor.RED + "Du bist ein Impostor. Täusche die Crew."
                    : ChatColor.GREEN + "Erledige später Aufgaben und finde die Impostoren.");
        }
        broadcast(ChatColor.GREEN + "Die Runde hat begonnen! " + active.size() + " Spieler, " + impostorCount + " Impostor(s).");
    }

    public void report(Player reporter) {
        if (phase != Phase.RUNNING || !isAlive(reporter.getUniqueId())) {
            reporter.sendMessage(ChatColor.RED + "Gerade kann kein Meeting gemeldet werden.");
            return;
        }
        startMeeting(reporter, reporter.getName() + " hat eine Leiche gemeldet.");
    }

    public void emergency(Player caller) {
        if (phase != Phase.RUNNING || !isAlive(caller.getUniqueId())) {
            caller.sendMessage(ChatColor.RED + "Der Notfallknopf kann gerade nicht benutzt werden.");
            return;
        }
        startMeeting(caller, caller.getName() + " hat ein Notfallmeeting einberufen.");
    }

    private void startMeeting(Player caller, String message) {
        phase = Phase.MEETING;
        votes.clear();
        broadcast(ChatColor.GOLD + message);
        broadcast(ChatColor.YELLOW + "Stimme mit /amongus vote <spieler|skip> ab.");
        for (UUID id : onlineParticipants()) {
            Player participant = Bukkit.getPlayer(id);
            if (participant == null) continue;
            participant.playSound(participant.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 0.8f);
            participant.sendTitle(ChatColor.GOLD + "Meeting!", ChatColor.YELLOW + "Diskutiert und stimmt ab", 5, 35, 10);
            if (isAlive(id)) participant.setWalkSpeed(0.0f);
        }
        scheduleMeetingEnd();
    }

    public boolean kill(Player killer, Player target) {
        if (phase != Phase.RUNNING || killer.equals(target) || !isAlive(killer.getUniqueId())
                || !isAlive(target.getUniqueId()) || !isImpostor(roles.get(killer.getUniqueId()))) return false;
        long now = System.currentTimeMillis();
        long ready = killReadyAt.getOrDefault(killer.getUniqueId(), 0L);
        if (now < ready) {
            killer.sendMessage(ChatColor.RED + "Kill-Cooldown: noch " + ((ready - now + 999) / 1000) + " Sekunden.");
            return false;
        }
        int cooldown = Math.max(5, plugin.getConfig().getInt("game.kill-cooldown-seconds", 25));
        killReadyAt.put(killer.getUniqueId(), now + cooldown * 1000L);
        eliminated.add(target.getUniqueId());
        if (roles.get(target.getUniqueId()) == Role.NOISEMAKER) {
            broadcast(ChatColor.YELLOW + "⚠ Noisemaker-Alarm! " + target.getName() + " wurde ausgeschieden.");
            for (UUID id : onlineParticipants()) {
                Player online = Bukkit.getPlayer(id);
                if (online != null && isAlive(id)) {
                    online.playSound(online.getLocation(), org.bukkit.Sound.BLOCK_BELL_USE, 1.0f, 1.2f);
                    online.sendTitle(ChatColor.YELLOW + "Noisemaker-Alarm!", ChatColor.GRAY + "Ein Spieler wurde ausgeschieden.", 5, 30, 10);
                }
            }
        }
        target.setGameMode(GameMode.SPECTATOR);
        target.setAllowFlight(true);
        target.setFlying(true);
        target.sendTitle(ChatColor.DARK_RED + "Ausgeschieden", ChatColor.GRAY + "Du bist jetzt Zuschauer.", 10, 60, 20);
        target.sendMessage(ChatColor.RED + "Du bist ausgeschieden und kannst nicht mehr an der Runde teilnehmen.");
        broadcast(ChatColor.GRAY + target.getName() + " ist ausgeschieden.");
        checkWinCondition();
        return true;
    }

    public void openVoteMenu(Player voter) {
        if (phase != Phase.MEETING || !isAlive(voter.getUniqueId())) {
            voter.sendMessage(ChatColor.RED + "Das Abstimmungsmenü ist nur lebend während eines Meetings verfügbar.");
            return;
        }
        VoteMenuHolder holder = new VoteMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, ChatColor.DARK_RED + "Meeting - Abstimmung");
        holder.inventory = inventory;
        int slot = 10;
        for (UUID id : onlineParticipants()) {
            if (!isAlive(id)) continue;
            Player target = Bukkit.getPlayer(id);
            if (target == null || target.equals(voter)) continue;
            ItemStack item = new ItemStack(Material.PLAYER_HEAD);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.YELLOW + target.getName());
            meta.setLore(List.of(ChatColor.GRAY + "Klicken, um deine Stimme abzugeben."));
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            holder.choices.put(slot, target.getName());
            slot += 1;
            if (slot == 17) slot = 19;
        }
        ItemStack skip = new ItemStack(Material.WHITE_WOOL);
        ItemMeta skipMeta = skip.getItemMeta();
        skipMeta.setDisplayName(ChatColor.GRAY + "Skip");
        skipMeta.setLore(List.of(ChatColor.GRAY + "Niemanden rauswählen."));
        skip.setItemMeta(skipMeta);
        inventory.setItem(22, skip);
        holder.choices.put(22, "skip");
        voter.openInventory(inventory);
    }

    @EventHandler
    public void onVoteMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof VoteMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String choice = holder.choices.get(event.getRawSlot());
        if (choice == null) return;
        player.closeInventory();
        vote(player, choice);
    }

    public void vote(Player voter, String choice) {
        if (phase != Phase.MEETING || !isAlive(voter.getUniqueId())) {
            voter.sendMessage(ChatColor.RED + "Du kannst gerade nicht abstimmen.");
            return;
        }
        UUID targetId = null;
        if (!choice.equalsIgnoreCase("skip")) {
            Player target = Bukkit.getPlayerExact(choice);
            if (target == null || !participants.contains(target.getUniqueId()) || !isAlive(target.getUniqueId())) {
                voter.sendMessage(ChatColor.RED + "Dieser Spieler ist nicht als lebender Teilnehmer im Spiel.");
                return;
            }
            targetId = target.getUniqueId();
            if (targetId.equals(voter.getUniqueId())) {
                voter.sendMessage(ChatColor.RED + "Du kannst nicht für dich selbst stimmen.");
                return;
            }
        }
        boolean hadPreviousVote = votes.containsKey(voter.getUniqueId());
        votes.put(voter.getUniqueId(), targetId);
        String selectedName = targetId == null ? "Skip" : Bukkit.getPlayer(targetId).getName();
        voter.sendMessage(ChatColor.GREEN + (hadPreviousVote ? "Stimme geändert zu: " : "Stimme gespeichert: ") + selectedName);
        broadcast(ChatColor.GRAY + "Abstimmungsfortschritt: " + votes.size() + "/" + aliveCount() + " Stimmen.");
        if (votes.size() >= aliveCount()) resolveMeeting();
    }

    private int meetingSecondsRemaining;

    private void scheduleMeetingEnd() {
        if (meetingTask != null) meetingTask.cancel();
        meetingSecondsRemaining = 30;
        meetingTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (phase != Phase.MEETING) {
                meetingTask.cancel();
                return;
            }
            if (meetingSecondsRemaining <= 0) {
                resolveMeeting();
                return;
            }
            for (UUID id : onlineParticipants()) {
                Player participant = Bukkit.getPlayer(id);
                if (participant != null && isAlive(id)) {
                    participant.sendActionBar(ChatColor.GOLD + "Abstimmung endet in " + meetingSecondsRemaining + "s");
                }
            }
            if (meetingSecondsRemaining == 10 || meetingSecondsRemaining <= 5) {
                broadcast(ChatColor.YELLOW + "Noch " + meetingSecondsRemaining + " Sekunden bis zum Abstimmungsende!");
            }
            meetingSecondsRemaining--;
        }, 20L, 20L);
    }

    private int aliveCount() {
        int count = 0;
        for (UUID id : onlineParticipants()) if (isAlive(id)) count++;
        return count;
    }

    private boolean isAlive(UUID id) {
        return participants.contains(id) && !eliminated.contains(id) && Bukkit.getPlayer(id) != null;
    }

    private void resolveMeeting() {
        if (phase != Phase.MEETING) return;
        if (meetingTask != null) meetingTask.cancel();
        Map<UUID, Integer> totals = new HashMap<>();
        int skips = 0;
        for (Map.Entry<UUID, UUID> vote : votes.entrySet()) {
            UUID target = vote.getValue();
            int weight = roles.get(vote.getKey()) == Role.JUDGE ? 2 : 1;
            if (target == null) skips += weight;
            else totals.merge(target, weight, Integer::sum);
        }
        int highest = skips;
        UUID ejected = null;
        boolean tie = false;
        for (Map.Entry<UUID, Integer> entry : totals.entrySet()) {
            if (entry.getValue() > highest) {
                highest = entry.getValue();
                ejected = entry.getKey();
                tie = false;
            } else if (entry.getValue() == highest) tie = true;
        }
        if (!plugin.getConfig().getBoolean("game.anonymous-voting", false)) {
            for (Map.Entry<UUID, UUID> entry : votes.entrySet()) {
                Player voter = Bukkit.getPlayer(entry.getKey());
                Player target = entry.getValue() == null ? null : Bukkit.getPlayer(entry.getValue());
                if (voter != null) broadcast(ChatColor.GRAY + voter.getName() + " stimmte für " +
                        (entry.getValue() == null ? "Skip" : target == null ? "Unbekannt" : target.getName()) + ".");
            }
        }
        int playerVotes = totals.values().stream().mapToInt(Integer::intValue).sum();
        broadcast(ChatColor.AQUA + "Stimmen: " + playerVotes + " Spieler-Stimmen, " + skips + " Skip-Stimmen.");
        if (ejected != null && !tie && highest > skips) {
            eliminated.add(ejected);
            Player player = Bukkit.getPlayer(ejected);
            if (player != null) {
                player.setGameMode(GameMode.SPECTATOR);
                player.setAllowFlight(true);
                player.setFlying(true);
                player.sendTitle(ChatColor.DARK_RED + "Rausgewählt!", ChatColor.GRAY + "Du bist ausgeschieden.", 10, 50, 15);
                player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1.0f, 0.8f);
            }
            broadcast(ChatColor.GOLD + (player == null ? "Ein Spieler" : player.getName()) + " wurde rausgewählt.");
        } else {
            broadcast(ChatColor.YELLOW + (tie ? "Gleichstand! Niemand wurde rausgewählt." : "Skip gewinnt. Niemand wurde rausgewählt."));
        }
        votes.clear();
        checkWinCondition();
        if (phase == Phase.MEETING) {
            phase = Phase.RUNNING;
            for (UUID id : onlineParticipants()) {
                Player participant = Bukkit.getPlayer(id);
                if (participant != null && isAlive(id)) participant.setWalkSpeed(0.2f);
            }
        }
    }

    private static final class VoteMenuHolder implements InventoryHolder {
        private final Map<Integer, String> choices = new HashMap<>();
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    public void endMeeting() {
        resolveMeeting();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        leave(event.getPlayer());
    }

    public Role getRole(UUID player) { return roles.get(player); }
    public boolean isImpostorPlayer(UUID player) { return isImpostor(roles.get(player)); }
    public boolean isAlivePlayer(UUID player) { return isAlive(player); }
    public Phase getPhase() { return phase; }
    public boolean isRunning() { return phase == Phase.RUNNING; }
    public void finishByTasks() {
        if (phase == Phase.RUNNING) finish("Die Crew gewinnt! Alle Aufgaben wurden erledigt.");
    }
    public void finishByImpostors(String reason) {
        if (phase == Phase.RUNNING || phase == Phase.MEETING) finish("Die Impostoren gewinnen! " + reason);
    }
    public boolean isCrewPlayer(UUID player) { return roles.containsKey(player) && !isImpostor(roles.get(player)); }
    public int getParticipantCount() { return onlineParticipants().size(); }

    private List<UUID> onlineParticipants() {
        List<UUID> active = new ArrayList<>();
        for (UUID id : participants) if (Bukkit.getPlayer(id) != null) active.add(id);
        return active;
    }

    private void checkWinCondition() {
        if (phase != Phase.RUNNING && phase != Phase.MEETING) return;
        int impostors = 0;
        int crew = 0;
        for (UUID id : onlineParticipants()) {
            if (eliminated.contains(id)) continue;
            if (isImpostor(roles.get(id))) impostors++; else crew++;
        }
        if (impostors == 0) finish("Die Crew gewinnt! Alle Impostoren sind ausgeschieden.");
        else if (impostors >= crew) finish("Die Impostoren gewinnen!");
    }

    private boolean isImpostor(Role role) {
        return role == Role.IMPOSTOR || role == Role.SHAPESHIFTER || role == Role.PHANTOM || role == Role.VIPER;
    }

    private void finish(String message) {
        phase = Phase.ENDED;
        if (meetingTask != null) {
            meetingTask.cancel();
            meetingTask = null;
        }
        broadcast(ChatColor.GOLD + message);
        broadcast(ChatColor.GRAY + "Ein Admin kann mit /amongus start eine neue Runde starten.");
    }

    private String roleName(Role role) {
        return role == null ? "Unbekannt" : role.name().replace('_', ' ');
    }

    private void broadcast(String message) {
        for (UUID id : participants) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.sendMessage(message);
        }
    }
}
