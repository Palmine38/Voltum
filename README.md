# Voltum

Client-side Fabric mod that makes player heads, skulls, signs, hanging signs, banners, armor stands, cushions, block
displays and text displays much cheaper to render.
Nothing is needed on the server, and everything looks like vanilla: heads keep their skins, banners keep waving,
shader packs see the same geometry. Every feature is
checked by in-game tests that compare screenshots with and without the mod.

Works with Sodium, Iris (with and without shader packs), Entity Culling and ImmediatelyFast. For item frames and map walls, see Fast
FrameRate (formerly Fast ImageFrames), its sister mod.

- Minecraft 1.21.4 to 1.21.11 and 26.1 to 26.4, Fabric Loader, Fabric API. Mod Menu is optional.
- MidnightLib is bundled in the jar up to 26.3; the 26.4 jar needs no library (it reads and writes the same
  `config/voltum.json` itself).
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
| `Voltum-26.4-fabric-<version>.jar` | 26.4, 26.4.1 | 25 |

## Settings

Mod Menu opens one screen with four tabs (heads, signs, banners, entities), a switch for each and every setting explained in
its tooltip. Nothing is saved
before Apply or Done; Cancel leaves the settings as they were.

If a sign, banner or head looks wrong, look at it and type `/voltum debug` (client command, works on any server): the
baked state of its chunk section (what was recorded for that block, how it was last drawn, the GPU buffers) is
written to `logs/latest.log`, lines starting with `[Voltum debug]`. `/voltum debug reupload` sends the section to the
GPU again from what was recorded, `/voltum debug rebake` records it again, `/voltum debug gpu off` (and `on`) draws
baked blocks without the GPU path: which one fixes it tells where the problem is. Please attach that log to a bug
report.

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
  signs seen from behind (the sign text culling of MoreCulling, 1.5.2, and of Optimized Block Entities, 1.6.1) are
  paused while a section is baked, so both sides keep their text wherever the camera was. Banners are baked with their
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
  equipment, light): a section is rebuilt as soon as one of its stands moves or changes. Stands showing a name,
  a leash, on fire, glowing, just hit or holding a compass or a clock are drawn the normal way. With
  Iris shader packs the stands are drawn in the entity phase
  of the pack, each piece with the entity and item ids Iris gives it; in the shadow pass one stand per section is
  kept and draws the shadow of the whole section (1.5.2: up to 1.21.8 that shadow is drawn right away, inside the
  pack's entity shadow pass; it used to wait for the block entity shadows, which some packs skip, and was lost).
- **Cushions** (1.6.0, Minecraft 26.3 and later): cushions are baked per chunk section like armor stands, in all sixteen
  colors, on full blocks and slabs, and stay baked while someone sits on them (the rider is drawn the normal way).
  A section is rebuilt as soon as one of its cushions changes (color, light, placed, broken). A named cushion stays
  baked until you look at it: while it is targeted it is drawn the normal way, with its name. Cushions showing their
  name all the time, on fire or glowing are drawn the normal way. With Iris shader packs they keep the entity id
  of the pack and cast their shadow like the stands.
- **Block displays and text displays** (1.7.0): displays that have not changed for a second are baked per chunk
  section like armor stands, with any transformation (translation, rotations, scale), brightness override, block
  states drawn by special renderers (chests, skulls), text backgrounds, text shadows, alignment, line wrapping and text
  opacity. Their box for frustum and hide behind blocks is the box of the vertices actually recorded, since a
  transformation can move a display far from its position. A section is rebuilt as soon as one of its displays
  moves or changes (block, text, colors, transformation, light, text background opacity setting). Displays that
  are being interpolated, glowing, riding an entity or casting a
  shadow, text displays seen through walls and text with obfuscated characters are drawn the normal way (displays
  facing the camera are baked since 1.7.8, see below). On 26.x,
  Fabric API turns block models into meshes of its renderer API; those meshes are recorded too. With Iris shader
  packs, block displays are baked with the same ids as vanilla Iris gives them, and text displays are drawn the
  normal way.
- **Baked entities at the edge of the distance and behind blocks** (1.6.0): a section of baked armor stands or
  cushions partly past the entity render distance used to be handed back to the game. It now stays baked and only
  the members that pass the game's own distance test are drawn (the GPU copy is redone when that set changes).
  Cushions are drawn up to 48 blocks away (entity distance at 100%), so most cushion sections around a player are
  in that case. Sections hidden behind solid blocks are skipped with the same test as heads (setting "Hide Baked
  Entities Behind Blocks", on by default), with three quarters of a block of margin around armor stands for held
  items. Armor stands with a hidden name are baked too now, until you look at one. The 0.4 ms per frame given to
  the hide behind blocks test now counts only the time spent testing: it was counted from the start of the frame,
  so tests made late in the frame (heads worn by entities, particles, baked entities) often found it used up and
  were skipped.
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
- **Hide particles behind blocks** (1.5.6, on by default, Entities tab): particles completely hidden behind solid
  blocks are not drawn, with the same safe test as heads (half a block of margin, very large particles always
  drawn). Up to 1.21.8 the game did not even skip particles out of view. Thousands of particles behind a stone wall:
  355 to 720 FPS on 1.21.8, 383 to 890 FPS on 26.3. Particles in plain view are never skipped.
- **Less work for Sodium** (1.5.6): with Sodium, block entities baked by Voltum are left out of Sodium's own loop
  over the block entities of each visible section (one per baked section is kept to draw it). Sodium used to look
  at every one of them every frame before Voltum skipped it; on a server profile that loop was 11% of the render
  thread. Works with Sodium 0.6 and 0.7, does nothing with other versions, and gives Sodium the full list back
  while a block is being mined. Since 1.5.9 the filtered list is kept on the section's first block entity and only
  rechecked when Voltum bakes or unbakes something, instead of a global table rebuilt for every section each time.
- **Broken blocks vanish at once** (1.5.7): with Sodium, a head, sign or banner that was broken stayed on screen for
  up to 4 ticks, because Sodium replaces the game's "block changed" calls and Voltum only noticed at its next check.
  A baked section is now redone the moment one of its block entities is removed, and Voltum also follows Sodium's
  block changes (hide behind blocks included, so opening a wall shows what is behind it right away).
- **Hide behind blocks and light updates** (1.6.2): on a server the light around the player changes all the time,
  and every light update made the hide behind blocks test start over, so it used its whole 0.4 ms every frame
  (11.7% of the render thread in a profile taken on a server). Only block changes count now: light does not change
  which blocks are solid. While walking, every step to a new block still means testing again, and a hidden baked
  section used to test each of its heads, signs or banners one by one: since 1.6.3 the box of the whole section is
  tested first. In a test walk around a wall of 1056 heads, the test time per frame went from 3.6 to 0.65 µs. New command
  `/voltum debug occlusion` (run it twice) shows how much the test costs in your game.
- **Redstone next to baked blocks** (1.7.1): a block change near baked heads, signs or banners (a lever, a repeater,
  a door) used to rebuild their chunk section, so a clock next to a sign wall rebuilt it several times per second.
  A block change now only marks the section, and at the next frame it is rebuilt only if one of its block entities
  really changed (state, text, colors, light). A lever flipped 12 times next to 24 signs: 0 sections rebuilt; a
  glowstone placed next to them still rebuilds them with the new light. Hide behind blocks starts over only when a
  block turns solid or stops being solid. With "hide far" on, baked blocks past the distance are left to their
  section instead of being tested one by one (with Sodium, each of them was tested every frame).
- **Entities that keep changing** (1.7.1): a baked armor stand, cushion or display that changes again within 30
  seconds of its last change waits longer before being baked again (1 second, then 2, 4, 8, up to 16), so a stand
  moved by a farm or a display updated by a plugin no longer rebuilds its section over and over. An entity that
  cannot be baked is not rechecked for 5 seconds. Armor stands holding enchanted items are baked now: only
  compasses and clocks, which change every frame, keep a stand out. Light around baked entities is checked every 4
  ticks instead of every tick.
- **Cheaper change checks** (1.7.2): each tick, a quarter of the baked sections is checked for a block entity that
  changed (state, text, colors, light). Reading the light of every member was the costly part; it is now read one
  check in four (about every 0.8 s). A light change still rebuilds the section at the next frame, because the game
  marks the section and a marked section is checked in full. 1056 baked signs: 29 to 15 µs per tick. Profiled on a
  server while walking, Voltum's share of the render thread is about half of 1.6.3's (hide behind blocks included).
- **Steadier frames when blocks are baked again** (1.7.3): a section used to be baked in a single frame (after a sign
  is edited, a light changes, or glowing sign outlines switch on as you walk up), so a section of 176 signs could
  take 5 ms of one frame. Baking is now spread over several frames, about 2 ms per frame at most, and this budget is
  shared with baked entities (each had its own 2 ms before). While a section waits for its turn, its heads, signs
  and banners are no longer checked again every frame. Re-uploading baked meshes to the GPU when the camera moves
  (needed for fog and sorting) is limited to 1 ms per frame instead of a vertex count. Fewer objects are created each
  frame (placement matrices, part sorting, quad sorting buffers), so garbage collections come less often. Wall of
  1056 signs: longest baking time in a frame 5.1 to 3.9 ms for one section, 4.1 to 3.2 ms for the whole wall; 528
  banners 2.6 to 2.0 ms, 1056 heads 2.3 to 2.0 ms. Average FPS unchanged.
- **Works together with Fast ImageFrames** (1.7.4): with Fast ImageFrames 1.8.1 or later, the two mods share one
  baking budget per frame (about 2 ms in total instead of 2 ms each), and item frames use Voltum's hide behind blocks
  test and its cache instead of a second copy of it. Each mod still works alone.
- **Faster hide behind blocks test** (1.7.5): the test walks the blocks between the camera and an object, slab by
  slab, and computes the outline of each slab. That outline is now built from four values prepared once per test
  axis, with two edges per slab instead of eight divisions. The result is the same for every box (checked on 33
  million random cases), each test is about 1.7 times faster, and the test budget runs out less often while walking.
  Fast ImageFrames 1.8.3 has the same change, so frames benefit with or without Voltum.
- **GPU drawing kept on 1.21.11 and 26.1** (1.7.6): the textures of a batch of baked objects are now looked up
  before its GPU pass opens. Looking them up inside the pass could load a texture used for the first time, the game
  refused it ("Close the existing render pass before performing additional commands"), and every baked object fell
  back to being copied each frame until the game was closed. Fast ImageFrames 1.8.6 has the same fix.
- **Glass block displays under shaders on 1.21.11** (1.7.7): on 1.21.11 the game puts translucent blocks of block
  displays (stained glass) in their own buffer and draws it at the very end of the main pass, after the deferred
  passes of the shader pack. Voltum drew them earlier with the other translucent objects, so Complementary's ambient
  occlusion saw them and darkened the ground around and under them (about 1% of the pixels of the test scene). They
  are now drawn at the same point as the game's own. Other versions use a buffer drawn earlier and were not affected.
- **Billboard displays baked** (1.7.8): block displays and text displays that face the camera (billboard center,
  vertical or horizontal, the usual setting for server holograms) are now baked too. They are recorded once without
  their rotation, and each frame every display is turned toward the camera with the game's own formula before its
  vertices are copied, so the text is never laid out again. Their box for frustum and hide behind blocks is the
  sphere the display can sweep while turning. 1024 billboard text displays: 60 to 618 FPS (1.21.8), 337 to 520 FPS
  (26.3). They stay normal while a shader pack is on.
- **Better Block Entities** (1.7.9): Fabulously Optimized ships Better Block Entities on 1.21.11 and 26.x. It
  draws signs itself and asks the game for their text in a form that Voltum's baked signs did not give, which
  crashed the game as soon as a sign came into view. When Better Block Entities optimizes signs (or banners),
  Voltum now leaves them to it and keeps baking heads, banners and entities. Tested with the full Fabulously
  Optimized pack on every supported version.
- **Glass block displays with ImmediatelyFast on 1.21.11** (1.7.9): since 1.7.7, Voltum draws translucent block
  displays (glass, stained glass) when the game empties its main buffer, as the game does. ImmediatelyFast replaces
  that buffer with its own, which empties itself without going through the game's code, so these displays were not
  drawn at all. Voltum now hooks the place where the game asks for the buffer to be emptied, whichever buffer it is.
- **Less work in the game's block entity loop** (1.7.10): the trick used with Sodium since 1.5.6 now also works
  without Sodium. In each visible section, the game's own loop over block entities gets a list without the baked
  ones, except one per Voltum section, which draws the whole section. The filtered list is kept until a section is
  baked or unbaked, and nothing is filtered while a block is being broken. Wall of 1056 signs without Sodium: about
  2.4 million block entity visits skipped per second, world render time 0.14 to 0.09 ms per frame on 1.21.8; the
  FPS change stays within noise on that wall (26.3 already spent only 0.02 ms there).
- **Minecraft 26.4** (1.7.10): new jar for 26.4 and 26.4.1 (Vulkan by default). Same features as on 26.3, tested
  with Vulkan and OpenGL, with improved transparency, with Sodium 0.9.4 and with Iris 1.12 and Complementary
  Reimagined (glowing block displays keep their glow: Iris now gives block models their own ids, and Voltum keeps
  them).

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

Cushions (1.6.0, Minecraft 26.3, median of 3 rounds), a 32 x 32 grid of cushions in every color, a quarter of them
on slabs, seen from above:

| Scene | vanilla | Voltum |
|---|---|---|
| 1024 cushions | 493 FPS | 716 FPS |
| 1024 cushions, 256 armor stands sitting on them | 320 FPS | 375 FPS |
| 1024 cushions behind a stone wall | 376 FPS | 1046 FPS (968 without hide behind blocks) |

The same view without cushions runs at 898 FPS. With Complementary Reimagined (Sodium, Iris, median of 2): 241 to
294 FPS (the view without cushions runs at 292), 147 to 214 FPS with the sitting stands, 192 to 306 FPS behind the
wall.

Block displays and text displays (1.7.0, median of 3 rounds), a 32 x 32 grid seen from above:

| Scene | 26.3 vanilla | 26.3 Voltum | 1.21.8 vanilla | 1.21.8 Voltum |
|---|---|---|---|---|
| 1024 block displays | 218 FPS | 977 FPS | 129 FPS | 682 FPS |
| 1024 text displays | 188 FPS | 939 FPS | 26 FPS | 649 FPS |
| 1024 text displays behind a stone wall | 189 FPS | 1090 FPS | 25 FPS | 733 FPS |

The same view without displays runs at 1452 FPS (26.3) and 883 FPS (1.21.8).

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
   wind; also after a resource reload, and after turning away, opening the creative inventory and turning back
   (`FH_RELOAD_ONLY=1` runs only these two); then flips a lever 12 times next to the baked signs (no section may be
   rebuilt), places a glowstone next to them (rebuilt with the new light, compared with vanilla) and checks that
   baked signs past the hide far distance are left to their section (`FH_CHANGE_ONLY=1` runs only this part);
5. compares screenshots of 512 armor stands in armor, bare, as holograms and with arms holding enchanted swords,
   sea lanterns, clocks and shields, from two sides, and checks that the stands are baked (those holding a clock
   stay out without rebuilding the others); on 26.3 and 26.4, 1024 cushions of every color on blocks and slabs, with armor stands sitting on them
   and with hidden names, from above, from the side, close, at the edge of the entity distance, behind a wall,
   while one named cushion is targeted (its name must show), after one is recolored and after one is broken;
   1024 block displays (12 kinds of blocks, rotated, scaled, some full bright) and 1024 text displays (default,
   colored and no background, shadow, left aligned, half opacity, three lines, gold text), from above, from the
   side, close, at the edge of the entity distance, behind a wall, after a change, during and after a
   transformation interpolation (left to vanilla, then baked again), with one text display seen through walls
   (left to vanilla) and after one is removed; block displays mixed with billboard text displays; and 1024
   billboard block and text displays (center, vertical and horizontal, with entity rotations) through the same
   views and changes;
6. measures walls of 1056 heads, 1056 signs, 528 banners, 128 armor stands, 400 item displays, the first appearance of 1056 skins, the hide far
   heads setting, and (`FH_OCCLUSION_ONLY=1`) heads hidden behind a wall.

`FH_GPU_BENCH=1` (walls of signs, banners and heads, still and walking: vanilla, 1.3.0 and the 1.2.0 path),
`FH_STANDS_BENCH=1` (512 armor stands in armor, bare, and as holograms: screenshots, then vanilla against Voltum),
`FH_CUSHIONS_BENCH=1` (26.3+, the cushion screenshots, then vanilla against Voltum; `FH_CUSHION_SCENES`),
`FH_DISPLAYS_BENCH=1` (the display screenshots, then vanilla against Voltum; `FH_DISPLAY_SCENES`),
`FH_MOVE_TESTS=1` (walks around a wall with glowing signs on one side and plain signs on the other, comparing each
stop with vanilla, then flies around 512 armor stands and counts slow frames and GPU uploads; `FH_RENDER_DISTANCE`),
`FH_CPU_BAKE=1` (forces the 1.2.0 path), `FH_OIT=1` (improved transparency on 26.3),
`FH_BLOCKS_ONLY=1` (signs and banners only), `FH_BENCH_ONLY=1`, `FH_VISUAL_ONLY=1`, `FH_ROUNDS` and `FH_DIAG=1` narrow the run. `SHADER_PACK=<zip>` turns on that
Iris shader pack (with Sodium and Iris in `EXTRA_MODS_DIR`), `SHADER_OPTIONS=<option=value;...>` sets its options. `EXTRA_CONFIG_DIR=<dir>` copies config files into the
test game before it starts. `GRAPHICS_BACKEND=vulkan|opengl` picks the renderer (26.3 and later). A mod built with a newer Loom than the project's can be added with
`JAVA_TOOL_OPTIONS=-Dfabric.addMods=<jar>`.

```bash
JAVA25_HOME=/path/to/jdk-25 ./tools/run_tests_watchdog.sh test-results/run.txt 1.21.6-1.21.8
```

## License

Licensed under the GNU Lesser General Public License version 3 (`COPYING.LESSER`), which adds permissions to the GNU
General Public License version 3 (`COPYING`). Both texts are also inside every jar.
