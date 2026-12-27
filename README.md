# AffitClient

Fabric client mod for Minecraft **1.21.11**. It creates separate network sessions using MCProtocolLib.

## Build
- Java 21
- Gradle 9.x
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
| `#bot jump` | Send a jump-related player state |
| `#bot forward`, `backward`, `left`, `right` | Send a single position update |
| `#bot shift` | Not implemented yet |
| `#bot moveTo <player>` | Not implemented yet; needs player position tracking |
| `#bot attack <player>` | Not implemented yet; needs player entity tracking |
| `#bot stop` | Disconnect all bots |

## Limitations
- Bots use offline profile names (AffitBot1, AffitBot2, ...), so this initial build only works on servers permitting offline-mode connections. It does not bypass authentication, bans, whitelists, anti-cheat, or server rules.
- Movement is a single position update; initial coordinates are not synchronized from the server.
- Only use bots on servers where you have permission to connect them.

## License
MIT
