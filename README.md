# Voltum

Client-side Fabric mod that makes player heads, skulls, signs, hanging signs, banners and armor stands much cheaper
to render.
Nothing is needed on the server, and everything looks like vanilla: heads keep their skins, banners keep waving,
shader packs see the same geometry. Every feature is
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

Mod Menu opens one screen with four tabs (heads, signs, banners, entities), a switch for each and every setting explained in
its tooltip. Nothing is saved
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
  - **Kept on the GPU** (1.3.0): a baked section is uploaded once to GPU buffers and drawn straight from them every
    frame, with no copy, upload or sort. Vertices are stored relative to an anchor near the camera, and the model
    view matrix of each draw carries the anchor to camera offset; the vanilla shaders compute fog from the raw vertex
    position, so the section is uploaded again when the camera has moved far enough from the anchor for the fog to
    notice (0.3% of the fog length: half a block in open air, 1/64 of a block under blindness). Opaque layers are
    drawn right after the block entities, translucent ones where vanilla draws its own, far sections first.
  - **No upload when the camera moves** (1.5.2, 1.21.6 and newer, without shader pack): the anchor above made every
    baked section upload again each half block the camera moved, all of them at once at the edge of the render
    distance where the fog is steep. With a crowd of armor stands that was 100 million vertices for half a minute
    of flying, seen as stutters. Opaque layers are now stored relative to their chunk section and uploaded once;
    they are drawn with a copy of the game's own vertex shader (patched when it is loaded, like the banner cloth)
    that adds the section offset to the position before the fog distance. Only translucent layers still follow the
    camera, for their sort, and are uploaded again once the camera has moved by a fifth of their distance.
  - **With Iris shader packs**: baked heads, signs and banners are recorded the way Iris draws block entities (its
    vertex format, its block entity id written in the vertices) and kept on the GPU too (1.4.0). Each block entity
    keeps its own id at draw time, inside the block entity phase of the shader pack, in the main pass and in the
    shadow pass, which has its own queue, so everything keeps its shadows and its shader effects.
- **Hide far heads** (off by default): heads further than a chosen distance (8 to 128 blocks) are not drawn at all,
  whether they are placed in the world, worn by mobs and armor stands, or shown in item displays and item frames.
- **Hide heads behind blocks** (on by default): the game only skips heads out of view or in a chunk section hidden by
  the section occlusion graph, so a head behind a wall in a visible section is still drawn. Voltum skips heads that
  are completely hidden by solid blocks. The test looks for one layer of full opaque blocks that cuts every line from
  the block the camera is in to the box of the head: such a layer hides the head from anywhere in that block, so no
  head appears late when turning or moving. Off in the shadow pass of shader packs and when the camera is inside a
  solid block (spectator).
