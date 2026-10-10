# Voltum

Client-side Fabric mod that makes player heads and skulls much cheaper to render. Nothing is needed on the server,
and everything looks like vanilla: heads keep their skins, shader packs see the same geometry. Every feature is
checked by in-game tests that compare screenshots with and without the mod.

Works with Sodium, Iris (with and without shader packs), Entity Culling and ImmediatelyFast. For item frames and map walls, see Fast
ImageFrames, its sister mod.

- Minecraft 1.21.4 to 1.21.11 and 26.1 to 26.3, Fabric Loader, Fabric API. Mod Menu is optional.
- MidnightLib is bundled in the jar.
- License: GNU LGPL v3 (`COPYING.LESSER`), see [License](#license).

## Install

Put the jar matching your Minecraft version in `mods/`, next to Fabric API:

| Jar | Minecraft | Java |
|---|---|---|
| `Voltum-1.21.4-fabric-<version>.jar` | 1.21.4 | 21 |
| `Voltum-1.21.5-fabric-<version>.jar` | 1.21.5 | 21 |
| `Voltum-1.21.6-1.21.8-fabric-<version>.jar` | 1.21.6 to 1.21.8 | 21 |
| `Voltum-1.21.9-1.21.10-fabric-<version>.jar` | 1.21.9, 1.21.10 | 21 |
| `Voltum-1.21.11-fabric-<version>.jar` | 1.21.11 | 21 |
| `Voltum-26.1-fabric-<version>.jar` | 26.1 to 26.1.2 | 25 |
| `Voltum-26.2-fabric-<version>.jar` | 26.2 | 25 |
| `Voltum-26.3-fabric-<version>.jar` | 26.3 | 25 |

## Settings

Mod Menu opens one screen with a switch for everything and every setting explained in its tooltip. Nothing is saved
before Apply or Done; Cancel leaves the settings as they were.

## Why heads are slow

Every player head with its own skin is drawn with its own texture, so the game cannot group two heads with different
skins: each one ends the previous draw and starts a new one. A wall of 1000 custom heads is 1000 draw calls every
frame, each with its render pass setup, buffer upload and translucent sort. Armor stands are worse: the stand and its
head use different textures, so every stand costs two draws. Measured on 1.21.8, 1056 heads with different skins take
17 ms of the frame, the same heads with one skin 2.7 ms.

## What it does

- **Skin atlas**: the head part of each skin (64x16 pixels, head and hat layer) is copied into 2048x2048 pages, with a
  one pixel border that repeats the neighbours of the original skin so heads are sampled exactly like vanilla. All
  heads of a page use the same render type: a wall of custom heads is one draw instead of one per head. Used for
  heads placed in the world, worn by mobs and armor stands, in item displays, item frames, hands and inventories.
  Skins with semi-transparent pixels keep the translucent sort, the others skip it (same result, the sort is only
  needed when pixels blend).
- **Heads batched across entities** (up to 1.21.8): the atlas render types are kept apart in the entity buffers, so
  heads of different armor stands or displays are drawn together at the end of the block entities instead of between
  every stand. From 1.21.9 the game already groups draws by render type.
- **Skin lookup cache**: vanilla looks up the skin of every head every frame (a cache keyed by the whole profile and
  its textures property). The resolved skin is now kept per profile object.
- **Baked heads**: heads placed in the world are handled like terrain. The heads of a chunk section are drawn once by
  the normal code into recorders (so every mod hook on the head renderer still applies), then the recorded vertices
  are replayed as a whole, as one block copy where only the positions move with the camera. A section is rebuilt
  when the game marks it dirty (block or light change), when the owner of a head changes, and is checked 5 times per
  second. Heads that are being broken, dragon and piglin heads while they animate, and heads whose skin is still
  loading are drawn the normal way. Vanilla's 64 blocks render distance for block entities is kept.
  - **With Iris shader packs**: baked heads are replayed the way Iris draws block entities (its block entity id
    written in the vertices, its block entity render type), in the main pass and in the shadow pass, so heads keep
    their shadows.
- **Hide far heads** (off by default): heads further than a chosen distance (8 to 128 blocks) are not drawn at all,
  whether they are placed in the world, worn by mobs and armor stands, or shown in item displays and item frames.
- **Hide heads behind blocks** (on by default): the game only skips heads out of view or in a chunk section hidden by
  the section occlusion graph, so a head behind a wall in a visible section is still drawn. Voltum skips heads that
  are completely hidden by solid blocks. The test looks for one layer of full opaque blocks that cuts every line from
  the block the camera is in to the box of the head: such a layer hides the head from anywhere in that block, so no
  head appears late when turning or moving. Off in the shadow pass of shader packs and when the camera is inside a
  solid block (spectator).
- **First appearance**: at most 128 skins are copied to the atlas per frame and a section is baked in a few
  milliseconds, so a wall of 1000 new heads appears with a shorter freeze than in vanilla.

## Measures

In-game test, 854x480 window, RTX 4060 laptop. Each line is the median of 3 rounds where vanilla and Voltum alternate
in the same game (1.21.8):

| Scene | vanilla | Voltum |
|---|---|---|
| wall of 1056 heads, all skins different | 52 FPS | 644 FPS |
| wall of 1056 heads, one skin | 262 FPS | 671 FPS |
| 128 armor stands with heads | 168 FPS | 505 FPS |
| 128 invisible armor stands with heads | 263 FPS | 674 FPS |
| 400 item displays with heads, all skins different | 119 FPS | 480 FPS |
| a wall of 1056 new skins appears: longest frame | 230 ms | 167 ms |

Same view without any head: 1311 FPS. The wall of 1056 heads on other versions: 73 to 726 FPS (1.21.4), 47 to 543 FPS
(1.21.11), 56 to 822 FPS (26.1.2).

With Sodium, Iris (no shader pack) and Entity Culling (1.21.8): 110 to 480-660 FPS on the wall of 1056 heads, 344 to
450-530 FPS with 128 armor stands, 209 to 384 FPS with 400 item displays.

Hide heads behind blocks, the camera 13 blocks behind a stone wall with the heads on the other side, in chunk sections
the game draws ("every head hidden" is the best any occlusion test could do):

| Scene | vanilla | Voltum without it | Voltum | every head hidden |
|---|---|---|---|---|
| 1056 wall heads behind the wall | 55 FPS | 405 FPS | 541 FPS | 556 FPS |
| 128 armor stands and 400 item displays with heads behind the wall | 82 FPS | 353 FPS | 477 FPS | 486 FPS |

When the heads are in view the test costs nothing measurable.

## Building

```bash
# one version
cd versions/26.3
./gradlew build

# every version, jars collected in dist/
JAVA25_HOME=/path/to/jdk-25 ./tools/build_all.sh

# compile some versions and only print the errors (-t: the in-game tests too)
./tools/compile_check.sh 1.21.4 26.3

# after build_all: check that every Minecraft name used by the mixins was remapped in the jars
./tools/check_jars.sh
```

The in-game tests run with Mojang names, so a mixin target that is not remapped (a target without its descriptor)
passes them but fails in the real game: run `check_jars.sh` before giving jars out.

## Project layout

- `src/main`, `src/gametest`: the only sources, written with Mojang names. Version specific parts use preprocessor
  blocks (`//#if MC >= 1.21.9`, `//#elif`, `//#else`, `//#endif`). Before 1.21.11, `Identifier` and `RenderTypes`
  are renamed back to `ResourceLocation` and `RenderType`.
- `gradle/preprocess.gradle`: the preprocessor, run before each compilation.
- `gradle/common.gradle`: build logic shared by all versions.
- `versions/<folder>`: one independent Gradle build per Minecraft version.
- `tools/generate_versions.py`: (re)creates `versions/` from the list of targets.

## Tests

The in-game client gametest (`./gradlew runClientGameTest`, `[FH]` lines in the log):

1. writes 2112 generated skins into the skin cache of the game (no network needed);
2. compares screenshots with Voltum disabled and enabled: wall heads, floor heads with every rotation, skulls of every
   kind, heads behind glass, a skin with semi-transparent hat pixels, armor stands, an item display and an item frame
   with heads, a close-up, a grazing angle, a large wall at the edge of the block entity render distance;
3. checks that the skins are in the atlas and the heads baked, and the settings screen;
4. measures walls of 1056 heads, 128 armor stands, 400 item displays, the first appearance of 1056 skins, the hide far
   heads setting, and (`FH_OCCLUSION_ONLY=1`) heads hidden behind a wall.

`FH_BENCH_ONLY=1`, `FH_VISUAL_ONLY=1`, `FH_ROUNDS` and `FH_DIAG=1` narrow the run. `SHADER_PACK=<zip>` turns on that
Iris shader pack (with Sodium and Iris in `EXTRA_MODS_DIR`).

```bash
JAVA25_HOME=/path/to/jdk-25 ./tools/run_tests_watchdog.sh test-results/run.txt 1.21.6-1.21.8
```

## License

Licensed under the GNU Lesser General Public License version 3 (`COPYING.LESSER`), which adds permissions to the GNU
General Public License version 3 (`COPYING`). Both texts are also inside every jar.
