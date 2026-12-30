# WerIstDerVer-taetter

An Among Us-inspired minigame plugin for **Paper 1.21.11** (Java 21).

## Build

Requirements: Java 21 and Maven 3.9+.

```bash
mvn clean package
```

The JAR is created at `target/WerIstDerVer-taetter.jar`. Put it into the server's `plugins/` folder and restart the Paper server.

## Existing map worlds

This plugin uses existing Minecraft worlds. It does not generate or overwrite map worlds.

1. Make sure the map world folders are installed on the server.
2. Register each world (the names below are examples):
   ```
   /amongus map add skeld TheSkeld
   /amongus map add mira MIRA_HQ
   ```
3. Stand at the desired player spawn in that world and run:
   ```
   /amongus map setspawn skeld
   ```
4. Select the active map:
   ```
   /amongus map set skeld
   ```
5. Players can use `/amongus join` to teleport to the active map spawn.

Use the exact world names that exist on your server.

## Commands

| Command | Permission | Description |
|---|---|---|
| `/amongus help` | everyone | Show help |
| `/amongus join` | `amongus.play` | Join the active map and round lobby |\n| `/amongus leave` | everyone | Leave the lobby/participant list |\n| `/amongus start` | `amongus.admin` | Start a round and assign roles |\n| `/amongus status` | everyone | Show phase and participant count |\n| `/amongus report` | everyone | Start a report meeting (prototype) |\n| `/amongus emergency` | everyone | Start an emergency meeting (prototype) |
| `/amongus map list` | everyone | List registered maps |
| `/amongus map add <id> <world>` | `amongus.admin` | Register an existing world |
| `/amongus map set <id>` | `amongus.admin` | Select the active map |
| `/amongus map setspawn <id>` | `amongus.admin` | Save the map spawn at your current location |
| `/amongus map gui` | `amongus.admin` | Open the map-selection GUI |

Default admin permission: `amongus.admin` (operators by default).

## Current implementation status

The first foundation includes:
- Paper plugin bootstrap and descriptor
- Existing-world map registration/loading
- Persistent map configuration
- Active-map selection by command and inventory GUI
- Per-map player spawn configuration
- Player teleport into the selected map
- Tab completion and basic permissions

A first round-lifecycle prototype is now present: minimum-player check, automatic impostor count (1 for 4–6, 2 for 7–9, 3 for 10+), role assignment, start announcements, meeting-phase triggers for report/emergency, and basic win-condition bookkeeping. Meetings do not yet include voting or ejection. Role abilities, kills/corpses, tasks, sabotage, vents, map consoles, cosmetics, and Hide & Seek are **not implemented yet**.


## Waiting lobby: colors and equipment

When a player uses `/amongus join`:
- They receive a random, currently unused color from the 16 Minecraft dye colors.
- A Nether Star is placed in hotbar slot 1 (the first hotbar slot). Right-click it to open the 16-color selection menu.
- The selected color is shown as a dyed leather chestplate.
- A filled map is placed in the offhand.
- The color selector, offhand map, and armor are protected from normal inventory movement while waiting.
- Only the leather chestplate is worn; helmet, leggings, and boots are cleared.

A color is reserved while its player remains in the waiting lobby and becomes available again when that player leaves or disconnects. The current waiting-room color reservations are in-memory and reset when the server restarts.
