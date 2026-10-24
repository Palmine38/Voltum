package voltum.gametest;

import com.google.common.hash.Hashing;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
import voltum.bake.Kind;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
//#if MC >= 1.21.9
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
//#if MC >= 26.1
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
//#else
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
//#endif
//#else
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
//#endif
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
//#if MC >= 26.2
import net.minecraft.world.entity.EntityTypes;
//#endif
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
//#if MC >= 26.3
import net.minecraft.world.level.block.entity.SignTextSlot;
//#endif
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

public class FhGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LoggerFactory.getLogger("fastheads-gametest");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int WALL_W = 48;
    private static final int WALL_H = 22;
    private static final int WALL_DISTANCE = 22;
    private static final int SKINS = WALL_W * WALL_H;
    private static final int STAND_COLS = 16;
    private static final int STAND_ROWS = 8;
    private static final int DISPLAYS = 20;
    private static final int ROUNDS = envInt("FH_ROUNDS", 3);
    private static final double MAX_VISUAL_DIFF = 0.5;

    private static boolean recording;
    private static final long[] frames = new long[1 << 16];
    private static final long[] worldTimes = new long[1 << 16];
    private static long worldStart;
    private static long[] lastWorldTimes = new long[0];
    private static int frameCount;
    private static double walkX = Double.NaN;
    private static int walkTicks;
    private static double[] moveTarget;
    private static double moveSpeed;
    private static double[] lookAt;

    private enum Mode {
        VANILLA("vanilla"),
        FAST("Voltum"),
        NO_CACHE("FH without skin cache"),
        NO_BATCH("FH without entity batching"),
        NO_BAKE("FH without baked heads"),
        NO_ATLAS("FH without skin atlas"),
        NO_OCCLUSION("FH without hiding heads behind blocks"),
        MINIMAL("FH with every feature off"),
        CACHE_ONLY("FH with only the skin cache"),
        ATLAS_ONLY("FH with only the atlas"),
        BAKE_ONLY("FH with only baked heads"),
        BATCH_ONLY("FH with only entity batching"),
        NO_WAVE("Voltum, baked banners still"),
        CPU_BAKE("Voltum 1.2.0, baked blocks copied each frame"),
        CULL("FH, heads hidden past 32 blocks"),
        HIDDEN("FH, every head hidden");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private final List<ResolvableProfile> profiles = new ArrayList<>();
    private final List<String> results = new ArrayList<>();
    private final Map<String, List<double[]>> samples = new LinkedHashMap<>();
    private final List<ArmorStand> stands = new ArrayList<>();
    private final List<Display.ItemDisplay> displays = new ArrayList<>();
    private boolean shaders;
    private int baseX;
    private int baseY;
    private int baseZ;
    private int wallZ;

    private static int envInt(String name, int fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : Integer.parseInt(value);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        //#if MC >= 26.1
        LevelRenderEvents.START_MAIN.register(ctx -> worldStart = System.nanoTime());
        LevelRenderEvents.END_MAIN.register(ctx -> {
        //#elif MC >= 1.21.9
        WorldRenderEvents.START_MAIN.register(ctx -> worldStart = System.nanoTime());
        WorldRenderEvents.END_MAIN.register(ctx -> {
        //#else
        WorldRenderEvents.START.register(ctx -> worldStart = System.nanoTime());
        WorldRenderEvents.END.register(ctx -> {
        //#endif
            if (recording && frameCount < frames.length) {
                long now = System.nanoTime();
                frames[frameCount] = now;
                worldTimes[frameCount++] = now - worldStart;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!Double.isNaN(walkX) && client.player != null) {
                walkTicks++;
                client.player.setPos(walkX + 4.0 * Math.sin(walkTicks * Math.PI * 2.0 / 80.0), client.player.getY(), client.player.getZ());
            }
            if (moveTarget != null && client.player != null) {
                double dx = moveTarget[0] - client.player.getX();
                double dy = moveTarget[1] - client.player.getY();
                double dz = moveTarget[2] - client.player.getZ();
                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double s = d <= moveSpeed ? 1.0 : moveSpeed / d;
                client.player.setPos(client.player.getX() + dx * s, client.player.getY() + dy * s, client.player.getZ() + dz * s);
                client.player.setDeltaMovement(0.0, 0.0, 0.0);
                if (lookAt != null) {
                    double lx = lookAt[0] - client.player.getX();
                    double ly = lookAt[1] - client.player.getEyeY();
                    double lz = lookAt[2] - client.player.getZ();
                    client.player.setYRot((float) Math.toDegrees(Math.atan2(-lx, lz)));
                    client.player.setXRot((float) -Math.toDegrees(Math.atan2(ly, Math.sqrt(lx * lx + lz * lz))));
                }
                if (d <= moveSpeed) {
                    moveTarget = null;
                }
            }
        });
        context.runOnClient(client -> {
            client.options.framerateLimit().set(260);
            client.options.enableVsync().set(false);
            client.options.cloudStatus().set(CloudStatus.OFF);
            client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            //#if MC >= 26.3
            if (System.getenv("FH_OIT") != null) {
                client.options.improvedTransparency().set(true);
            }
            //#endif
            //#if MC >= 26.2
            if (!client.gui.hud.isHidden()) {
                client.gui.hud.toggle();
            }
            //#else
            client.options.hideGui = true;
            //#endif
        });
        context.runOnClient(client -> writeSkins(client.getSkinManager()));
        String pack = System.getenv("SHADER_PACK");
        if (pack != null) {
            enableShaderPack(context, Path.of(pack));
            shaders = true;
        }
        List<String> mods = new ArrayList<>();
        for (String id : new String[]{"sodium", "iris", "entityculling", "imageframeclient"}) {
            if (FabricLoader.getInstance().isModLoaded(id)) {
                mods.add(id);
            }
        }
        results.add("other mods: " + (mods.isEmpty() ? "none" : String.join(", ", mods)) + ", rounds: " + ROUNDS);
        if (System.getenv("FH_OIT") != null) {
            results.add("improved transparency on");
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            prepareWorld(world);
            context.waitTicks(400);
            waitForChunks(world);
            if (shaders) {
                check(context.computeOnClient(client -> voltum.render.Shaders.active()), "shader pack in use: " + Path.of(pack).getFileName());
            }
            if (System.getenv("FH_OCCLUSION_ONLY") != null) {
                occlusionBench(context, world);
                summary();
            } else if (System.getenv("FH_GPU_BENCH") != null) {
                gpuBench(context, world);
                summary();
            } else if (System.getenv("FH_STANDS_BENCH") != null) {
                if (System.getenv("FH_BENCH_ONLY") == null) {
                    standVisualChecks(context, world);
                }
                if (System.getenv("FH_VISUAL_ONLY") == null) {
                    standsBench(context, world);
                    summary();
                }
            } else if (System.getenv("FH_MOVE_TESTS") != null) {
                if (System.getenv("FH_BENCH_ONLY") == null) {
                    signWalk(context, world);
                }
                if (System.getenv("FH_VISUAL_ONLY") == null) {
                    standsMove(context, world);
                    summary();
                }
            } else if (System.getenv("FH_BLOCKS_ONLY") != null) {
                if (System.getenv("FH_BENCH_ONLY") == null) {
                    blockVisualChecks(context, world);
                }
                if (System.getenv("FH_VISUAL_ONLY") == null) {
                    blockBench(context, world);
                    summary();
                }
            } else {
            if (System.getenv("FH_BENCH_ONLY") == null) {
                visualChecks(context, world);
                blockVisualChecks(context, world);
                standVisualChecks(context, world);
                configScreenCheck(context);
            }
            if (System.getenv("FH_VISUAL_ONLY") == null) {
                wallBench(context, world);
                entityBench(context, world);
                blockBench(context, world);
                summary();
            }
            }
            setMode(context, Mode.FAST);
            logResults();
            dumpJfr();
            context.waitTicks(100);
        }
    }

    private void prepareWorld(TestSingleplayerContext world) {
        waitForChunks(world);
        world.getServer().runCommand(shaders ? "time set 10000" : "time set noon");
        world.getServer().runCommand("gamerule doDaylightCycle false");
        world.getServer().runCommand("gamerule doMobSpawning false");
        world.getServer().runCommand("gamerule randomTickSpeed 0");
        world.getServer().runCommand("weather clear");
        world.getServer().runOnServer(server -> {
            BlockPos base = server.getPlayerList().getPlayers().get(0).blockPosition();
            baseX = base.getX();
            baseY = base.getY();
            baseZ = base.getZ();
        });
        wallZ = baseZ - WALL_DISTANCE;
    }

    private void writeSkins(SkinManager skinManager) {
        Path root;
        try {
            Field textures = SkinManager.class.getDeclaredField("skinTextures");
            textures.setAccessible(true);
            Object cache = textures.get(skinManager);
            Field rootField = cache.getClass().getDeclaredField("root");
            rootField.setAccessible(true);
            root = (Path) rootField.get(cache);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
        Random random = new Random(42);
        for (int i = 0; i < SKINS * 2; i++) {
            String hash = Hashing.sha256().hashString("fastheads-bench-" + i, StandardCharsets.UTF_8).toString();
            String file = Hashing.sha1().hashUnencodedChars(hash).toString();
            Path path = root.resolve(file.substring(0, 2)).resolve(file);
            BufferedImage image = skin(random, i % 10 == 9);
            try {
                if (!Files.isRegularFile(path)) {
                    Files.createDirectories(path.getParent());
                    ImageIO.write(image, "png", path.toFile());
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
            Property textures = new Property("textures", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
            UUID id = UUID.nameUUIDFromBytes(("fastheads-" + i).getBytes(StandardCharsets.UTF_8));
            //#if MC >= 1.21.9
            profiles.add(ResolvableProfile.createResolved(new GameProfile(id, "FH" + i, new PropertyMap(ImmutableMultimap.of("textures", textures)))));
            //#else
            PropertyMap properties = new PropertyMap();
            properties.put("textures", textures);
            profiles.add(new ResolvableProfile(Optional.empty(), Optional.of(id), properties));
            //#endif
        }
    }

    private static BufferedImage skin(Random random, boolean translucentHat) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int base = random.nextInt(0xFFFFFF);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int r = Math.clamp(((base >> 16) & 0xFF) + random.nextInt(60) - 30, 0, 255);
                int g = Math.clamp(((base >> 8) & 0xFF) + random.nextInt(60) - 30, 0, 255);
                int b = Math.clamp((base & 0xFF) + random.nextInt(60) - 30, 0, 255);
                int alpha = 0xFF;
                if (x >= 32 && y < 16) {
                    int roll = random.nextInt(3);
                    alpha = roll == 0 ? 0xFF : translucentHat && roll == 1 ? 0x80 : 0;
                }
                image.setRGB(x, y, (alpha << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return image;
    }

    private void visualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX + 60;
        int oz = baseZ;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -5; x <= 5; x++) {
                for (int y = 0; y < 5; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            int i = 0;
            for (int x = -4; x <= 4; x++) {
                for (int y = 1; y <= 2; y++) {
                    BlockPos pos = new BlockPos(ox + x, baseY + y, oz);
                    BlockState state = Blocks.PLAYER_WALL_HEAD.defaultBlockState().setValue(WallSkullBlock.FACING, Direction.SOUTH);
                    level.setBlock(pos, state, 2);
                    if (level.getBlockEntity(pos) instanceof SkullBlockEntity skull) {
                        setOwner(skull, profiles.get(i == 3 ? 9 : i));
                        level.sendBlockUpdated(pos, state, state, 2);
                    }
                    i++;
                }
            }
            Block[] skulls = {Blocks.SKELETON_SKULL, Blocks.CREEPER_HEAD, Blocks.ZOMBIE_HEAD, Blocks.DRAGON_HEAD, Blocks.PIGLIN_HEAD, Blocks.WITHER_SKELETON_SKULL};
            for (int x = -4; x <= 4; x++) {
                BlockPos pos = new BlockPos(ox + x, baseY, oz + 2);
                BlockState state = Blocks.PLAYER_HEAD.defaultBlockState().setValue(SkullBlock.ROTATION, (x + 4) * 2 % 16);
                level.setBlock(pos, state, 2);
                if (level.getBlockEntity(pos) instanceof SkullBlockEntity skull) {
                    setOwner(skull, profiles.get(20 + x + 4 == 25 ? 19 : 20 + x + 4));
                    level.sendBlockUpdated(pos, state, state, 2);
                }
            }
            for (int s = 0; s < skulls.length; s++) {
                level.setBlock(new BlockPos(ox - 3 + s, baseY, oz + 4), skulls[s].defaultBlockState().setValue(SkullBlock.ROTATION, s * 3), 2);
            }
            //#if MC >= 26.2
            level.setBlock(new BlockPos(ox + 3, baseY + 2, oz + 1), Blocks.STAINED_GLASS.red().defaultBlockState(), 2);
            //#else
            level.setBlock(new BlockPos(ox + 3, baseY + 2, oz + 1), Blocks.RED_STAINED_GLASS.defaultBlockState(), 2);
            //#endif
            level.setBlock(new BlockPos(ox - 3, baseY + 1, oz + 1), Blocks.GLASS.defaultBlockState(), 2);

            //#if MC >= 26.2
            ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
            //#else
            ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, level);
            //#endif
            stand.setNoGravity(true);
            //#if MC >= 1.21.5
            stand.snapTo(ox - 1.5, baseY, oz + 6.5, 180.0F, 0.0F);
            //#else
            stand.moveTo(ox - 1.5, baseY, oz + 6.5, 180.0F, 0.0F);
            //#endif
            stand.setYHeadRot(180.0F);
            stand.setYBodyRot(180.0F);
            stand.setItemSlot(EquipmentSlot.HEAD, head(profiles.get(30)));
            level.addFreshEntity(stand);
            //#if MC >= 26.2
            ArmorStand turned = new ArmorStand(EntityTypes.ARMOR_STAND, level);
            //#else
            ArmorStand turned = new ArmorStand(EntityType.ARMOR_STAND, level);
            //#endif
            turned.setNoGravity(true);
            turned.setInvisible(true);
            //#if MC >= 1.21.5
            turned.snapTo(ox + 0.5, baseY, oz + 6.5, 135.0F, 0.0F);
            //#else
            turned.moveTo(ox + 0.5, baseY, oz + 6.5, 135.0F, 0.0F);
            //#endif
            turned.setYHeadRot(135.0F);
            turned.setYBodyRot(135.0F);
            turned.setItemSlot(EquipmentSlot.HEAD, head(profiles.get(39)));
            level.addFreshEntity(turned);
            //#if MC >= 26.2
            Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
            //#else
            Display.ItemDisplay display = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
            //#endif
            display.setPos(ox + 2.5, baseY + 1.5, oz + 6.5);
            display.getSlot(0).set(head(profiles.get(31)));
            level.addFreshEntity(display);
            BlockPos framePos = new BlockPos(ox + 5, baseY + 3, oz);
            ItemFrame frame = new ItemFrame(level, framePos, Direction.SOUTH);
            frame.setItem(head(profiles.get(32)), false);
            level.addFreshEntity(frame);
        });
        context.waitTicks(60);
        waitForChunks(world);

        String[][] views = {
                {"front", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 15", ox + 0.5, baseY + 1, oz + 11.5)},
                {"close", String.format(Locale.ROOT, "tp @a %.1f %.2f %.1f 180 0", ox + 0.5, baseY + 0.0, oz + 1.6)},
                {"grazing", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 105 10", ox + 9.5, baseY + 1, oz + 2.5)},
                {"behind", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 10", ox + 0.5, baseY + 1, oz - 0.0 + 12.5)},
                {"floor", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 65", ox + 0.5, baseY + 3, oz + 6.5)},
                {"glass", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 160 10", ox + 2.0, baseY + 1, oz + 4.5)},
        };
        views[3][1] = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 20", ox + 0.5, baseY + 2, oz - 6.5);
        for (String[] view : views) {
            compareView(context, world, view[0], view[1], 30);
        }
        int atlas = context.computeOnClient(client -> HeadAtlas.INSTANCE.size());
        check(atlas >= 20, "skins copied to the head atlas: " + atlas);
        int baked = 0;
        for (int i = 0; i < 20 && baked < 20; i++) {
            context.waitTicks(10);
            baked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.HEAD));
        }
        check(baked >= 20, "visual scene heads baked: " + baked);
    }

    private void blockVisualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX - 60;
        int oz = baseZ;
        Block[] walls = {Blocks.OAK_WALL_SIGN, Blocks.SPRUCE_WALL_SIGN, Blocks.BIRCH_WALL_SIGN, Blocks.CHERRY_WALL_SIGN, Blocks.BAMBOO_WALL_SIGN, Blocks.CRIMSON_WALL_SIGN};
        Block[] standing = {Blocks.OAK_SIGN, Blocks.SPRUCE_SIGN, Blocks.BIRCH_SIGN, Blocks.CHERRY_SIGN, Blocks.BAMBOO_SIGN, Blocks.CRIMSON_SIGN};
        Block[] wallHanging = {Blocks.OAK_WALL_HANGING_SIGN, Blocks.SPRUCE_WALL_HANGING_SIGN, Blocks.BIRCH_WALL_HANGING_SIGN, Blocks.CHERRY_WALL_HANGING_SIGN,
                Blocks.BAMBOO_WALL_HANGING_SIGN, Blocks.CRIMSON_WALL_HANGING_SIGN};
        Block[] hanging = {Blocks.OAK_HANGING_SIGN, Blocks.SPRUCE_HANGING_SIGN, Blocks.BIRCH_HANGING_SIGN, Blocks.CHERRY_HANGING_SIGN, Blocks.BAMBOO_HANGING_SIGN,
                Blocks.CRIMSON_HANGING_SIGN};
        DyeColor[] colors = {DyeColor.BLACK, DyeColor.RED, DyeColor.BLUE, DyeColor.WHITE, DyeColor.BLACK, DyeColor.LIME};
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -7; x <= 7; x++) {
                for (int y = 0; y < 7; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            for (int i = 0; i < 6; i++) {
                boolean glowing = i == 2 || i == 3 || i == 4;
                SignText front = signText(colors[i], glowing, "Voltum", "sign " + i, i % 2 == 0 ? "Diamonds" : "64 for 1", "<" + i * 37 + ">");
                SignText back = signText(colors[5 - i], !glowing, "Back", "of " + i);
                setSign(level, new BlockPos(ox - 6 + i, baseY + 1, oz), walls[i].defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH), front, null);
                setSign(level, new BlockPos(ox - 6 + i, baseY + 3, oz + 1), wallHanging[i].defaultBlockState().setValue(WallHangingSignBlock.FACING, Direction.SOUTH), front, back);
                setSign(level, new BlockPos(ox - 6 + i, baseY + 3, oz + 4),
                        hanging[i].defaultBlockState().setValue(CeilingHangingSignBlock.ROTATION, i * 3).setValue(CeilingHangingSignBlock.ATTACHED, i % 2 == 0), front, back);
                setSign(level, new BlockPos(ox - 6 + i, baseY, oz + 6), standing[i].defaultBlockState().setValue(StandingSignBlock.ROTATION, i * 3), front, back);
                setBanner(level, new BlockPos(ox + 1 + i, baseY + 4, oz), wallBanner(i % 2 == 0).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.SOUTH),
                        patterns(level, i, 2 + i));
                setBanner(level, new BlockPos(ox + 1 + i, baseY, oz + 6), standingBanner(i % 2 == 1).defaultBlockState().setValue(BannerBlock.ROTATION, i * 3),
                        patterns(level, i + 3, 1 + i * 2));
            }
        });
        world.getServer().runCommand("tick freeze");
        context.waitTicks(60);
        waitForChunks(world);
        String[][] views = {
                {"signs-front", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", ox + 0.5, baseY + 2, oz + 10.5)},
                {"signs-far", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 5", ox + 0.5, baseY + 3, oz + 21.5)},
                {"signs-close", String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 180 10", ox - 3.5, baseY + 1.5, oz + 2.8)},
                {"signs-side", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 120 10", ox + 9.5, baseY + 2, oz + 4.5)},
                {"signs-back", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 10", ox + 0.5, baseY + 1, oz + 2.5)},
                {"signs-behind-wall", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 10", ox + 0.5, baseY + 2, oz - 6.5)},
        };
        for (String[] view : views) {
            compareView(context, world, view[0], view[1], 30, true);
        }
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 180 0", ox + 3.5, baseY + 1.5, oz + 9.5));
        setMode(context, Mode.VANILLA);
        context.waitTicks(30);
        Path before = context.takeScreenshot("visual-banners-before-step-vanilla");
        int bakedBanners = 0;
        int stillBaked = 0;
        int rebuilds = 0;
        int rebuildsAfter = -1;
        Path moved = null;
        Path after = null;
        for (int attempt = 0; attempt < 3 && (rebuilds != rebuildsAfter || stillBaked < 12); attempt++) {
            setMode(context, Mode.FAST);
            context.waitTicks(60);
            bakedBanners = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.BANNER));
            rebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.BANNER));
            int signRebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
            world.getServer().runCommand("tick step 37");
            context.waitTicks(80);
            moved = context.takeScreenshot("visual-banners-after-step-fast");
            stillBaked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.BANNER));
            rebuildsAfter = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.BANNER));
            int signRebuildsAfter = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
            log("sections rebuilt during the step: banners " + (rebuildsAfter - rebuilds) + ", signs " + (signRebuildsAfter - signRebuilds));
            setMode(context, Mode.VANILLA);
            context.waitTicks(30);
            after = context.takeScreenshot("visual-banners-after-step-vanilla");
        }
        log(String.format(Locale.ROOT, "visual banners: 37 ticks move %.3f%% pixels in vanilla", differingPercent(before, after)));
        check(bakedBanners >= 12 && stillBaked >= 12 && rebuilds == rebuildsAfter, "banners stay baked while they wave: " + bakedBanners + ", " + stillBaked
                + ", sections rebuilt meanwhile: " + (rebuildsAfter - rebuilds));
        double waved = differingPercent(after, moved);
        check(waved < MAX_VISUAL_DIFF, String.format(Locale.ROOT, "visual banners waved 37 ticks after baking: %.3f%% pixels differ from vanilla", waved));
        world.getServer().runCommand("tick unfreeze");
        setMode(context, Mode.FAST);
        int signs = 0;
        int banners = 0;
        for (int i = 0; i < 20 && (signs < 24 || banners < 12); i++) {
            context.waitTicks(10);
            signs = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
            banners = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.BANNER));
        }
        log("visual scene: baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
        check(signs >= 24, "visual scene signs baked: " + signs);
        check(banners >= 12, "visual scene banners baked: " + banners);
    }

    private void blockBench(ClientGameTestContext context, TestSingleplayerContext world) {
        int wall = baseZ + WALL_DISTANCE;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall + 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        String front = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -10", baseX + 0.5, baseY, baseZ + 0.5);
        String behind = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 5", baseX + 0.5, baseY + 3, wall + 14.5);
        String edge = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -5", baseX + 0.5, baseY + 3, wall - 58.5);
        String[] names = {"wall, 1056 signs with text", "wall, 528 banners with 6 patterns", "1056 signs behind a stone wall", "528 banners behind a stone wall",
                "1056 signs at the edge of range", "528 banners at the edge of range"};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST, Mode.NO_BAKE, Mode.CULL}, {Mode.VANILLA, Mode.FAST, Mode.NO_BAKE, Mode.NO_WAVE, Mode.CULL},
                {Mode.VANILLA, Mode.FAST, Mode.NO_OCCLUSION}, {Mode.VANILLA, Mode.FAST, Mode.NO_OCCLUSION}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST}};
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                placeBlockWall(world, wall, variant % 2);
                world.getServer().runCommand(variant < 2 ? front : variant < 4 ? behind : edge);
                context.waitTicks(20);
                waitForChunks(world);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        world.getServer().runCommand(front);
        setMode(context, Mode.FAST);
        placeBlockWall(world, wall, 0);
        context.waitTicks(40);
        int signs = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        check(signs >= SKINS, "wall signs baked: " + signs);
        world.getServer().runCommand("tick freeze");
        compareView(context, world, "sign-wall-near", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 20 -5", baseX + 0.5, baseY + 3, wall - 6.5), 40, true);
        compareView(context, world, "sign-wall-edge-of-range", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -5", baseX + 0.5, baseY + 3, wall - 60.5), 40, true);
        world.getServer().runCommand("tick unfreeze");
        placeBlockWall(world, wall, 1);
        world.getServer().runCommand(front);
        context.waitTicks(40);
        int banners = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.BANNER));
        check(banners >= SKINS / 2, "wall banners baked: " + banners);
        world.getServer().runCommand("tick freeze");
        compareView(context, world, "banner-wall-edge-of-range", edge, 40, true);
        compareView(context, world, "banner-wall-near", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 20 -5", baseX + 0.5, baseY + 3, wall - 6.5), 40, true);
        world.getServer().runCommand("tick unfreeze");
        placeBlockWall(world, wall, 2);
        context.waitTicks(20);
    }

    private void gpuBench(ClientGameTestContext context, TestSingleplayerContext world) {
        int wall = baseZ + WALL_DISTANCE;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall + 1), Blocks.STONE.defaultBlockState(), 2);
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wallZ - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        String towardsBlocks = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -10", baseX + 0.5, baseY, baseZ + 0.5);
        String towardsHeads = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5);
        String[] names = {"1056 signs", "528 banners", "1056 heads", "nothing"};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST, Mode.CPU_BAKE}, {Mode.VANILLA, Mode.FAST, Mode.CPU_BAKE, Mode.NO_WAVE}, {Mode.VANILLA, Mode.FAST, Mode.CPU_BAKE},
                {Mode.FAST}};
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                String only = System.getenv("FH_GPU_SCENES");
                if (only != null && !only.contains(names[variant])) {
                    continue;
                }
                placeBlockWall(world, wall, variant < 2 ? variant : 2);
                placeWall(world, variant == 2 ? 0 : 3);
                world.getServer().runCommand(variant == 2 ? towardsHeads : towardsBlocks);
                context.waitTicks(20);
                waitForChunks(world);
                for (boolean walking : new boolean[] {false, true}) {
                    for (Mode mode : order(modes[variant], round)) {
                        setMode(context, mode);
                        if (walking) {
                            context.runOnClient(client -> {
                                walkTicks = 0;
                                walkX = client.player.getX();
                            });
                        }
                        measure(context, names[variant] + (walking ? ", walking" : ", still"), mode);
                        if (walking) {
                            context.runOnClient(client -> {
                                double x = walkX;
                                walkX = Double.NaN;
                                client.player.setPos(x, client.player.getY(), client.player.getZ());
                            });
                        }
                    }
                }
            }
        }
        placeBlockWall(world, wall, 2);
        placeWall(world, 3);
    }

    private static final String[] STAND_SCENES = {"512 armor stands with armor and sword", "512 bare armor stands", "512 holograms"};

    private List<ArmorStand> spawnCrowd(TestSingleplayerContext world) {
        List<ArmorStand> crowd = new ArrayList<>();
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = 0; row < 16; row++) {
                for (int col = 0; col < 32; col++) {
                    //#if MC >= 26.2
                    ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
                    //#else
                    ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, level);
                    //#endif
                    stand.setNoGravity(true);
                    //#if MC >= 1.21.5
                    stand.snapTo(baseX - 16 + col + 0.5, baseY, baseZ + 6 + row + 0.5, (row * 32 + col) * 37 % 360, 0.0F);
                    //#else
                    stand.moveTo(baseX - 16 + col + 0.5, baseY, baseZ + 6 + row + 0.5, (row * 32 + col) * 37 % 360, 0.0F);
                    //#endif
                    level.addFreshEntity(stand);
                    crowd.add(stand);
                }
            }
        });
        return crowd;
    }

    private void dressCrowd(ClientGameTestContext context, TestSingleplayerContext world, List<ArmorStand> crowd, int variant) {
        world.getServer().runOnServer(server -> {
            for (int i = 0; i < crowd.size(); i++) {
                ArmorStand stand = crowd.get(i);
                boolean armor = variant == 0;
                stand.setItemSlot(EquipmentSlot.HEAD, armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_HELMET : Items.IRON_HELMET) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.CHEST, armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_CHESTPLATE : Items.IRON_CHESTPLATE) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.LEGS, armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_LEGGINGS : Items.IRON_LEGGINGS) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.FEET, armor ? new ItemStack(i % 3 == 0 ? Items.GOLDEN_BOOTS : Items.IRON_BOOTS) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.MAINHAND, armor ? new ItemStack(i % 2 == 0 ? Items.IRON_SWORD : Items.SHIELD) : ItemStack.EMPTY);
                stand.setInvisible(variant >= 2);
                stand.setCustomName(variant == 2 ? Component.literal("Hologram line " + i) : null);
                stand.setCustomNameVisible(variant == 2);
            }
        });
        context.waitTicks(20);
    }

    private String crowdView() {
        return String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -12", baseX + 0.5, baseY, baseZ + 26.5);
    }

    private void standVisualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        List<ArmorStand> crowd = spawnCrowd(world);
        for (int variant = 0; variant < STAND_SCENES.length; variant++) {
            dressCrowd(context, world, crowd, variant);
            String name = "stands-" + variant;
            compareView(context, world, name, crowdView(), 40, true);
            int baked = context.computeOnClient(client -> BakedEntities.INSTANCE.bakedCount());
            check(variant == 2 ? baked < 512 : baked >= 512, "stands baked in scene " + variant + ": " + baked);
            log("stands scene " + variant + ": baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
            //#if MC < 26.2
            log("stands scene " + variant + ": " + context.computeOnClient(client -> client.levelRenderer.getEntityStatistics()));
            //#endif
            compareView(context, world, name + "-side", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 120 25", baseX + 20.5, baseY + 6, baseZ + 20.5), 40, true);
        }
        world.getServer().runOnServer(server -> crowd.forEach(ArmorStand::discard));
        context.waitTicks(5);
    }

    private void standsBench(ClientGameTestContext context, TestSingleplayerContext world) {
        List<ArmorStand> crowd = spawnCrowd(world);
        String[] names = {STAND_SCENES[0], STAND_SCENES[1], STAND_SCENES[2], "nothing"};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST}, {Mode.FAST}};
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                String only = System.getenv("FH_STAND_SCENES");
                if (only != null && !only.contains(names[variant])) {
                    continue;
                }
                dressCrowd(context, world, crowd, variant);
                world.getServer().runCommand(crowdView());
                waitForChunks(world);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        world.getServer().runOnServer(server -> crowd.forEach(ArmorStand::discard));
    }

    private void goTo(ClientGameTestContext context, double x, double y, double z, double speed) {
        context.runOnClient(client -> {
            moveSpeed = speed;
            moveTarget = new double[] {x, y, z};
        });
        for (int i = 0; i < 6000 && context.computeOnClient(client -> moveTarget != null); i++) {
            context.waitTick();
        }
    }

    private void signWalk(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = ((baseX + 60) >> 4 << 4) + 8;
        int oz = (baseZ >> 4 << 4) + 8;
        DyeColor[] colors = {System.getenv("FH_WALK_COLORS") != null ? DyeColor.RED : DyeColor.BLACK};
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -5; x <= 5; x++) {
                for (int y = 0; y < 5; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            for (int x = -4; x <= 4; x++) {
                for (int y = 0; y < 3; y++) {
                    int i = (x + 4) * 3 + y;
                    DyeColor color = colors[(x + 4 + y) % colors.length];
                    String[] lines = {"Shop " + i, i % 2 == 0 ? "Diamonds" : "Gold", (i + 1) + " for 1", "@" + i * 37};
                    setSign(level, new BlockPos(ox + x, baseY + y, oz - 1), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH),
                            signText(color, true, lines), null);
                    setSign(level, new BlockPos(ox + x, baseY + y, oz + 1), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH),
                            signText(color, false, lines), null);
                }
                DyeColor color = colors[(x + 4) % colors.length];
                setSign(level, new BlockPos(ox + x, baseY, oz - 8), Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8),
                        signText(color, true, "Front " + x, "glowing"), signText(color, false, "Back " + x, "plain"));
            }
        });
        double cx = ox + 0.5;
        double cy = baseY + 1.5;
        double cz = oz + 0.5;
        double[][] path = {
                {0, 1, -26, 1}, {2, 1, -6, 1}, {-3, 1, -22, 1}, {14, 1, -10, 0}, {14, 1, 10, 0}, {1, 1, 6, 1}, {0, 12, 14, 1},
                {-14, 1, 10, 0}, {-14, 1, -10, 0}, {0, 1, -7, 1}, {0, 1, -26, 1}, {0, 20, -16, 1}, {5, 0, -12, 1}};
        world.getServer().runCommand("tick freeze");
        Map<Integer, Path> vanilla = new LinkedHashMap<>();
        for (Mode mode : new Mode[] {Mode.VANILLA, Mode.FAST}) {
            context.runOnClient(client -> {
                lookAt = new double[] {cx, cy, cz};
                client.player.getAbilities().flying = true;
            });
            goTo(context, cx + path[0][0], baseY + path[0][1], cz + path[0][2], 100.0);
            setMode(context, mode);
            context.waitTicks(60);
            waitForChunks(world);
            context.waitTicks(20);
            int rebuildsBefore = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
            for (int i = 0; i < path.length; i++) {
                goTo(context, cx + path[i][0], baseY + path[i][1], cz + path[i][2], 0.3);
                if (path[i][3] == 0) {
                    continue;
                }
                context.waitTicks(10);
                Path shot = context.takeScreenshot("walk-signs-" + i + "-" + mode.name().toLowerCase(Locale.ROOT));
                if (mode == Mode.VANILLA) {
                    vanilla.put(i, shot);
                } else {
                    int signs = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
                    int rebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN)) - rebuildsBefore;
                    double diff = differingPercent(vanilla.get(i), shot);
                    log(String.format(Locale.ROOT, "walk signs point %d: %.3f%% pixels differ, %d signs baked, %d sign sections rebuilt so far", i, diff, signs, rebuilds));
                    results.add(String.format(Locale.ROOT, "walk signs point %d: %.3f%% differ, %d baked", i, diff, signs));
                }
            }
        }
        context.runOnClient(client -> lookAt = null);
        world.getServer().runCommand("tick unfreeze");
    }

    private void standsMove(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode creative @a");
        List<ArmorStand> crowd = spawnCrowd(world);
        dressCrowd(context, world, crowd, 0);
        int distance = envInt("FH_RENDER_DISTANCE", 8);
        context.runOnClient(client -> client.options.renderDistance().set(distance));
        context.waitTicks(40);
        double cx = baseX + 0.5;
        double cy = baseY + 1.0;
        double cz = baseZ + 14.0;
        double[][] path = {{20, 2, -6}, {20, 15, 0}, {-20, 15, -4}, {-20, 2, -6}, {0, 25, -10}, {0, 2, -6}, {0, 2, -30}, {0, 2, -6}};
        for (int round = 0; round < ROUNDS; round++) {
            for (Mode mode : order(new Mode[] {Mode.VANILLA, Mode.FAST}, round)) {
                context.runOnClient(client -> {
                    lookAt = new double[] {cx, cy, cz};
                    client.player.getAbilities().flying = true;
                });
                goTo(context, cx, baseY + 2, cz - 20, 100.0);
                setMode(context, mode);
                context.waitTicks(120);
                for (boolean moving : new boolean[] {false, true}) {
                    String name = "512 armor stands, " + (moving ? "flying around" : "still") + " | " + mode.label;
                    long[] before = context.computeOnClient(client -> BakedBlocks.gpuUploads());
                    startFrames(context);
                    if (moving) {
                        for (double[] point : path) {
                            goTo(context, cx + point[0], baseY + point[1], cz + point[2], 0.35);
                        }
                    } else {
                        context.waitTicks(100);
                    }
                    long[] times = stopFrames(context);
                    long[] after = context.computeOnClient(client -> BakedBlocks.gpuUploads());
                    double[] ms = frameTimes(times);
                    double seconds = (times[times.length - 1] - times[0]) / 1e9;
                    double fps = (times.length - 1) / seconds;
                    double[] sorted = ms.clone();
                    Arrays.sort(sorted);
                    double median = sorted[sorted.length / 2];
                    double p99 = sorted[Math.min(sorted.length - 1, (int) (sorted.length * 0.99))];
                    double max = sorted[sorted.length - 1];
                    int spikes = 0;
                    for (double m : ms) {
                        if (m > 33.0) {
                            spikes++;
                        }
                    }
                    String line = String.format(Locale.ROOT, "%-60s %7.1f FPS  median %6.2f ms  p99 %6.2f ms  max %6.1f ms  frames >33ms %d  meshes rebuilt %d (%d vertices)",
                            name, fps, median, p99, max, spikes, after[0] - before[0], after[1] - before[1]);
                    log(line);
                    results.add(line);
                }
            }
        }
        context.runOnClient(client -> {
            lookAt = null;
            client.options.renderDistance().set(2);
        });
        context.waitTicks(40);
        compareView(context, world, "stands-fog", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 5", cx, baseY + 2, cz - 30.0), 60, true);
        compareView(context, world, "stands-fog-high", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 40", cx, baseY + 22, cz - 22.0), 60, true);
        context.runOnClient(client -> client.options.renderDistance().set(distance));
        world.getServer().runOnServer(server -> crowd.forEach(ArmorStand::discard));
    }

    private void placeBlockWall(TestSingleplayerContext world, int wall, int variant) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            int i = 0;
            for (int row = 0; row < WALL_H; row++) {
                for (int col = 0; col < WALL_W; col++) {
                    BlockPos pos = new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall);
                    if (variant == 0) {
                        DyeColor color = DyeColor.values()[i % 16];
                        SignText text = signText(color, i % 8 == 0, "Shop " + i, i % 3 == 0 ? "Diamonds" : "Iron ingots", (i % 64 + 1) + " for " + (i % 5 + 1), "@" + (i * 7919 % 1000));
                        setSign(level, pos, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH), text, null);
                    } else if (variant == 1 && row % 2 == 1) {
                        setBanner(level, pos, wallBanner(i % 3 == 0).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.NORTH), patterns(level, i, 6));
                    } else if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                    i++;
                }
            }
        });
    }

    private static SignText signText(DyeColor color, boolean glowing, String... lines) {
        //#if MC >= 26.3
        List<Component> messages = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            messages.add(Component.literal(i < lines.length ? lines[i] : ""));
        }
        return new SignText(messages, messages, color, glowing);
        //#else
        SignText text = new SignText();
        for (int i = 0; i < lines.length && i < 4; i++) {
            text = text.setMessage(i, Component.literal(lines[i]));
        }
        return text.setColor(color).setHasGlowingText(glowing);
        //#endif
    }

    private static void setSign(ServerLevel level, BlockPos pos, BlockState state, SignText front, SignText back) {
        level.setBlock(pos, state, 2);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            //#if MC >= 26.3
            sign.setText(front, SignTextSlot.FRONT);
            if (back != null) {
                sign.setText(back, SignTextSlot.BACK);
            }
            //#else
            sign.setText(front, true);
            if (back != null) {
                sign.setText(back, false);
            }
            //#endif
            level.sendBlockUpdated(pos, state, state, 2);
        }
    }

    private static Block standingBanner(boolean red) {
        //#if MC >= 26.2
        return red ? Blocks.BANNER.red() : Blocks.BANNER.white();
        //#else
        return red ? Blocks.RED_BANNER : Blocks.WHITE_BANNER;
        //#endif
    }

    private static Block wallBanner(boolean red) {
        //#if MC >= 26.2
        return red ? Blocks.WALL_BANNER.red() : Blocks.WALL_BANNER.white();
        //#else
        return red ? Blocks.RED_WALL_BANNER : Blocks.WHITE_WALL_BANNER;
        //#endif
    }

    private static BannerPatternLayers patterns(ServerLevel level, int seed, int count) {
        var lookup = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
        List<ResourceKey<BannerPattern>> keys = List.of(BannerPatterns.STRIPE_TOP, BannerPatterns.CROSS, BannerPatterns.BORDER, BannerPatterns.CREEPER,
                BannerPatterns.SKULL, BannerPatterns.FLOWER, BannerPatterns.GRADIENT, BannerPatterns.BRICKS, BannerPatterns.HALF_HORIZONTAL, BannerPatterns.RHOMBUS_MIDDLE);
        DyeColor[] colors = DyeColor.values();
        BannerPatternLayers.Builder builder = new BannerPatternLayers.Builder();
        for (int i = 0; i < count; i++) {
            builder.add(lookup.getOrThrow(keys.get((seed + i * 3) % keys.size())), colors[(seed * 5 + i * 7) % colors.length]);
        }
        return builder.build();
    }

    private static void setBanner(ServerLevel level, BlockPos pos, BlockState state, BannerPatternLayers layers) {
        level.setBlock(pos, state, 2);
        if (level.getBlockEntity(pos) instanceof BannerBlockEntity banner) {
            //#if MC >= 26.2
            ItemStack stack = new ItemStack(Items.BANNER.white());
            //#else
            ItemStack stack = new ItemStack(Items.WHITE_BANNER);
            //#endif
            stack.set(DataComponents.BANNER_PATTERNS, layers);
            banner.applyComponentsFromItemStack(stack);
            banner.setChanged();
            level.sendBlockUpdated(pos, state, state, 2);
        }
    }

    private void configScreenCheck(ClientGameTestContext context) {
        boolean before = context.computeOnClient(client -> VoltumConfig.headDistanceCulling);
        context.setScreen(() -> new voltum.config.VoltumConfigScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("config-screen");
        context.runOnClient(client -> {
            for (net.minecraft.client.gui.components.events.GuiEventListener child : new ArrayList<>(screen(client).children())) {
                if (child instanceof net.minecraft.client.gui.components.Button button
                        && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents message
                        && message.getArgs().length > 0 && message.getArgs()[0] instanceof net.minecraft.network.chat.Component name
                        && name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key
                        && key.getKey().equals("voltum.config.headDistanceCulling")) {
                    //#if MC >= 1.21.9
                    button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                    //#else
                    button.onPress();
                    //#endif
                    break;
                }
            }
        });
        context.waitTicks(5);
        context.takeScreenshot("config-screen-culling");
        context.clickScreenButton("voltum.config.page.signs");
        context.waitTicks(5);
        context.takeScreenshot("config-screen-signs");
        context.clickScreenButton("voltum.config.page.banners");
        context.waitTicks(5);
        context.takeScreenshot("config-screen-banners");
        context.clickScreenButton("gui.cancel");
        context.waitTicks(5);
        boolean after = context.computeOnClient(client -> VoltumConfig.headDistanceCulling);
        check(before == after && context.computeOnClient(client -> screen(client) == null), "settings screen opens, Cancel keeps the settings");
    }

    private void compareView(ClientGameTestContext context, TestSingleplayerContext world, String name, String command, int wait) {
        compareView(context, world, name, command, wait, shaders);
    }

    private void compareView(ClientGameTestContext context, TestSingleplayerContext world, String name, String command, int wait, boolean twice) {
        world.getServer().runCommand(command);
        setMode(context, Mode.VANILLA);
        context.waitTicks(wait);
        waitForChunks(world);
        Path vanilla = context.takeScreenshot("visual-" + name + "-vanilla");
        double limit = MAX_VISUAL_DIFF;
        if (twice) {
            context.waitTicks(10);
            Path again = context.takeScreenshot("visual-" + name + "-vanilla-again");
            double noise = differingPercent(vanilla, again);
            limit = Math.max(MAX_VISUAL_DIFF, noise * 2 + 0.5);
            log(String.format(Locale.ROOT, "visual %s: %.3f%% pixels differ between two vanilla frames", name, noise));
        }
        setMode(context, Mode.FAST);
        context.waitTicks(wait);
        Path fast = context.takeScreenshot("visual-" + name + "-fast");
        double diff = differingPercent(vanilla, fast);
        if (System.getenv("FH_DIAG") != null) {
            for (Mode mode : new Mode[]{Mode.ATLAS_ONLY, Mode.BAKE_ONLY, Mode.BATCH_ONLY, Mode.MINIMAL}) {
                setMode(context, mode);
                context.waitTicks(wait);
                Path other = context.takeScreenshot("visual-" + name + "-" + mode.name().toLowerCase(Locale.ROOT));
                log(String.format(Locale.ROOT, "visual %s: %s differs from vanilla by %.3f%%, from Voltum by %.3f%%", name, mode.label,
                        differingPercent(vanilla, other), differingPercent(fast, other)));
            }
            setMode(context, Mode.VANILLA);
            context.waitTicks(wait);
            Path last = context.takeScreenshot("visual-" + name + "-vanilla-last");
            log(String.format(Locale.ROOT, "visual %s: vanilla at the end differs from vanilla at the start by %.3f%%, from Voltum by %.3f%%", name,
                    differingPercent(vanilla, last), differingPercent(fast, last)));
            setMode(context, Mode.FAST);
            log(String.format(Locale.ROOT, "visual %s: Voltum differs from vanilla by %.3f%%", name, diff));
            return;
        }
        check(diff < limit, String.format(Locale.ROOT, "visual %s: %.3f%% pixels differ from vanilla (limit %.2f%%)", name, diff, limit));
    }

    private void cullingBench(ClientGameTestContext context, TestSingleplayerContext world) {
        String view = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -5", baseX + 0.5, baseY + 3, wallZ + 44.5);
        world.getServer().runCommand(view);
        context.waitTicks(40);
        waitForChunks(world);
        setMode(context, Mode.CULL);
        context.waitTicks(20);
        context.takeScreenshot("culling-wall-44-blocks");
        int baked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.HEAD));
        log("baked heads with culling at 32 blocks: " + baked);
        Mode[] modes = {Mode.VANILLA, Mode.FAST, Mode.CULL};
        for (int round = 0; round < ROUNDS; round++) {
            for (Mode mode : order(modes, round)) {
                setMode(context, mode);
                measure(context, "wall seen from 44 blocks", mode);
            }
        }
        setMode(context, Mode.FAST);
    }

    private void wallBench(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wallZ - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5));
        context.waitTicks(20);
        waitForChunks(world);

        setMode(context, Mode.VANILLA);
        placeWall(world, 4);
        coldLoad(context, "wall cold load | vanilla", SKINS);
        placeWall(world, 3);
        context.waitTicks(40);
        setMode(context, Mode.FAST);
        placeWall(world, 0);
        coldLoad(context, "wall cold load | Voltum", 0);

        String[] names = {"wall, 1056 heads, all skins differ", "wall, 1056 heads, one skin", "1056 heads at the edge of range"};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST, Mode.NO_CACHE, Mode.NO_BAKE, Mode.NO_OCCLUSION, Mode.CULL}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST}};
        String near = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5);
        String edge = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -5", baseX + 0.5, baseY + 3, wallZ + 58.5);
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                placeWall(world, variant == 2 ? 0 : variant);
                world.getServer().runCommand(variant == 2 ? edge : near);
                context.waitTicks(20);
                waitForChunks(world);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        setMode(context, Mode.FAST);
        context.waitTicks(20);
        int atlas = context.computeOnClient(client -> HeadAtlas.INSTANCE.size());
        check(atlas >= SKINS, "wall skins in the head atlas: " + atlas);
        int baked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.HEAD));
        check(baked >= SKINS, "wall heads baked: " + baked);
        placeWall(world, 0);
        context.waitTicks(20);
        String[][] views = {
                {"wall-near", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 200 -5", baseX + 0.5, baseY + 3, wallZ + 6.5)},
                {"wall-edge-of-range", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -5", baseX + 0.5, baseY + 3, wallZ + 60.5)},
        };
        for (String[] view : views) {
            compareView(context, world, view[0], view[1], 40);
        }
        cullingBench(context, world);
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5));
        placeWall(world, 3);
        context.waitTicks(20);
        measure(context, "same view, no heads", Mode.FAST);
    }

    private static Mode[] order(Mode[] modes, int round) {
        Mode[] out = modes.clone();
        if (round % 2 == 1) {
            for (int i = 0; i < out.length / 2; i++) {
                Mode t = out[i];
                out[i] = out[out.length - 1 - i];
                out[out.length - 1 - i] = t;
            }
        }
        return out;
    }

    private void placeWall(TestSingleplayerContext world, int variant) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            int i = 0;
            for (int row = 0; row < WALL_H; row++) {
                for (int col = 0; col < WALL_W; col++) {
                    BlockPos pos = new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wallZ);
                    BlockState state = switch (variant) {
                        case 0, 1, 4 -> Blocks.PLAYER_WALL_HEAD.defaultBlockState().setValue(WallSkullBlock.FACING, Direction.SOUTH);
                        case 2 -> Blocks.SKELETON_WALL_SKULL.defaultBlockState().setValue(WallSkullBlock.FACING, Direction.SOUTH);
                        default -> Blocks.AIR.defaultBlockState();
                    };
                    if (level.getBlockState(pos) != state) {
                        level.setBlock(pos, state, 2);
                    }
                    if ((variant <= 1 || variant == 4) && level.getBlockEntity(pos) instanceof SkullBlockEntity skull) {
                        setOwner(skull, profiles.get(variant == 0 ? i : variant == 4 ? SKINS + i : 0));
                        level.sendBlockUpdated(pos, state, state, 2);
                    }
                    i++;
                }
            }
        });
    }

    private void coldLoad(ClientGameTestContext context, String name, int first) {
        startFrames(context);
        long start = System.nanoTime();
        log("window " + name + " start " + LocalTime.now().format(TIME));
        double loadedAfter = -1;
        for (int tick = 0; tick < 300; tick++) {
            context.waitTick();
            int missing = context.computeOnClient(client -> {
                int count = 0;
                for (int i = first; i < first + SKINS; i++) {
                    //#if MC >= 1.21.9
                    if (client.getSkinManager().get(profiles.get(i).partialProfile()).getNow(null) == null) {
                    //#elif MC >= 1.21.6
                    if (client.getSkinManager().getInsecureSkin(profiles.get(i).gameProfile(), null) == null) {
                    //#else
                    if (client.getSkinManager().getInsecureSkin(profiles.get(i).gameProfile()) == null) {
                    //#endif
                        count++;
                    }
                }
                return count;
            });
            if (missing == 0 && loadedAfter < 0) {
                loadedAfter = (System.nanoTime() - start) / 1e9;
            }
            if (loadedAfter >= 0 && tick >= 40) {
                break;
            }
        }
        long[] times = stopFrames(context);
        log("window " + name + " end " + LocalTime.now().format(TIME));
        double[] ms = frameTimes(times);
        double max = 0;
        int slow = 0;
        for (double m : ms) {
            max = Math.max(max, m);
            if (m > 50) {
                slow++;
            }
        }
        String line = String.format(Locale.ROOT, "%-52s all skins shown after %.2f s, longest frame %.1f ms, %d frames over 50 ms", name, loadedAfter, max, slow);
        log(line);
        results.add(line);
    }

    private void occlusionBench(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wallZ - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        spawnEntities(world);
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 5", baseX + 0.5, baseY + 3, wallZ - 13.5));
        context.waitTicks(40);
        waitForChunks(world);
        String[] names = {"1056 wall heads behind a stone wall", "128 armor stands and 400 displays with heads behind a stone wall", "1056 wall heads in view"};
        Mode[] modes = {Mode.VANILLA, Mode.FAST, Mode.NO_OCCLUSION, Mode.HIDDEN};
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                int v = variant;
                placeWall(world, v == 1 ? 3 : 0);
                world.getServer().runCommand(v == 2 ? String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5)
                        : String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 5", baseX + 0.5, baseY + 3, wallZ - 13.5));
                world.getServer().runOnServer(server -> {
                    for (int i = 0; i < stands.size(); i++) {
                        stands.get(i).setItemSlot(EquipmentSlot.HEAD, v == 1 ? head(profiles.get(i)) : ItemStack.EMPTY);
                    }
                    for (int i = 0; i < displays.size(); i++) {
                        displays.get(i).getSlot(0).set(v == 1 ? head(profiles.get(200 + i)) : ItemStack.EMPTY);
                    }
                });
                context.waitTicks(20);
                waitForChunks(world);
                for (Mode mode : order(modes, round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        setMode(context, Mode.FAST);
    }

    private void spawnEntities(TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = 0; row < STAND_ROWS; row++) {
                for (int col = 0; col < STAND_COLS; col++) {
                    //#if MC >= 26.2
                    ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
                    //#else
                    ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, level);
                    //#endif
                    stand.setNoGravity(true);
                    //#if MC >= 1.21.5
                    stand.snapTo(baseX - STAND_COLS * 0.75 + col * 1.5 + 0.5, baseY, wallZ + 3 + row * 2 + 0.5, 0.0F, 0.0F);
                    //#else
                    stand.moveTo(baseX - STAND_COLS * 0.75 + col * 1.5 + 0.5, baseY, wallZ + 3 + row * 2 + 0.5, 0.0F, 0.0F);
                    //#endif
                    level.addFreshEntity(stand);
                    stands.add(stand);
                }
            }
            for (int row = 0; row < DISPLAYS; row++) {
                for (int col = 0; col < DISPLAYS; col++) {
                    //#if MC >= 26.2
                    Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
                    //#else
                    Display.ItemDisplay display = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
                    //#endif
                    display.setPos(baseX - DISPLAYS / 2.0 + col + 0.5, baseY + 1 + row, wallZ + 0.5);
                    level.addFreshEntity(display);
                    displays.add(display);
                }
            }
        });
    }

    private void entityBench(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -10", baseX + 0.5, baseY, baseZ + 0.5));
        spawnEntities(world);
        String[] names = {
                "128 armor stands with heads",
                "128 invisible armor stands with heads",
                "400 item displays, all skins differ",
                "invisible stands and empty displays"
        };
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST, Mode.NO_BATCH}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST, Mode.NO_CACHE, Mode.NO_OCCLUSION}, {Mode.FAST}};
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                int v = variant;
                world.getServer().runOnServer(server -> {
                    for (int i = 0; i < stands.size(); i++) {
                        ArmorStand stand = stands.get(i);
                        stand.setInvisible(v >= 1);
                        stand.setItemSlot(EquipmentSlot.HEAD, v <= 1 ? head(profiles.get(i)) : ItemStack.EMPTY);
                    }
                    for (int i = 0; i < displays.size(); i++) {
                        displays.get(i).getSlot(0).set(v == 2 ? head(profiles.get(200 + i)) : ItemStack.EMPTY);
                    }
                });
                context.waitTicks(20);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
    }

    static boolean enableShaderPack(ClientGameTestContext context, Path pack) {
        boolean[] ok = new boolean[1];
        context.runOnClient(client -> {
            try {
                Path folder = client.gameDirectory.toPath().resolve("shaderpacks");
                Files.createDirectories(folder);
                Path target = folder.resolve(pack.getFileName().toString());
                if (!Files.exists(target)) {
                    Files.copy(pack, target);
                }
                Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
                Object config = iris.getMethod("getIrisConfig").invoke(null);
                config.getClass().getMethod("setShaderPackName", String.class).invoke(config, target.getFileName().toString());
                config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, true);
                config.getClass().getMethod("save").invoke(config);
                iris.getMethod("reload").invoke(null);
                ok[0] = (boolean) iris.getMethod("isPackInUseQuick").invoke(null);
            } catch (ReflectiveOperationException | IOException e) {
                LOGGER.warn("Could not enable the shader pack", e);
            }
        });
        context.waitTicks(40);
        return ok[0];
    }

    private static void setOwner(SkullBlockEntity skull, ResolvableProfile profile) {
        //#if MC >= 1.21.9
        skull.applyComponentsFromItemStack(head(profile));
        skull.setChanged();
        //#else
        skull.setOwner(profile);
        //#endif
    }

    private static ItemStack head(ResolvableProfile profile) {
        ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
        stack.set(DataComponents.PROFILE, profile);
        return stack;
    }

    private static void setMode(ClientGameTestContext context, Mode mode) {
        context.runOnClient(client -> {
            boolean single = mode == Mode.MINIMAL || mode == Mode.CACHE_ONLY || mode == Mode.ATLAS_ONLY || mode == Mode.BAKE_ONLY || mode == Mode.BATCH_ONLY;
            VoltumConfig.headsEnabled = mode != Mode.VANILLA;
            VoltumConfig.headSkinCache = single ? mode == Mode.CACHE_ONLY : mode != Mode.NO_CACHE;
            VoltumConfig.headBatching = single ? mode == Mode.BATCH_ONLY : mode != Mode.NO_BATCH;
            VoltumConfig.headBake = single ? mode == Mode.BAKE_ONLY : mode != Mode.NO_BAKE;
            VoltumConfig.headAtlas = single ? mode == Mode.ATLAS_ONLY : mode != Mode.NO_ATLAS;
            VoltumConfig.headOcclusion = !single && mode != Mode.NO_OCCLUSION;
            VoltumConfig.headDistanceCulling = mode == Mode.CULL || mode == Mode.HIDDEN;
            VoltumConfig.headDistance = mode == Mode.HIDDEN ? 8 : 32;
            VoltumConfig.signsEnabled = mode != Mode.VANILLA;
            VoltumConfig.bannersEnabled = mode != Mode.VANILLA;
            VoltumConfig.signBake = single ? mode == Mode.BAKE_ONLY : mode != Mode.NO_BAKE;
            VoltumConfig.bannerBake = VoltumConfig.signBake;
            VoltumConfig.bannerWave = mode != Mode.NO_WAVE;
            VoltumConfig.signOcclusion = VoltumConfig.headOcclusion;
            VoltumConfig.bannerOcclusion = VoltumConfig.headOcclusion;
            VoltumConfig.signDistanceCulling = VoltumConfig.headDistanceCulling;
            VoltumConfig.bannerDistanceCulling = VoltumConfig.headDistanceCulling;
            VoltumConfig.signDistance = VoltumConfig.headDistance;
            VoltumConfig.bannerDistance = VoltumConfig.headDistance;
            VoltumConfig.entitiesEnabled = mode != Mode.VANILLA;
            VoltumConfig.entityBatching = mode != Mode.NO_BATCH;
            VoltumConfig.standBake = single ? mode == Mode.BAKE_ONLY : mode != Mode.NO_BAKE;
            BakedEntities.INSTANCE.clear();
            BakedBlocks.gpu(mode != Mode.CPU_BAKE && System.getenv("FH_CPU_BAKE") == null);
            BakedBlocks.INSTANCE.clear();
            HeadAtlas.INSTANCE.onConfigChanged();
        });
        context.waitTicks(5);
    }

    private void measure(ClientGameTestContext context, String scene, Mode mode) {
        String name = scene + " | " + mode.label;
        context.waitTicks(80);
        if (!samples.containsKey(name)) {
            context.takeScreenshot("bench-" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-"));
        }
        String jfrScene = System.getenv("FH_JFR_SCENE");
        jdk.jfr.Recording jfr = null;
        if (jfrScene != null && name.equals(jfrScene)) {
            try {
                jfr = new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
                jfr.start();
            } catch (IOException | java.text.ParseException e) {
                LOGGER.warn("JFR start failed", e);
            }
        }
        startFrames(context);
        log("window " + name + " start " + LocalTime.now().format(TIME));
        context.waitTicks(100);
        long[] times = stopFrames(context);
        if (jfr != null) {
            try {
                jfr.stop();
                jfr.dump(Path.of(System.getenv("FH_JFR_OUT")));
                log("JFR of " + name + " written");
            } catch (IOException e) {
                LOGGER.warn("JFR dump failed", e);
            }
            jfr.close();
        }
        log("window " + name + " end " + LocalTime.now().format(TIME));
        double[] ms = frameTimes(times);
        double seconds = (times[times.length - 1] - times[0]) / 1e9;
        double fps = (times.length - 1) / seconds;
        double[] sorted = ms.clone();
        Arrays.sort(sorted);
        double median = sorted[sorted.length / 2];
        double p99 = sorted[Math.min(sorted.length - 1, (int) (sorted.length * 0.99))];
        long[] worldSorted = lastWorldTimes.clone();
        Arrays.sort(worldSorted);
        double worldMs = worldSorted[worldSorted.length / 2] / 1e6;
        double mspt = context.computeOnClient(client -> client.getSingleplayerServer() == null ? 0 : client.getSingleplayerServer().getAverageTickTimeNanos() / 1e6);
        samples.computeIfAbsent(name, k -> new ArrayList<>()).add(new double[]{fps, median, p99, worldMs, mspt});
        log(name + ": baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
        log(String.format(Locale.ROOT, "%-72s %7.1f FPS  median %6.2f ms  p99 %6.2f ms  world %6.2f ms  server %5.1f mspt", name, fps, median, p99, worldMs, mspt));
    }

    private void summary() {
        results.add("median of " + ROUNDS + " rounds:");
        for (Map.Entry<String, List<double[]>> entry : samples.entrySet()) {
            List<double[]> list = entry.getValue();
            results.add(String.format(Locale.ROOT, "%-72s %7.1f FPS  median %6.2f ms  p99 %6.2f ms  world %6.2f ms  server %5.1f mspt",
                    entry.getKey(), median(list, 0), median(list, 1), median(list, 2), median(list, 3), median(list, 4)));
        }
    }

    private static double median(List<double[]> list, int index) {
        double[] values = list.stream().mapToDouble(v -> v[index]).sorted().toArray();
        return values.length % 2 == 1 ? values[values.length / 2] : (values[values.length / 2 - 1] + values[values.length / 2]) / 2;
    }

    private static void startFrames(ClientGameTestContext context) {
        context.runOnClient(client -> {
            frameCount = 0;
            recording = true;
        });
    }

    private static long[] stopFrames(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            recording = false;
            lastWorldTimes = Arrays.copyOf(worldTimes, frameCount);
            return Arrays.copyOf(frames, frameCount);
        });
    }

    private static double[] frameTimes(long[] times) {
        double[] ms = new double[Math.max(0, times.length - 1)];
        for (int i = 1; i < times.length; i++) {
            ms[i - 1] = (times[i] - times[i - 1]) / 1e6;
        }
        return ms;
    }

    private void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
        log("OK " + message);
        results.add("OK " + message);
    }

    private static double differingPercent(Path a, Path b) {
        try {
            BufferedImage imageA = ImageIO.read(a.toFile());
            BufferedImage imageB = ImageIO.read(b.toFile());
            int differing = 0;
            for (int x = 0; x < imageA.getWidth(); x++) {
                for (int y = 0; y < imageA.getHeight(); y++) {
                    int pa = imageA.getRGB(x, y);
                    int pb = imageB.getRGB(x, y);
                    int diff = Math.max(Math.abs(((pa >> 16) & 0xFF) - ((pb >> 16) & 0xFF)),
                            Math.max(Math.abs(((pa >> 8) & 0xFF) - ((pb >> 8) & 0xFF)), Math.abs((pa & 0xFF) - (pb & 0xFF))));
                    if (diff > 16) {
                        differing++;
                    }
                }
            }
            return differing * 100.0 / (imageA.getWidth() * imageA.getHeight());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void dumpJfr() {
        String path = System.getenv("FH_JFR");
        if (path == null) {
            return;
        }
        for (jdk.jfr.Recording recording : jdk.jfr.FlightRecorder.getFlightRecorder().getRecordings()) {
            try {
                recording.dump(Path.of(path));
                log("JFR written to " + path);
            } catch (IOException e) {
                LOGGER.warn("JFR dump failed", e);
            }
        }
    }

    private void logResults() {
        String mc = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
        LOGGER.info("[FH] ===== RESULTS {} =====", mc);
        for (String line : results) {
            LOGGER.info("[FH] {}", line);
        }
    }

    private static net.minecraft.client.gui.screens.Screen screen(net.minecraft.client.Minecraft client) {
        //#if MC >= 26.2
        return client.gui.screen();
        //#else
        return client.screen;
        //#endif
    }

    private static void log(String line) {
        LOGGER.info("[FH] {}", line);
    }

    private static void waitForChunks(TestSingleplayerContext world) {
        try {
            //#if MC >= 26.2
            world.getConnection().waitForChunksRender(1200);
            //#elif MC >= 26.1
            world.getClientLevel().waitForChunksRender(1200);
            //#else
            world.getClientWorld().waitForChunksRender(1200);
            //#endif
        } catch (AssertionError e) {
            log("chunks still not rendered after 1200 ticks");
        }
    }
}
