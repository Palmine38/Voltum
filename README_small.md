# Voltum

**Player heads and skulls, rendered up to 12 times faster. Same look as vanilla.**

Voltum is a client-side Fabric mod. Decorated builds, head walls, shops and hubs with hundreds of custom heads stop
dragging your FPS down. Nothing to install on the server, nothing changes on screen: every feature is checked against
vanilla screenshots.

## What it does

- **Skin atlas**: every player head with its own skin normally needs its own draw call. Voltum packs head skins into
  a few large textures, so a wall of 1000 different heads is one draw call instead of 1000.
- **Baked heads**: heads placed in the world are drawn once per chunk section and replayed like terrain, instead of
  being rebuilt every frame. Rebuilt as soon as a head, a block or the light changes.
- **Hide heads behind blocks** (on by default): heads completely hidden behind solid blocks are skipped. The test
  never hides a head you could see.
- **Hide far heads** (optional): heads further than a chosen distance are not drawn.
- **Skin lookup cache**, and heads of armor stands, mobs and displays grouped together.

Works for heads placed in the world, worn by mobs and armor stands, in item displays, item frames, hands and
inventories.

## Measured gains

In-game test, 854x480 window, RTX 4060 laptop, Minecraft 1.21.8, median of 3 rounds:

| Scene | Vanilla | Voltum |
|---|---|---|
| Wall of 1056 heads, all skins different | 52 FPS | 644 FPS |
| Wall of 1056 heads, one skin | 262 FPS | 671 FPS |
| 128 armor stands wearing heads | 168 FPS | 505 FPS |
| 400 item displays with heads | 119 FPS | 480 FPS |
| 1056 heads behind a stone wall | 55 FPS | 541 FPS |
| A wall of 1056 new skins appears: longest frame | 230 ms | 167 ms |

## Compatibility

- **Sodium**, **Iris** (with and without shader packs: baked heads keep their shader ids and their shadows),
  **Entity Culling**, **ImmediatelyFast**: supported.
- Minecraft **1.21.4 to 1.21.11** and **26.1 to 26.3**, Fabric Loader and Fabric API required.
- Lots of item frames and map art too? Its sister mod **Fast ImageFrames** does the same for item frames and maps.

## Settings

Everything can be turned on and off from **Mod Menu**, every option explained in its tooltip. English and French.

## License

LGPL-3.0. Source code: https://github.com/Palmine38/Voltum
