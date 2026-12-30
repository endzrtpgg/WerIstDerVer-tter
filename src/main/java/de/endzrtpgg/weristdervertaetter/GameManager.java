package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;\nimport org.bukkit.event.EventHandler;\nimport org.bukkit.event.Listener;\nimport org.bukkit.event.player.PlayerQuitEvent;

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
        if (phase != Phase.RUNNING) {
            reporter.sendMessage(ChatColor.RED + "Gerade kann kein Meeting gemeldet werden.");
            return;
        }
        phase = Phase.MEETING;
        broadcast(ChatColor.GOLD + reporter.getName() + " hat eine Leiche gemeldet. Meeting gestartet.");
        broadcast(ChatColor.YELLOW + "Abstimmungssystem folgt als nächster Entwicklungsschritt.");
    }

    public void emergency(Player caller) {
        if (phase != Phase.RUNNING) {
            caller.sendMessage(ChatColor.RED + "Der Notfallknopf kann gerade nicht benutzt werden.");
            return;
        }
        phase = Phase.MEETING;
        broadcast(ChatColor.GOLD + caller.getName() + " hat ein Notfallmeeting einberufen.");
        broadcast(ChatColor.YELLOW + "Abstimmungssystem folgt als nächster Entwicklungsschritt.");
    }

    public void endMeeting() {
        if (phase == Phase.MEETING) phase = Phase.RUNNING;
    }

    @EventHandler\n    public void onQuit(PlayerQuitEvent event) {\n        leave(event.getPlayer());\n    }\n\n    public Role getRole(UUID player) { return roles.get(player); }
    public Phase getPhase() { return phase; }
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
