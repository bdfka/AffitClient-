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
| `#bot add <count>` | Connect up to 50 offline-mode bot sessions to the current server |
| `#bot chat <message>` | Send chat from every connected bot |
| `#bot command <command>` | Send a server command from every connected bot |
| `#bot cooldown <seconds>` | Set login delay (0–60 seconds) |
| `#bot jump` | Send jump input |
| `#bot shift` | Send sneak input |
| `#bot forward`, `backward`, `left`, `right` | Send directional player input |
| `#bot moveTo <player>` | Not implemented yet; needs player position tracking |
| `#bot attack <player>` | Not implemented yet; needs player entity tracking |
| `#bot stop` | Disconnect all bots |

## Limitations
- Bots use offline profile names (AffitBot1, AffitBot2, ...), so this initial build only works on servers permitting offline-mode connections. It does not bypass authentication, bans, whitelists, anti-cheat, or server rules.
- Directional controls send one input update; continuous movement/pathfinding is not implemented.
- Only use bots on servers where you have permission to connect them.

## License
MIT
