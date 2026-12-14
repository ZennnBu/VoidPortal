# VoidPortal

A compact, bright-green animated portal plugin for Paper 26.2.

**Version:** 1.3.0  
**Minecraft server:** Paper 26.2  
**Java:** 25  
**Author:** Zennbu

## Features

- Small, bright-green animated portals.
- Linked portal destinations for fast travel.
- Player portal limits (default: 6 portals per player).
- Admin controls for granting additional portal slots.
- Configurable portal effects, sounds, teleport delay, and movement cancellation.
- Optional item and entity transfers through portals.
- Portal data is stored separately in `portals.yml`.
- Player portal use is enabled by default.

## Requirements

- Paper 26.2
- Java 25

No external plugin dependencies are declared.

## Installation

1. Download the `VoidPortal.jar` build artifact from the GitHub Actions run or a published release.
2. Place the JAR in the server's `plugins` folder.
3. Start or restart the server.
4. Edit `plugins/VoidPortal/config.yml` as needed.

## Permissions

| Permission | Default | Description |
|---|---|---|
| `voidportal.use` | true | Allows players to travel through configured portals. |
| `voidportal.admin` | op | Allows portal management and selector tools. |

## Configuration

The generated `config.yml` controls portal particles, sound, animation duration, teleport delay, cancel-on-move behavior, portal radius, activation radius, RGB color, and item/entity transfers.

Portal definitions and player portal limits are stored in `portals.yml`.

## Building from source

This project uses Maven and Java 25.

```bash
mvn --batch-mode clean package
```

The resulting plugin JAR is written to `target/VoidPortal.jar`.

## Links

- Source code: https://github.com/ZennnBu/VoidPortal
- Build artifacts: https://github.com/ZennnBu/VoidPortal/actions

## Credits

Made by **Zennbu**.
