# Voltum

**Player heads, skulls, signs, banners and armor stands rendered 4 to 40 times faster. Same look as vanilla.**

Voltum is a client-side Fabric mod. Decorated builds, head walls, shops full of signs, hubs with hundreds of custom
heads and banners stop dragging your FPS down. Nothing to install on the server, nothing changes on screen: every feature is checked against
vanilla screenshots.

## What it does

- **Skin atlas**: every player head with its own skin normally needs its own draw call. Voltum packs head skins into
  a few large textures, so a wall of 1000 different heads is one draw call instead of 1000.
- **Baked heads**: heads placed in the world are baked once per chunk section and kept on the GPU like terrain,
  instead of being rebuilt and sent again every frame. Rebuilt as soon as a head, a block or the light changes.
- **Hide heads behind blocks** (on by default): heads completely hidden behind solid blocks are skipped. The test
  never hides a head you could see.
- **Hide far heads** (optional): heads further than a chosen distance are not drawn.
- **Skin lookup cache**, and heads of armor stands, mobs and displays grouped together.
- **Signs, hanging signs and banners**: baked the same way, text and every pattern layer included. Baked banners keep
  waving exactly like vanilla, the waving is computed by the GPU. Hidden behind blocks, optionally hidden far away.
- **Armor stands**: armor stands standing still are baked the same way, with their armor, held items and heads,
  and rebuilt as soon as one moves or changes. The game stops handling them one by one (F3: `E: 0/512`). On 1.21.8 and older, entities are also drawn in far fewer calls.
- **Faster translucent sort** (with shader packs): same order as vanilla, about ten times faster.

Works for heads placed in the world, worn by mobs and armor stands, in item displays, item frames, hands and
inventories.

## Measured gains

In-game test, 854x480 window, RTX 4060 laptop, Minecraft 1.21.8:

| Scene | Vanilla | Voltum |
|---|---|---|
| Wall of 1056 heads, all skins different | 41 FPS | 711 FPS |
| Wall of 1056 heads, one skin | 262 FPS | 671 FPS |
| 128 armor stands wearing heads | 168 FPS | 505 FPS |
| 400 item displays with heads | 119 FPS | 480 FPS |
| 1056 heads behind a stone wall | 55 FPS | 541 FPS |
| A wall of 1056 new skins appears: longest frame | 230 ms | 167 ms |
| Wall of 1056 signs with text | 116 FPS | 689 FPS |
| Wall of 528 banners with 6 patterns, waving | 153 FPS | 646 FPS |
| 1056 signs behind a stone wall | 118 FPS | 921 FPS |
| 528 banners behind a stone wall | 195 FPS | 939 FPS |

On Minecraft 26.3 the same walls go from 140 to 1414 FPS (signs), 176 to 1314 FPS (banners) and 160 to 1424 FPS
(heads).

512 armor stands in armor: 21 to 930 FPS (1.21.8), 126 to 1034 FPS (26.3); with Complementary Reimagined about 5
times vanilla on every version.

With a shader pack too (Complementary Reimagined, Iris, 26.3): 97 to 661 FPS (signs), 127 to 584 FPS (banners),
107 to 671 FPS (heads). On 1.21.4 to 1.21.11 with shaders: about 3 to 7 times vanilla on signs and
banners, 6 to 15 times on heads.

## Compatibility

- **Sodium**, **Iris** (with and without shader packs: baked heads, signs, banners and armor stands keep their shader
  ids, heads, signs and banners keep their shadows),
  **Entity Culling**, **ImmediatelyFast**: supported.
- Minecraft **1.21.4 to 1.21.11** and **26.1 to 26.3**, Fabric Loader and Fabric API required.
- Lots of item frames and map art too? Its sister mod **Fast ImageFrames** does the same for item frames and maps.

## Settings

Everything can be turned on and off from **Mod Menu**, every option explained in its tooltip. English and French.

## License

LGPL-3.0. Source code: https://github.com/Palmine38/Voltum
