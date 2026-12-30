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
| `/amongus join` | `amongus.play` | Join the active map |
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

The full minigame systems (round lifecycle, role abilities, tasks, sabotage, vents, meetings/voting, cosmetics, and Hide & Seek) are planned modules and are **not implemented yet**. They will be added in separate, testable stages.
