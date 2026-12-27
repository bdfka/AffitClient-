# AffitClient

Fabric client mod for Minecraft **1.21.11**. It creates separate network sessions using MCProtocolLib.

## Build
- Java 21
- Gradle 9.2.1
- Run `gradle build`
- The mod jar is created in `build/libs/`.

GitHub Actions builds on pushes, pull requests, and manual dispatch. Download the jar from the workflow run's **Artifacts** section.

## Commands
| Command | Description |
|---|---|
| `#bot add <count>` | Connect up to 50 offline-mode bot sessions to the configured server (or current server) |\n| `#bot ip set <address:port>` | Save the server address used by future bot connections |\n| `#bot ip` | Show the configured bot server address |\n| `#bot help` | Show command hints in chat |
| `#bot chat <message>` | Send chat from every connected bot |
| `#bot command <command>` | Send a server command from every connected bot |
| `#bot cooldown <seconds>` | Set login delay (0–60 seconds) |
| `#bot jump` | Send jump input |
| `#bot shift` | Send sneak input |
| `#bot forward`, `backward`, `left`, `right` | Send directional player input |
| `#bot moveTo <player>` | Walk toward a visible player in a straight line (no obstacle avoidance) |
| `#bot attack <player>` | Repeatedly attack a visible player when within reach |
| `#bot stop` | Disconnect all bots |

## Limitations
- Bots use offline profile names (AffitBot1, AffitBot2, ...), so this initial build only works on servers permitting offline-mode connections. It does not bypass authentication, bans, whitelists, anti-cheat, or server rules.
- `moveTo` uses direct position steps and does not navigate around blocks, holes, or other obstacles. The target must be tracked by the bot connection (visible/in its entity tracking range).\n- `attack` only sends attack actions when the target is tracked and close enough; it does not pathfind toward the target or equip weapons.\n- Directional controls send one input update; continuous directional movement/pathfinding is not implemented.
- Only use bots on servers where you have permission to connect them.

## License
MIT