- **Signs and banners**: the same baking, done by the game's own renderers into recorders, one chunk section at a
  time. For signs the text is recorded too (each letter is a quad, glowing text with an outline is drawn nine times),
  so the text layout is no longer redone every frame; the outline of colored glowing text, which vanilla only draws
  within 16 blocks, is checked every frame and the section is rebuilt when it changes. Mods that skip the text of
  signs seen from behind (MoreCulling's sign text culling) are paused while a section is baked, so both sides keep
  their text wherever the camera was (1.5.2). Banners are baked with their
  pole and every pattern layer; the cloth is recorded apart and keeps waving with the exact vanilla wind angle. From
  1.21.6 the cloth is turned on the GPU: it is uploaded once at angle 0 with the index of its banner, and the game's
  own entity vertex shader, patched when it is loaded (so a resource pack that changes it still applies), rotates
  it around its pivot from the game time. On 1.21.4 and 1.21.5, or if the shader cannot be patched, the cloth is
  moved on the CPU every frame. With shader packs (1.4.0), the cloth of a section is kept as a ready copy in the
  shader pack's vertex format: each frame only positions, normals and tangents are rewritten, in parallel, with
  the vertices of a flag shape computed once per banner, and nothing is rewritten while no flag tip has moved by
  a tenth of a pixel. An option freezes the banners. Obfuscated text and blocks being broken are drawn the normal
  way. Hide behind blocks and hide far away work like for heads, with a box per kind.
- **Faster translucent sort**: with shader packs, the game sorts translucent quads (sign text, banner patterns) by
  distance every frame with a comparator merge sort. Voltum uses a stable radix sort on the same keys, which gives exactly the same
  order, about ten times faster.
- **Armor stands** (1.5.0): armor stands that have not moved for a second are baked per chunk section like signs.
  Their stand, armor, armor trims, held items and worn heads are drawn once by the game's own renderers into
  recorders, kept on the GPU and drawn from there every frame. Baked stands are taken out of the game's entity list
  like the frames of Fast ImageFrames (F3 shows `E: 0/512` for 512 baked stands): the game no longer tests, extracts
  and draws them one by one, Voltum draws each visible section once after the entities. Every stand is checked each tick (position, rotation, pose, flags,
  equipment, light): a section is rebuilt as soon as one of its stands moves or changes. Stands with a visible name,
  a leash, on fire, glowing, just hit or holding an animated item (compass, clock) are drawn the normal way, and so is
  a section partly past the entity render distance. With Iris shader packs the stands are drawn in the entity phase
  of the pack, each piece with the entity and item ids Iris gives it; in the shadow pass one stand per section is
  kept and draws the shadow of the whole section (1.5.2: up to 1.21.8 that shadow is drawn right away, inside the
  pack's entity shadow pass; it used to wait for the block entity shadows, which some packs skip, and was lost).
- **Entity batching** (1.21.8 and older): the game draws an entity part as soon as the next part uses another
  texture, so 512 armor stands in diamond and iron armor are about 2500 draw calls. Opaque parts of entities
  (bodies, armor) are now kept per texture and drawn together at the end of the entities, as 1.21.9 and newer do;
  translucent parts still end the batch first, so their order is unchanged.
- **First appearance**: at most 128 skins are copied to the atlas per frame and a section is baked in a few
  milliseconds, so a wall of 1000 new heads appears with a shorter freeze than in vanilla. Sections are baked for at
  most 2 ms per frame (1.5.3), the rest waits for the next frames.
- **Sections at the edge of the distance** (1.5.3): a chunk section whose heads, signs or banners were only partly
  within the block entity distance (64 blocks, or the "hide far" distance) used to be drawn the normal way, block
  entity by block entity. Around a player on a server most sections are in that case, and with "hide far" at 32
  blocks almost all of them, so Voltum cost more than it saved. Such a section now stays baked: it is uploaded to
  the GPU with only the block entities in range, and uploaded again when that set changes, from the recorded
  vertices (nothing is drawn by the game again). With a shader pack, banners of such a section are copied each
  frame. Hide behind blocks no longer starts over when a chunk section changes far from the camera (chunks
  loading, farms), only within 5 sections.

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

Baked sections kept on the GPU (1.3.0) against vanilla and against the 1.2.0 way of copying them every frame:

| Scene | vanilla | Voltum 1.2.0 | Voltum 1.3.0 |
|---|---|---|---|
| 1.21.8, wall of 1056 signs with text | 116 FPS | 240 FPS | 689 FPS |
| 1.21.8, wall of 528 banners with 6 patterns, waving | 153 FPS | 191 FPS | 646 FPS |
| 1.21.8, wall of 1056 heads, all skins different | 41 FPS | 499 FPS | 711 FPS |
| 1.21.10, signs / banners / heads | 144 / 174 / 56 FPS | 299 / 249 / 643 FPS | 984 / 1000 / 1051 FPS |
| 26.3, signs / banners / heads | 140 / 176 / 160 FPS | 237 / 211 / 695 FPS | 1414 / 1314 / 1424 FPS |

With the Complementary Reimagined shader pack (Sodium and Iris), same walls, signs / banners / heads (1.4.0, 1.21.5 in 1.4.1):

| Version | vanilla | Voltum 1.2.0 | Voltum 1.4.0 |
|---|---|---|---|
| 1.21.4 | 81 / 73 / 41 FPS | 130 / 132 / 291 FPS | 521 / 357 / 505 FPS |
| 1.21.5 | 78 / 91 / 77 FPS | 125 / 128 / 305 FPS | 507 / 382 / 474 FPS |
| 1.21.8 (and Entity Culling) | 76 / 90 / 72 FPS | 122 / 128 / 261 FPS | 460 / 389 / 453 FPS |
| 1.21.10 | 98 / 134 / 34 FPS | 154 / 153 / 322 FPS | 423 / 456 / 517 FPS |
| 1.21.11 | 91 / 134 / 41 FPS | 143 / 155 / 325 FPS | 455 / 470 / 520 FPS |
| 26.3 | 97 / 127 / 107 FPS | 157 / 134 / 314 FPS | 661 / 584 / 671 FPS |

Same FPS when walking along the walls.

Same view without any of them: 779 FPS (1.21.8), 1222 FPS (1.21.10), 1617 FPS (26.3). Walking along the walls gives
the same numbers. 1.21.8: median of 2 rounds, the others: 1 round.

Armor stands (1.5.0), a crowd of 512 stands seen from the side, in diamond and iron armor with a sword or a shield,
then bare (1 round, 1.21.8: median of 2):

| Version | vanilla | Voltum | bare: vanilla | bare: Voltum |
|---|---|---|---|---|
| 1.21.4 | 74 FPS | 2020 FPS | 381 FPS | 2241 FPS |
| 1.21.5 | 32 FPS | 1398 FPS | 375 FPS | 1763 FPS |
| 1.21.8 | 21 FPS | 930 FPS | 286 FPS | 1129 FPS |
| 1.21.10 | 118 FPS | 936 FPS | 269 FPS | 1137 FPS |
| 1.21.11 | 104 FPS | 832 FPS | 299 FPS | 1131 FPS |
| 26.1 | 75 FPS | 997 FPS | 232 FPS | 1225 FPS |
| 26.2 | 122 FPS | 1252 FPS | 291 FPS | 1624 FPS |
| 26.3 | 126 FPS | 1034 FPS | 314 FPS | 1312 FPS |

With Complementary Reimagined (Sodium, Iris), same crowd in armor: 74 to 359 FPS (1.21.4), 76 to 333 (1.21.5), 84 to
384 (1.21.8), 92 to 422 (1.21.10), 67 to 333 (1.21.11), 68 to 437 (26.1), 62 to 417 (26.2), 75 to 500 (26.3); the
same view without stands runs at 490 to 530 FPS.
Invisible stands showing their name (holograms) are not changed.

Signs and banners hidden behind blocks (1.21.8, median of 3 rounds):

| Scene | vanilla | Voltum |
|---|---|---|
| 1056 signs behind a stone wall | 118 FPS | 921 FPS |
| 528 banners behind a stone wall | 195 FPS | 939 FPS |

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
- `gradle/preprocess.gradle`: the preprocessor, run before each compilation. It also preprocesses
  `src/main/resources/voltum.accesswidener` when Gradle configures the build.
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
4. compares screenshots of signs (wall, standing, hanging, six woods, front and back text, glowing text with and
   without outline, near and past 16 blocks) and banners, with the game frozen by `/tick freeze`; then bakes the
   banners, steps 37 ticks without rebuilding them and compares with vanilla at the same time, which checks the
   wind;
5. compares screenshots of 512 armor stands in armor, bare and as holograms, from two sides, and checks that the
   stands are baked;
6. measures walls of 1056 heads, 1056 signs, 528 banners, 128 armor stands, 400 item displays, the first appearance of 1056 skins, the hide far
   heads setting, and (`FH_OCCLUSION_ONLY=1`) heads hidden behind a wall.

`FH_GPU_BENCH=1` (walls of signs, banners and heads, still and walking: vanilla, 1.3.0 and the 1.2.0 path),
`FH_STANDS_BENCH=1` (512 armor stands in armor, bare, and as holograms: screenshots, then vanilla against Voltum),
`FH_MOVE_TESTS=1` (walks around a wall with glowing signs on one side and plain signs on the other, comparing each
stop with vanilla, then flies around 512 armor stands and counts slow frames and GPU uploads; `FH_RENDER_DISTANCE`),
`FH_CPU_BAKE=1` (forces the 1.2.0 path), `FH_OIT=1` (improved transparency on 26.3),
`FH_BLOCKS_ONLY=1` (signs and banners only), `FH_BENCH_ONLY=1`, `FH_VISUAL_ONLY=1`, `FH_ROUNDS` and `FH_DIAG=1` narrow the run. `SHADER_PACK=<zip>` turns on that
Iris shader pack (with Sodium and Iris in `EXTRA_MODS_DIR`).

```bash
JAVA25_HOME=/path/to/jdk-25 ./tools/run_tests_watchdog.sh test-results/run.txt 1.21.6-1.21.8
```

## License

Licensed under the GNU Lesser General Public License version 3 (`COPYING.LESSER`), which adds permissions to the GNU
General Public License version 3 (`COPYING`). Both texts are also inside every jar.
