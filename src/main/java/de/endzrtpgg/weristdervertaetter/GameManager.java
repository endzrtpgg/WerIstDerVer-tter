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

        Role[] specialCrew = { Role.SCIENTIST, Role.ENGINEER, Role.NOISEMAKER, Role.TRACKER, Role.DETECTIVE, Role.JUDGE };
        for (int i = 0; i < active.size(); i++) {
            Role role;
            if (i < impostorCount) {
                role = Role.IMPOSTOR;
            } else {
                int specialIndex = i - impostorCount;
                role = specialIndex < specialCrew.length ? specialCrew[specialIndex] : Role.CREWMATE;
            }
            roles.put(active.get(i), role);
        }

        phase = Phase.RUNNING;
        for (UUID id : active) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) continue;
            Role role = roles.get(id);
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
        phase = Phase.MEETING;
        votes.clear();
        broadcast(ChatColor.GOLD + reporter.getName() + " hat eine Leiche gemeldet. Meeting gestartet.");
        broadcast(ChatColor.YELLOW + "Stimme mit /amongus vote <spieler|skip> ab. Abstimmung endet nach 30 Sekunden.");
        scheduleMeetingEnd();
    }

    public void emergency(Player caller) {
        if (phase != Phase.RUNNING || !isAlive(caller.getUniqueId())) {
            caller.sendMessage(ChatColor.RED + "Der Notfallknopf kann gerade nicht benutzt werden.");
            return;
        }
        phase = Phase.MEETING;
        votes.clear();
        broadcast(ChatColor.GOLD + caller.getName() + " hat ein Notfallmeeting einberufen.");
        broadcast(ChatColor.YELLOW + "Stimme mit /amongus vote <spieler|skip> ab. Abstimmung endet nach 30 Sekunden.");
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
        target.sendTitle(ChatColor.DARK_RED + "Ausgeschieden", ChatColor.GRAY + "Du bist jetzt Zuschauer.", 10, 60, 20);
        target.sendMessage(ChatColor.RED + "Du bist ausgeschieden und kannst nicht mehr an der Runde teilnehmen.");
        broadcast(ChatColor.GRAY + target.getName() + " ist ausgeschieden.");
        checkWinCondition();
        return true;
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
        votes.put(voter.getUniqueId(), targetId);
        voter.sendMessage(ChatColor.GREEN + "Stimme gespeichert: " + (targetId == null ? "Skip" : Bukkit.getPlayer(targetId).getName()));
        broadcast(ChatColor.GRAY + voter.getName() + " hat abgestimmt.");
        if (votes.size() >= aliveCount()) resolveMeeting();
    }

    private void scheduleMeetingEnd() {
        if (meetingTask != null) meetingTask.cancel();
        meetingTask = Bukkit.getScheduler().runTaskLater(plugin, this::resolveMeeting, 20L * 30L);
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
        for (UUID target : votes.values()) {
            if (target == null) skips++;
            else totals.merge(target, 1, Integer::sum);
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
        if (ejected != null && !tie && highest > skips) {
            eliminated.add(ejected);
            Player player = Bukkit.getPlayer(ejected);
            if (player != null) { player.setGameMode(GameMode.ADVENTURE); player.setAllowFlight(false); player.setFlying(false); }
            broadcast(ChatColor.GOLD + (player == null ? "Ein Spieler" : player.getName()) + " wurde rausgewählt.");
        } else broadcast(ChatColor.YELLOW + "Niemand wurde rausgewählt (Skip oder Gleichstand).");
        votes.clear();
        checkWinCondition();
        if (phase == Phase.MEETING) phase = Phase.RUNNING;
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
