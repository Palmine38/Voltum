# Voltum

**Makes player heads, signs, banners, armor stands, cushions and displays much faster, without changing the way they look.**

![Minecraft 1.21.5 with Voltum 1.7.10. 1024 armor stands with armor: Vanilla 13 FPS, Fabulously Optimized 66 FPS, FO + Voltum 1019 FPS. 64x36 wall of player heads with 2304 skins: 30, 62 and 1103 FPS.](images/showcase-landscape.png)

Head walls, hubs full of custom heads, shops covered in signs, banners everywhere, crowds of armor stands and
holograms can lower your FPS a lot on many servers. Voltum is a **client-side Fabric mod** that helps with this. Put
it in your `mods` folder and that's all: you don't need to install anything on the server, and the image on screen
stays the same. Every feature is checked against vanilla screenshots. It works on any server and in singleplayer.

> **Lots of item frames and map art too?** Get its sister mod **[Fast FrameRate](https://modrinth.com/mod/fast-framerate)**:
> it does the same for item frames and maps, and the two work together.

## In short

- **Heads, signs and banners baked like terrain**: built once per chunk section, kept in video memory and drawn from
  there, with or without a shader pack. Banners keep waving exactly like vanilla.
- **Thousands of head skins in a few textures**: a wall of 1000 different heads is one draw call instead of 1000.
- **Armor stands, cushions, block displays and text displays** standing still are baked the same way, holograms
  facing the camera included.
- **Hidden things are skipped**: heads, signs, banners, baked entities and particles completely behind solid blocks
  are not drawn, with a test that never hides something you could see.
- **Works with shader packs**: baked objects keep their shader ids and shadows.

Found a bug or have a suggestion? DM me on [Discord](https://discord.com/users/852481562288062504).

## What it does

### Heads

- **Skin atlas**: every player head with its own skin normally needs its own draw call. Voltum packs head skins into
  a few large textures.
- **Baked heads**: heads placed in the world are baked once per chunk section and kept on the GPU, instead of being
  rebuilt and sent again every frame. Rebuilt as soon as a head or its light changes.
- **Skin lookup cache**, and heads of armor stands, mobs and displays grouped together. Works for heads placed in the
  world, worn by mobs and armor stands, in item displays, item frames, hands and inventories.

### Signs and banners

- **Signs, hanging signs and banners** are baked the same way, text and every pattern layer included.
- **Waving banners**: baked banners keep waving exactly like vanilla, the waving is computed by the GPU.
- **Redstone-friendly**: levers, repeaters and doors next to baked blocks no longer rebuild them; only a real change
  (text, light, a block broken) does.

### Entities

- **Armor stands** standing still are baked with their armor, held items and heads, and rebuilt as soon as one moves
  or changes. The game stops handling them one by one (F3: `E: 0/512`).
- **Cushions** (Minecraft 26.3 and later): every color, even with someone sitting on them. A named cushion still shows its name
  when you look at it.
- **Block displays and text displays**: any transformation, text backgrounds and shadows. Displays facing the camera
  (billboard, the usual setting for server holograms) are baked too and turned toward the camera each frame.
- Entities that keep changing wait longer before being baked again.

### Hiding what you can't see

- **Behind blocks** (on by default): heads, signs, banners, baked entities and particles completely hidden behind
  solid blocks are skipped. About twice the FPS with thousands of particles behind a wall.
- **Far away** (optional): heads, signs and banners further than a chosen distance are not drawn.
- **Less work per frame**: baked block entities are left out of the game's (or Sodium's) per-frame block entity loop.

## Measured gains

![Same scenes with Complementary Reimagined. 1024 armor stands with armor: FO + shaders 40 FPS, FO + shaders + Voltum 110 FPS. 64x36 wall of player heads: 41 and 164 FPS.](images/showcase-shaders.png)

In-game test, 854x480 window, RTX 4060 laptop. "FO" is the Fabulously Optimized modpack, which already includes
Sodium, Lithium, ImmediatelyFast, Entity Culling and more.

Minecraft 1.21.5:

| Scene | Vanilla | FO | FO + Voltum |
|---|---|---|---|
| 1024 armor stands with armor and a sword | 13 FPS | 66 FPS | 1019 FPS |
| 64x36 wall of player heads, 2304 skins | 30 FPS | 62 FPS | 1103 FPS |

With Complementary Reimagined (through Iris, included in FO): armor stands 40 to 110 FPS, heads 41 to 164 FPS.

Same walls without a modpack, Voltum alone against vanilla (Minecraft 26.3):

| Scene | Vanilla | Voltum |
|---|---|---|
| Wall of 1056 signs with text | 140 FPS | 1414 FPS |
| Wall of 528 banners with 6 patterns, waving | 176 FPS | 1314 FPS |
| Wall of 1056 heads, all skins different | 160 FPS | 1424 FPS |
| 512 armor stands in armor | 126 FPS | 1034 FPS |
| 1024 block displays | 218 FPS | 977 FPS |
| 1024 text displays | 188 FPS | 939 FPS |

With Complementary Reimagined on 26.3: 97 to 661 FPS (signs), 127 to 584 FPS (banners), 107 to 671 FPS (heads).

![Minecraft 1.21.5 with Voltum 1.7.10, Fabulously Optimized against FO + Voltum: 1024 armor stands with armor 66 to 1019 FPS (x15.4), 64x36 wall of player heads 62 to 1103 FPS (x17.8).](images/showcase-fo.png)

## Compatibility

- Minecraft **1.21.4 to 1.21.11** and **26.1 to 26.4** on Fabric.
- **Sodium**, **Iris** (even with shader packs), **Entity Culling**, **ImmediatelyFast**, **MoreCulling**,
  **Optimized Block Entities**, **Better Block Entities** (when it optimizes signs or banners, Voltum leaves those to
  it).
- **Fabulously Optimized**: tested with the full pack on every supported version.

## Known incompatibilities

- None

## Settings

Everything can be turned on and off from **Mod Menu**, every option explained in its tooltip. English and French.

Something looks wrong? Look at the sign, banner or head and type `/voltum debug`, then attach `logs/latest.log` to
your bug report.

## License

LGPL-3.0.
