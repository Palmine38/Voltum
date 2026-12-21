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
//#if MC >= 26.3
import net.minecraft.world.entity.decoration.Cushion;
//#endif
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
import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    private static volatile double[] particleBox;
    private static int walkTicks;
    private static int rebakeEvery;
    private static int rebakeTicks;
    private static volatile BlockPos rebakePos;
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
            double[] box = particleBox;
            if (box != null && client.level != null) {
                java.util.Random random = new java.util.Random(client.level.getGameTime());
                for (int i = 0; i < 400; i++) {
                    client.level.addParticle(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, box[0] + random.nextDouble() * (box[3] - box[0]),
                            box[1] + random.nextDouble() * (box[4] - box[1]), box[2] + random.nextDouble() * (box[5] - box[2]), 0.0, 0.0, 0.0);
                }
            }
            if (rebakeEvery > 0 && ++rebakeTicks % rebakeEvery == 0) {
                BlockPos pos = rebakePos;
                net.minecraft.world.level.block.entity.BlockEntity blockEntity = pos == null || client.level == null ? null : client.level.getBlockEntity(pos);
                if (blockEntity != null) {
                    BakedBlocks.INSTANCE.rebake(blockEntity);
                } else {
                    BakedBlocks.INSTANCE.clear();
                    BakedEntities.INSTANCE.clear();
                }
            }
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
            if (System.getenv("FH_CHANGE_ONLY") != null) {
                placeSignScene(context, world);
                changeChecks(context, world);
                summary();
            } else if (System.getenv("FH_RELOAD_ONLY") != null) {
                placeSignScene(context, world);
                reloadChecks(context, world);
                inventoryChecks(context, world);
                summary();
            } else if (System.getenv("FH_BREAK_ONLY") != null) {
                breakChecks(context, world);
            } else if (System.getenv("FH_NEW_ONLY") != null) {
                if (System.getenv("FH_SODIUM_ONLY") == null) {
                    particleChecks(context, world);
                }
                sodiumChecks(context, world);
                summary();
            } else if (System.getenv("FH_OCCLUSION_WALK") != null) {
                occlusionWalk(context, world);
                summary();
            } else if (System.getenv("FH_OCCLUSION_ONLY") != null) {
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
            } else if (System.getenv("FH_CUSHIONS_BENCH") != null) {
                //#if MC >= 26.3
                if (System.getenv("FH_BENCH_ONLY") == null) {
                    cushionVisualChecks(context, world);
                }
                if (System.getenv("FH_VISUAL_ONLY") == null) {
                    cushionsBench(context, world);
                    summary();
                }
                //#endif
            } else if (System.getenv("FH_DISPLAYS_BENCH") != null) {
                if (System.getenv("FH_BENCH_ONLY") == null) {
                    displayVisualChecks(context, world);
                }
                if (System.getenv("FH_VISUAL_ONLY") == null) {
                    displaysBench(context, world);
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
                //#if MC >= 26.3
                cushionVisualChecks(context, world);
                //#endif
                displayVisualChecks(context, world);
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
        //#if MC >= 1.21.11
        world.getServer().runCommand("gamerule advance_time false");
        world.getServer().runCommand("gamerule spawn_mobs false");
        world.getServer().runCommand("gamerule random_tick_speed 0");
        //#else
        world.getServer().runCommand("gamerule doDaylightCycle false");
        world.getServer().runCommand("gamerule doMobSpawning false");
        world.getServer().runCommand("gamerule randomTickSpeed 0");
        //#endif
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
        placeSignScene(context, world);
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
        reloadChecks(context, world);
        inventoryChecks(context, world);
        bannerStepChecks(context, world);
        changeChecks(context, world);
    }

    private void changeChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX - 60;
        int oz = baseZ;
        String front = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", ox + 0.5, baseY + 2, oz + 10.5);
        world.getServer().runCommand("tick unfreeze");
        world.getServer().runCommand(front);
        setMode(context, Mode.FAST);
        int signs = 0;
        for (int i = 0; i < 20 && signs < 24; i++) {
            context.waitTicks(10);
            signs = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        }
        context.waitTicks(60);
        int baked = signs;
        BlockPos leverPos = new BlockPos(ox - 6, baseY + 2, oz);
        BlockState lever = Blocks.LEVER.defaultBlockState().setValue(net.minecraft.world.level.block.LeverBlock.FACE,
                net.minecraft.world.level.block.state.properties.AttachFace.WALL).setValue(net.minecraft.world.level.block.LeverBlock.FACING, Direction.SOUTH);
        int rebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN) + BakedBlocks.INSTANCE.rebuilds(Kind.BANNER));
        int generation = context.computeOnClient(client -> voltum.render.Occlusion.generation());
        for (int i = 0; i < 12; i++) {
            boolean powered = i % 2 == 1;
            world.getServer().runOnServer(server -> server.overworld().setBlock(leverPos, lever.setValue(net.minecraft.world.level.block.LeverBlock.POWERED, powered), 2));
            context.waitTicks(3);
        }
        context.waitTicks(10);
        int afterLever = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN) + BakedBlocks.INSTANCE.rebuilds(Kind.BANNER));
        int stillBaked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        int leverGenerations = context.computeOnClient(client -> voltum.render.Occlusion.generation()) - generation;
        check(afterLever == rebuilds && stillBaked == baked, "signs stay baked while a lever next to them flips 12 times: " + (afterLever - rebuilds) + " sections rebuilt, "
                + stillBaked + " of " + baked + " baked");
        check(leverGenerations == 0, "block changes that keep the same solidity keep the occlusion cache: " + leverGenerations + " resets");
        BlockPos lampPos = new BlockPos(ox - 4, baseY + 2, oz);
        int beforeLamp = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
        world.getServer().runOnServer(server -> server.overworld().setBlock(lampPos, Blocks.GLOWSTONE.defaultBlockState(), 2));
        context.waitTicks(30);
        int lampRebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN)) - beforeLamp;
        int lampGenerations = context.computeOnClient(client -> voltum.render.Occlusion.generation()) - generation - leverGenerations;
        int litBaked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        log("signs baked 30 ticks after the glowstone: " + litBaked);
        for (int i = 0; i < 20 && litBaked < baked; i++) {
            context.waitTicks(10);
            litBaked = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        }
        check(lampRebuilds > 0 && lampGenerations > 0 && litBaked >= baked, "a glowstone next to baked signs rebakes them and resets the occlusion cache: " + lampRebuilds
                + " sections rebuilt, " + lampGenerations + " resets, " + litBaked + " baked");
        world.getServer().runCommand("tick freeze");
        compareView(context, world, "signs-lit", front, 30, true);
        world.getServer().runCommand("tick unfreeze");
        world.getServer().runOnServer(server -> {
            server.overworld().setBlock(lampPos, Blocks.AIR.defaultBlockState(), 2);
            server.overworld().setBlock(leverPos, Blocks.AIR.defaultBlockState(), 2);
        });
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 5", ox + 0.5, baseY + 2, oz + 35.5));
        setMode(context, Mode.FAST);
        context.waitTicks(60);
        waitForChunks(world);
        context.waitTicks(20);
        int[] counts = context.computeOnClient(client -> {
            VoltumConfig.signDistanceCulling = true;
            VoltumConfig.signDistance = 32;
            VoltumConfig.bannerDistanceCulling = true;
            VoltumConfig.bannerDistance = 32;
            int far = 0;
            int culled = 0;
            for (int cx = (ox - 8) >> 4; cx <= (ox + 8) >> 4; cx++) {
                for (int cz = (oz - 2) >> 4; cz <= (oz + 8) >> 4; cz++) {
                    for (net.minecraft.world.level.block.entity.BlockEntity blockEntity : client.level.getChunk(cx, cz).getBlockEntities().values()) {
                        if (!BakedBlocks.INSTANCE.isBaked(blockEntity)) {
                            continue;
                        }
                        if (blockEntity.getBlockPos().distToCenterSqr(client.player.getEyePosition()) >= 34.0 * 34.0) {
                            far++;
                        }
                        if (voltum.render.BlockCulling.cull(blockEntity)) {
                            culled++;
                        }
                    }
                }
            }
            return new int[] {far, culled};
        });
        context.waitTicks(10);
        int draws = context.computeOnClient(client -> BakedBlocks.gpuDraws());
        context.runOnClient(client -> {
            VoltumConfig.signDistanceCulling = false;
            VoltumConfig.bannerDistanceCulling = false;
        });
        check(counts[0] > 0 && counts[1] == 0, "baked blocks past the hide distance are left to their section: " + counts[0] + " far ones baked, " + counts[1]
                + " cancelled one by one, " + draws + " parts drawn from the GPU");
        world.getServer().runCommand(front);
        context.waitTicks(20);
    }

    private void reloadChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX - 60;
        int oz = baseZ;
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 180 10", ox - 0.5, baseY + 2.0, oz + 6.5));
        setMode(context, Mode.VANILLA);
        context.waitTicks(30);
        waitForChunks(world);
        Path vanilla = context.takeScreenshot("visual-reload-vanilla");
        setMode(context, Mode.FAST);
        int signs = 0;
        for (int i = 0; i < 20 && signs < 24; i++) {
            context.waitTicks(10);
            signs = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        }
        Path before = context.takeScreenshot("visual-reload-fast-before");
        double beforeDiff = differingPercent(vanilla, before);
        int rebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
        java.util.concurrent.CompletableFuture<?>[] reload = new java.util.concurrent.CompletableFuture<?>[1];
        context.runOnClient(client -> reload[0] = client.reloadResourcePacks());
        context.waitFor(client -> reload[0].isDone(), 1200);
        context.waitTicks(60);
        Path after = context.takeScreenshot("visual-reload-fast-after");
        double afterDiff = differingPercent(vanilla, after);
        int rebuildsAfter = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
        log(String.format(Locale.ROOT, "visual reload: %d signs baked, %.3f%% differ before the reload, %.3f%% after, %d sign sections rebuilt", signs, beforeDiff,
                afterDiff, rebuildsAfter - rebuilds));
        check(afterDiff < Math.max(MAX_VISUAL_DIFF, beforeDiff * 2 + 0.5), String.format(Locale.ROOT,
                "visual signs and banners after a resource reload: %.3f%% pixels differ from vanilla (%.3f%% before)", afterDiff, beforeDiff));
    }

    private void inventoryChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX - 60;
        int oz = baseZ;
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", ox + 0.5, baseY + 2, oz + 10.5));
        setMode(context, Mode.VANILLA);
        context.waitTicks(30);
        waitForChunks(world);
        Path vanilla = context.takeScreenshot("visual-inventory-vanilla");
        setMode(context, Mode.FAST);
        context.waitTicks(60);
        Path before = context.takeScreenshot("visual-inventory-fast-before");
        double beforeDiff = differingPercent(vanilla, before);
        for (boolean inventory : new boolean[] {false, true}) {
            int rebuilds = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN));
            context.runOnClient(client -> client.player.setYRot(0.0F));
            context.waitTicks(20);
            if (inventory) {
                world.getServer().runCommand("gamemode creative @a");
                context.runOnClient(client -> showHud(client, true));
                context.waitTicks(20);
                context.getInput().pressKey(options -> options.keyInventory);
                context.waitTicks(40);
                context.takeScreenshot("visual-inventory-open");
                context.setScreen(() -> null);
                context.runOnClient(client -> showHud(client, false));
                context.waitTicks(20);
            }
            context.runOnClient(client -> client.player.setYRot(180.0F));
            context.waitTicks(20);
            String name = inventory ? "inventory" : "turn";
            Path after = context.takeScreenshot("visual-inventory-" + name + "-fast-after");
            double diff = differingPercent(vanilla, after);
            int rebuilt = context.computeOnClient(client -> BakedBlocks.INSTANCE.rebuilds(Kind.SIGN)) - rebuilds;
            log(String.format(Locale.ROOT, "visual %s: %.3f%% differ (%.3f%% before), %d sign sections rebuilt", name, diff, beforeDiff, rebuilt));
            check(diff < Math.max(MAX_VISUAL_DIFF, beforeDiff * 2 + 0.5), String.format(Locale.ROOT,
                    "visual signs after turning around%s: %.3f%% pixels differ from vanilla (%.3f%% before)", inventory ? " with the inventory open" : "", diff, beforeDiff));
        }
        BlockPos sign = new BlockPos(ox - 6, baseY + 1, oz);
        String dump = context.computeOnClient(client -> BakedBlocks.INSTANCE.describe(client.level.getBlockEntity(sign)));
        LOGGER.info("[Voltum debug] {}", dump);
        check(dump.contains("section baked true") && dump.contains("front text: Voltum"), "diagnostic dump of a baked sign: " + dump.lines().filter(line -> line.startsWith("section")).findFirst().orElse(dump));
    }

    private static void showHud(net.minecraft.client.Minecraft client, boolean visible) {
        //#if MC >= 26.2
        if (client.gui.hud.isHidden() == visible) {
            client.gui.hud.toggle();
        }
        //#else
        client.options.hideGui = !visible;
        //#endif
    }

    private void placeSignScene(ClientGameTestContext context, TestSingleplayerContext world) {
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
    }

    private void bannerStepChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX - 60;
        int oz = baseZ;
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
        if (System.getenv("FH_EVENTS") != null) {
            modes = new Mode[][] {{Mode.FAST}, {Mode.FAST}, {Mode.FAST}, {Mode.FAST}};
        }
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
                for (boolean walking : System.getenv("FH_REBAKE_ONLY") != null ? new boolean[0] : new boolean[] {false, true}) {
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
                if (System.getenv("FH_EVENTS") != null && variant < 3) {
                    BlockPos one = new BlockPos(baseX, baseY + 11, variant == 2 ? wallZ : wall);
                    for (BlockPos target : new BlockPos[] {one, null}) {
                        for (Mode mode : order(modes[variant], round)) {
                            setMode(context, mode);
                            context.runOnClient(client -> {
                                rebakePos = target;
                                rebakeTicks = 0;
                                rebakeEvery = 50;
                            });
                            measure(context, names[variant] + (target == null ? ", all rebaked every 2.5 s" : ", one section rebaked every 2.5 s"), mode);
                            context.runOnClient(client -> rebakeEvery = 0);
                        }
                    }
                }
            }
        }
        placeBlockWall(world, wall, 2);
        placeWall(world, 3);
    }

    private static final String[] STAND_SCENES = {"512 armor stands with armor and sword", "512 bare armor stands", "512 holograms",
            "512 armor stands with enchanted items"};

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
                boolean armor = variant == 0 || variant == 3;
                ItemStack helmet = armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_HELMET : Items.IRON_HELMET) : ItemStack.EMPTY;
                ItemStack hand = armor ? new ItemStack(i % 2 == 0 ? Items.IRON_SWORD : Items.SHIELD) : ItemStack.EMPTY;
                if (variant == 3) {
                    hand = new ItemStack(i % 4 == 0 ? Items.IRON_SWORD : i % 4 == 1 ? Items.SEA_LANTERN : i % 4 == 2 ? Items.CLOCK : Items.SHIELD);
                    if (i % 4 == 0) {
                        hand.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                        helmet.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                    }
                }
                stand.setItemSlot(EquipmentSlot.HEAD, helmet);
                stand.setItemSlot(EquipmentSlot.CHEST, armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_CHESTPLATE : Items.IRON_CHESTPLATE) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.LEGS, armor ? new ItemStack(i % 2 == 0 ? Items.DIAMOND_LEGGINGS : Items.IRON_LEGGINGS) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.FEET, armor ? new ItemStack(i % 3 == 0 ? Items.GOLDEN_BOOTS : Items.IRON_BOOTS) : ItemStack.EMPTY);
                stand.setItemSlot(EquipmentSlot.MAINHAND, hand);
                stand.setInvisible(variant == 2);
                stand.setCustomName(variant == 2 ? Component.literal("Hologram line " + i) : null);
                stand.setCustomNameVisible(variant == 2);
            }
        });
        context.waitTicks(20);
    }

    private int bakedStands(ClientGameTestContext context, List<ArmorStand> crowd) {
        int[] ids = crowd.stream().mapToInt(ArmorStand::getId).toArray();
        return context.computeOnClient(client -> {
            int baked = 0;
            for (int id : ids) {
                net.minecraft.world.entity.Entity entity = client.level.getEntity(id);
                if (entity != null && BakedEntities.INSTANCE.isBaked(entity)) {
                    baked++;
                }
            }
            return baked;
        });
    }

    private String crowdView() {
        return String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 -12", baseX + 0.5, baseY, baseZ + 26.5);
    }

    private void standVisualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        List<ArmorStand> crowd = spawnCrowd(world);
        for (int variant = 0; variant < STAND_SCENES.length; variant++) {
            if (variant == 3) {
                world.getServer().runCommand("execute as @e[type=minecraft:armor_stand] run data merge entity @s {ShowArms:1b}");
                context.runOnClient(client -> client.options.glintSpeed().set(0.0));
            }
            dressCrowd(context, world, crowd, variant);
            String name = "stands-" + variant;
            compareView(context, world, name, crowdView(), 40, true);
            int baked = bakedStands(context, crowd);
            check(variant == 2 ? baked < 512 : variant == 3 ? baked == 384 : baked >= 512, "stands baked in scene " + variant + ": " + baked);
            if (variant == 3) {
                int rebuilds = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
                context.waitTicks(260);
                int later = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
                int kept = bakedStands(context, crowd);
                check(later == rebuilds && kept == 384, "stands holding a clock stay out without rebuilding the others: " + (later - rebuilds) + " sections rebuilt in 13 s, "
                        + kept + " baked");
            }
            log("stands scene " + variant + ": baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
            //#if MC < 26.2
            log("stands scene " + variant + ": " + context.computeOnClient(client -> client.levelRenderer.getEntityStatistics()));
            //#endif
            compareView(context, world, name + "-side", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 120 25", baseX + 20.5, baseY + 6, baseZ + 20.5), 40, true);
        }
        context.runOnClient(client -> client.options.glintSpeed().set(0.5));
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

    //#if MC >= 26.3
    private static final int CUSHION_COLS = 32;
    private static final int CUSHION_ROWS = 32;
    private static final String[] CUSHION_SCENES = {"1024 cushions", "1024 cushions, 256 armor stands sitting", "1024 named cushions"};

    private final List<net.minecraft.world.entity.Entity> cushionScene = new ArrayList<>();

    private void spawnCushions(ClientGameTestContext context, TestSingleplayerContext world, int variant) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            cushionScene.forEach(net.minecraft.world.entity.Entity::discard);
            cushionScene.clear();
            DyeColor[] colors = DyeColor.values();
            for (int row = 0; row < CUSHION_ROWS; row++) {
                for (int col = 0; col < CUSHION_COLS; col++) {
                    int i = row * CUSHION_COLS + col;
                    int x = baseX - CUSHION_COLS / 2 + col;
                    int z = baseZ + 6 + row;
                    boolean slab = row % 4 == 3;
                    level.setBlock(new BlockPos(x, baseY, z), slab ? Blocks.OAK_SLAB.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                    Cushion cushion = new Cushion(EntityTypes.CUSHION, level);
                    double y = baseY + (slab ? 0.5 : 0.0);
                    cushion.snapTo(x + 0.5, y, z + 0.5, (i * 7 % 4) * 90.0F, 0.0F);
                    cushion.setPos(x + 0.5, y, z + 0.5);
                    cushion.setColor(colors[(i + row) % colors.length]);
                    if (variant == 2) {
                        cushion.setCustomName(Component.literal("Cushion " + i));
                    }
                    level.addFreshEntity(cushion);
                    cushionScene.add(cushion);
                    if (variant == 1 && i % 4 == 0) {
                        ArmorStand stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
                        stand.snapTo(x + 0.5, y + 0.25, z + 0.5, cushion.getYRot(), 0.0F);
                        stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                        level.addFreshEntity(stand);
                        stand.startRiding(cushion, true, false);
                        cushionScene.add(stand);
                    }
                }
            }
        });
        context.waitTicks(20);
    }

    private void clearCushions(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            cushionScene.forEach(net.minecraft.world.entity.Entity::discard);
            cushionScene.clear();
            ServerLevel level = server.overworld();
            for (int row = 0; row < CUSHION_ROWS; row++) {
                for (int col = 0; col < CUSHION_COLS; col++) {
                    level.setBlock(new BlockPos(baseX - CUSHION_COLS / 2 + col, baseY, baseZ + 6 + row), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        });
        cushionWall(world, false);
        context.waitTicks(5);
    }

    private void cushionWall(TestSingleplayerContext world, boolean on) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = 0; y < 8; y++) {
                    level.setBlock(new BlockPos(baseX + x, baseY + y, baseZ + 6 + CUSHION_ROWS + 3), on ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        });
    }

    private String cushionView() {
        return String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 40", baseX + 0.5, baseY + 14, baseZ + 6 + CUSHION_ROWS + 6.5);
    }

    private int bakedCushions(ClientGameTestContext context) {
        return context.computeOnClient(client -> BakedEntities.INSTANCE.bakedCount(Cushion.class));
    }

    private void cushionVisualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        fly(context, world);
        int total = CUSHION_ROWS * CUSHION_COLS;
        for (int variant = 0; variant < CUSHION_SCENES.length; variant++) {
            spawnCushions(context, world, variant);
            String name = "cushions-" + variant;
            compareView(context, world, name, cushionView(), 40, true);
            int baked = bakedCushions(context);
            check(baked >= total, "cushions baked in scene " + variant + ": " + baked + "/" + total);
            log("cushions scene " + variant + ": baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
            compareView(context, world, name + "-side", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 120 30", baseX + 22.5, baseY + 8, baseZ + 30.5), 40, true);
            if (variant == 0) {
                compareView(context, world, name + "-edge-of-range", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 5", baseX + 0.5, baseY + 3,
                        baseZ + 6 + CUSHION_ROWS + 26.5), 40, true);
                int edgeBaked = bakedCushions(context);
                check(edgeBaked >= total, "cushions stay baked at the edge of range: " + edgeBaked);
                compareView(context, world, name + "-close", String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 20 35", baseX + 0.5, baseY + 1.2, baseZ + 3.5), 40, true);
                cushionWall(world, true);
                context.waitTicks(60);
                compareView(context, world, name + "-behind-wall", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", baseX + 0.5, baseY + 2,
                        baseZ + 6 + CUSHION_ROWS + 6.5), 40, true);
                int occluded = 0;
                for (int i = 0; i < 40 && occluded == 0; i++) {
                    context.waitTicks(5);
                    occluded = context.computeOnClient(client -> BakedEntities.INSTANCE.occludedSections());
                }
                log("behind the wall: sections total/seen/in view/drawn " + context.computeOnClient(client -> Arrays.toString(BakedEntities.INSTANCE.drawStats()))
                        + ", occlusion active " + context.computeOnClient(client -> voltum.render.Occlusion.active()));
                check(occluded > 0, "cushion sections hidden behind the wall: " + occluded);
                cushionWall(world, false);
            }
            if (variant == 1) {
                int[] stands = context.computeOnClient(client -> {
                    int[] count = new int[2];
                    for (net.minecraft.world.entity.Entity entity : client.level.entitiesForRendering()) {
                        if (entity instanceof ArmorStand && entity.isPassenger()) {
                            count[0]++;
                            if (BakedEntities.INSTANCE.isBaked(entity)) {
                                count[1]++;
                            }
                        }
                    }
                    return count;
                });
                check(stands[0] > 0 && stands[1] == 0, "sitting armor stands left to vanilla: " + stands[1] + " of " + stands[0] + " baked");
            }
            if (variant == 2) {
                int x = baseX - CUSHION_COLS / 2 + 3;
                int z = baseZ + 6;
                String hover = String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 0 45", x + 0.5, baseY + 0.0, z - 1.5);
                compareView(context, world, name + "-hovered", hover, 40, true);
                boolean hovered = context.computeOnClient(client -> client.getEntityRenderDispatcher().crosshairPickEntity instanceof Cushion);
                int hoveredBaked = bakedCushions(context);
                check(hovered && hoveredBaked == total - 1, "hovered named cushion drawn by vanilla with its name: hovered " + hovered + ", " + hoveredBaked + " baked");
            }
        }
        spawnCushions(context, world, 0);
        world.getServer().runCommand(cushionView());
        context.waitTicks(40);
        int rebuilds = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
        world.getServer().runOnServer(server -> ((Cushion) cushionScene.get(5)).setColor(DyeColor.BLACK));
        context.waitTicks(10);
        int afterRecolor = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
        check(afterRecolor > rebuilds, "recolored cushion rebuilt its section: " + (afterRecolor - rebuilds) + " rebuilds");
        compareView(context, world, "cushions-recolored", cushionView(), 40, true);
        world.getServer().runOnServer(server -> cushionScene.get(6).discard());
        compareView(context, world, "cushions-broken", cushionView(), 40, true);
        clearCushions(context, world);
    }

    private void cushionsBench(ClientGameTestContext context, TestSingleplayerContext world) {
        String[] names = {CUSHION_SCENES[0], CUSHION_SCENES[1], "1024 cushions behind a wall", "nothing"};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST, Mode.NO_BAKE}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST, Mode.NO_OCCLUSION}, {Mode.FAST}};
        fly(context, world);
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                String only = System.getenv("FH_CUSHION_SCENES");
                if (only != null && !only.contains(names[variant])) {
                    continue;
                }
                if (variant == 3) {
                    clearCushions(context, world);
                } else {
                    spawnCushions(context, world, variant == 1 ? 1 : 0);
                }
                cushionWall(world, variant == 2);
                world.getServer().runCommand(variant == 2 ? String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", baseX + 0.5, baseY + 2,
                        baseZ + 6 + CUSHION_ROWS + 6.5) : cushionView());
                waitForChunks(world);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        clearCushions(context, world);
    }
    //#endif

    private void fly(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runCommand("tp @a ~ ~3 ~");
        if (shaders) {
            world.getServer().runCommand("effect give @a minecraft:invisibility infinite 0 true");
        }
        context.waitTicks(5);
        world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().forEach(player -> {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }));
        context.waitTicks(5);
        context.runOnClient(client -> client.player.getAbilities().flying = true);
    }

    private static final int DISPLAY_COLS = 32;
    private static final int DISPLAY_ROWS = 32;
    private static final String[] DISPLAY_SCENES = {"1024 block displays", "1024 text displays", "512 block displays, 512 billboard text displays",
            "1024 billboard block and text displays"};
    private static final Display.BillboardConstraints[] TURNING = {Display.BillboardConstraints.CENTER, Display.BillboardConstraints.VERTICAL,
            Display.BillboardConstraints.HORIZONTAL};

    private final List<Display> displayScene = new ArrayList<>();
    private double extraVisualDiff;

    private static BlockState[] displayBlocks() {
        return new BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.GLOWSTONE.defaultBlockState(),
                Blocks.CHEST.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(), Blocks.LANTERN.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState(), Blocks.SKELETON_SKULL.defaultBlockState(), Blocks.SEA_LANTERN.defaultBlockState(),
                //#if MC >= 26.2
                Blocks.STAINED_GLASS.red().defaultBlockState()};
                //#else
                Blocks.RED_STAINED_GLASS.defaultBlockState()};
                //#endif
    }

    private static Display billboard(Display display, int i) {
        display.setBillboardConstraints(TURNING[i / 2 % TURNING.length]);
        return display;
    }

    private static Display.BlockDisplay blockDisplay(ServerLevel level, int i, double x, double y, double z) {
        //#if MC >= 26.2
        Display.BlockDisplay display = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
        //#else
        Display.BlockDisplay display = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
        //#endif
        BlockState[] blocks = displayBlocks();
        //#if MC >= 1.21.5
        display.snapTo(x, y, z, i * 37 % 360, i % 3 == 0 ? 20.0F : 0.0F);
        //#else
        display.moveTo(x, y, z, i * 37 % 360, i % 3 == 0 ? 20.0F : 0.0F);
        //#endif
        display.setPos(x, y, z);
        display.setBlockState(blocks[i % blocks.length]);
        float scale = 0.5F + (i * 7 % 5) * 0.1F;
        float offset = (1.0F - scale) / 2.0F;
        display.setTransformation(new Transformation(new Vector3f(offset, 0.0F, offset), new Quaternionf().rotationY((float) Math.toRadians(i * 13 % 90)),
                new Vector3f(scale, scale, scale), new Quaternionf()));
        if (i % 9 == 0) {
            display.setBrightnessOverride(new Brightness(15, 15));
        }
        return display;
    }

    private static Display.TextDisplay textDisplay(ServerLevel level, int i, double x, double y, double z, boolean billboard) {
        //#if MC >= 26.2
        Display.TextDisplay display = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
        //#else
        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        //#endif
        //#if MC >= 1.21.5
        display.snapTo(x, y, z, i % 2 == 0 ? 0.0F : 180.0F, i % 3 == 0 ? -30.0F : 0.0F);
        //#else
        display.moveTo(x, y, z, i % 2 == 0 ? 0.0F : 180.0F, i % 3 == 0 ? -30.0F : 0.0F);
        //#endif
        display.setPos(x, y, z);
        String text = i % 5 == 0 ? "Shop " + i + "\nDiamonds\n" + (i % 64 + 1) + " for 1" : "Text " + i;
        display.setText(i % 7 == 0 ? Component.literal(text).withStyle(net.minecraft.ChatFormatting.GOLD) : Component.literal(text));
        byte flags = switch (i % 4) {
            case 0 -> (byte) 4;
            case 2 -> (byte) 1;
            case 3 -> (byte) 8;
            default -> (byte) 0;
        };
        display.setFlags(flags);
        display.setBackgroundColor(i % 4 == 1 ? 0x80FF0000 : i % 4 == 2 ? 0 : 0x40000000);
        if (i % 4 == 3) {
            display.setTextOpacity((byte) 0x80);
        }
        if (i % 9 == 0) {
            display.setBrightnessOverride(new Brightness(15, 15));
        }
        float scale = 0.6F;
        display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
        if (billboard) {
            display.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        }
        return display;
    }

    private void spawnDisplays(ClientGameTestContext context, TestSingleplayerContext world, int variant) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            displayScene.forEach(Display::discard);
            displayScene.clear();
            for (int row = 0; row < DISPLAY_ROWS; row++) {
                for (int col = 0; col < DISPLAY_COLS; col++) {
                    int i = row * DISPLAY_COLS + col;
                    int x = baseX - DISPLAY_COLS / 2 + col;
                    int z = baseZ + 6 + row;
                    boolean text = variant == 1 || variant == 4 || (variant == 2 || variant == 3) && i % 2 == 1;
                    Display display = text ? textDisplay(level, i, x + 0.5, baseY + 0.25, z + 0.5, variant == 2 || variant == 4) : blockDisplay(level, i, x, baseY, z);
                    if (variant == 3) {
                        billboard(display, i);
                    }
                    level.addFreshEntity(display);
                    displayScene.add(display);
                }
            }
        });
        context.waitTicks(20);
    }

    private void clearDisplays(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            displayScene.forEach(Display::discard);
            displayScene.clear();
        });
        displayWall(world, false);
        context.waitTicks(5);
    }

    private void displayWall(TestSingleplayerContext world, boolean on) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = 0; y < 8; y++) {
                    level.setBlock(new BlockPos(baseX + x, baseY + y, baseZ + 6 + DISPLAY_ROWS + 3), on ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
                if (!on) {
                    level.setBlock(new BlockPos(baseX + x, baseY - 1, baseZ + 6 + DISPLAY_ROWS + 3), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                }
            }
        });
    }

    private String displayView() {
        return String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 40", baseX + 0.5, baseY + 14, baseZ + 6 + DISPLAY_ROWS + 6.5);
    }

    private String displayWallView() {
        return String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 10", baseX + 0.5, baseY + 2, baseZ + 6 + DISPLAY_ROWS + 6.5);
    }

    private int bakedDisplays(ClientGameTestContext context, Class<? extends Display> type) {
        return context.computeOnClient(client -> BakedEntities.INSTANCE.bakedCount(type));
    }

    private void displayVisualChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        fly(context, world);
        int total = DISPLAY_ROWS * DISPLAY_COLS;
        for (int variant = 0; variant < DISPLAY_SCENES.length; variant++) {
            spawnDisplays(context, world, variant);
            String name = "displays-" + variant;
            compareView(context, world, name, displayView(), 40, true);
            int blocks = bakedDisplays(context, Display.BlockDisplay.class);
            int texts = bakedDisplays(context, Display.TextDisplay.class);
            log("displays scene " + variant + ": " + blocks + " block and " + texts + " text displays baked, baked parts drawn from the GPU last frame: "
                    + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
            if (variant == 0) {
                check(blocks >= total, "block displays baked: " + blocks + "/" + total);
            } else if (variant == 1) {
                check(shaders ? texts == 0 : texts >= total, "text displays baked: " + texts + "/" + total);
            } else if (variant == 2) {
                check(blocks >= total / 2 && (shaders ? texts == 0 : texts >= total / 2), "billboard text displays baked: " + texts + ", block displays baked: " + blocks);
            } else {
                check(shaders ? blocks == 0 && texts == 0 : blocks >= total / 2 && texts >= total / 2, "billboard displays baked: " + blocks + " block and " + texts + " text displays");
            }
            //#if MC >= 1.21.9 && MC < 26.1
            extraVisualDiff = variant >= 2 ? 1.0 : 0.0;
            //#endif
            compareView(context, world, name + "-side", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 120 30", baseX + 22.5, baseY + 8, baseZ + 30.5), 40, true);
            compareView(context, world, name + "-close", String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 20 25", baseX + 0.5, baseY + 2.5, baseZ + 3.5), 40, true);
            extraVisualDiff = 0.0;
            if (variant == 2 || shaders && variant != 0) {
                continue;
            }
            compareView(context, world, name + "-edge-of-range", String.format(Locale.ROOT, "tp @a %.1f %d %.1f 180 5", baseX + 0.5, baseY + 3,
                    baseZ + 6 + DISPLAY_ROWS + 50.5), 40, true);
            displayWall(world, true);
            context.waitTicks(60);
            compareView(context, world, name + "-behind-wall", displayWallView(), 40, true);
            int occluded = 0;
            for (int i = 0; i < 40 && occluded == 0; i++) {
                context.waitTicks(5);
                occluded = context.computeOnClient(client -> BakedEntities.INSTANCE.occludedSections());
            }
            log("displays behind the wall: sections total/seen/in view/drawn " + context.computeOnClient(client -> Arrays.toString(BakedEntities.INSTANCE.drawStats())));
            check(occluded > 0, "display sections hidden behind the wall: " + occluded);
            displayWall(world, false);
            world.getServer().runCommand(displayView());
            context.waitTicks(40);
            int rebuilds = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
            if (variant == 0) {
                world.getServer().runOnServer(server -> ((Display.BlockDisplay) displayScene.get(5)).setBlockState(Blocks.GOLD_BLOCK.defaultBlockState()));
            } else {
                world.getServer().runOnServer(server -> ((Display.TextDisplay) displayScene.get(5)).setText(Component.literal("Changed")));
            }
            context.waitTicks(10);
            int afterChange = context.computeOnClient(client -> BakedEntities.INSTANCE.rebuilds());
            check(afterChange > rebuilds, "changed display rebuilt its section: " + (afterChange - rebuilds) + " rebuilds");
            compareView(context, world, name + "-changed", displayView(), 40, true);
            Display moving = displayScene.get(7);
            world.getServer().runOnServer(server -> {
                moving.setTransformationInterpolationDuration(60);
                moving.setTransformationInterpolationDelay(0);
                moving.setTransformation(new Transformation(new Vector3f(0.0F, 1.0F, 0.0F), new Quaternionf().rotationY(1.0F), new Vector3f(0.8F, 0.8F, 0.8F),
                        new Quaternionf()));
            });
            context.waitTicks(20);
            boolean interpolating = context.computeOnClient(client -> {
                for (net.minecraft.world.entity.Entity entity : client.level.entitiesForRendering()) {
                    if (entity.getId() == moving.getId()) {
                        return !BakedEntities.INSTANCE.isBaked(entity);
                    }
                }
                return false;
            });
            check(interpolating, "display left to vanilla while its transformation is interpolated");
            context.waitTicks(100);
            int rebaked = bakedDisplays(context, variant == 0 ? Display.BlockDisplay.class : variant == 1 ? Display.TextDisplay.class : Display.class);
            check(rebaked >= total, "displays baked again after the interpolation: " + rebaked + "/" + total);
            compareView(context, world, name + "-interpolated", displayView(), 40, true);
            if (variant == 1) {
                world.getServer().runOnServer(server -> {
                    Display.TextDisplay text = (Display.TextDisplay) displayScene.get(9);
                    text.setFlags((byte) (text.getFlags() | 2));
                });
                context.waitTicks(40);
                int seeThrough = bakedDisplays(context, Display.TextDisplay.class);
                check(seeThrough == total - 1, "see-through text display left to vanilla: " + seeThrough + " baked");
                compareView(context, world, name + "-see-through", displayView(), 40, true);
            }
            world.getServer().runOnServer(server -> displayScene.get(6).discard());
            compareView(context, world, name + "-removed", displayView(), 40, true);
        }
        clearDisplays(context, world);
    }

    private void displaysBench(ClientGameTestContext context, TestSingleplayerContext world) {
        String[] names = {DISPLAY_SCENES[0], DISPLAY_SCENES[1], "1024 text displays behind a wall", "nothing", "1024 billboard text displays", DISPLAY_SCENES[3]};
        Mode[][] modes = {{Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST}, {Mode.VANILLA, Mode.FAST, Mode.NO_OCCLUSION}, {Mode.FAST}, {Mode.VANILLA, Mode.FAST},
                {Mode.VANILLA, Mode.FAST}};
        fly(context, world);
        for (int round = 0; round < ROUNDS; round++) {
            for (int variant = 0; variant < names.length; variant++) {
                String only = System.getenv("FH_DISPLAY_SCENES");
                if (only != null && !only.contains(names[variant])) {
                    continue;
                }
                if (variant == 3) {
                    clearDisplays(context, world);
                } else {
                    spawnDisplays(context, world, variant == 0 ? 0 : variant == 4 ? 4 : variant == 5 ? 3 : 1);
                }
                displayWall(world, variant == 2);
                world.getServer().runCommand(variant == 2 ? displayWallView() : displayView());
                waitForChunks(world);
                for (Mode mode : order(modes[variant], round)) {
                    setMode(context, mode);
                    measure(context, names[variant], mode);
                }
            }
        }
        clearDisplays(context, world);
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
                    //#if MC >= 26.4
                    button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0, false));
                    //#elif MC >= 1.21.9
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
        double limit = MAX_VISUAL_DIFF + extraVisualDiff;
        if (twice) {
            context.waitTicks(10);
            Path again = context.takeScreenshot("visual-" + name + "-vanilla-again");
            double noise = differingPercent(vanilla, again);
            limit = Math.max(MAX_VISUAL_DIFF, noise * 2 + 0.5) + extraVisualDiff;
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

    private void particleChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int ox = baseX + 120;
        int oz = baseZ;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = -1; y <= 22; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz + 10), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        String view = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", ox + 0.5, baseY + 3, oz + 0.5);
        world.getServer().runCommand(view);
        context.waitTicks(60);
        waitForChunks(world);
        setMode(context, Mode.FAST);
        particleBox = new double[]{ox - 16, baseY, oz + 14, ox + 16, baseY + 16, oz + 32};
        context.waitTicks(60);
        int before = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount());
        context.waitTicks(40);
        int behind = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount()) - before;
        check(behind > 0, "particles behind a stone wall skipped: " + behind + " in 2 s");
        int generation = context.computeOnClient(client -> voltum.render.Occlusion.generation());
        for (int i = 0; i < 40; i++) {
            context.runOnClient(client -> {
                BlockPos at = client.player.blockPosition();
                client.level.setSectionDirtyWithNeighbors(at.getX() >> 4, at.getY() >> 4, at.getZ() >> 4);
            });
            context.waitTick();
        }
        int lightGenerations = context.computeOnClient(client -> voltum.render.Occlusion.generation()) - generation;
        check(lightGenerations == 0, "light-only section updates keep the occlusion cache: " + lightGenerations + " resets in 40 ticks");
        for (int round = 0; round < ROUNDS; round++) {
            for (int step = 0; step < 2; step++) {
                boolean on = (round + step) % 2 == 0;
                context.runOnClient(client -> {
                    VoltumConfig.particleOcclusion = on;
                    VoltumConfig.onChanged();
                });
                measure(context, "particles behind a stone wall, hiding " + (on ? "on" : "off"), Mode.FAST);
            }
        }
        context.runOnClient(client -> {
            VoltumConfig.particleOcclusion = true;
            VoltumConfig.onChanged();
        });
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = -1; y <= 22; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz + 10), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        });
        context.waitTicks(80);
        before = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount());
        context.waitTicks(60);
        int open = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount()) - before;
        check(open == 0, "particles in plain view never skipped: " + open + " skipped in 3 s");
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = -1; y <= 22; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz + 10), Math.floorMod(x, 6) < 3 && Math.floorMod(y, 6) < 3 ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        context.waitTicks(80);
        before = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount());
        context.waitTicks(40);
        int windows = context.computeOnClient(client -> voltum.render.ParticleCulling.hiddenCount()) - before;
        log("particles behind a wall with windows: " + windows + " skipped in 2 s (some are seen through the windows)");
        particleBox = null;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int x = -24; x <= 24; x++) {
                for (int y = -1; y <= 22; y++) {
                    level.setBlock(new BlockPos(ox + x, baseY + y, oz + 10), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        });
        context.waitTicks(40);
    }

    private void breakChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        int wall = baseZ + WALL_DISTANCE;
        String towards = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -10", baseX + 0.5, baseY + 8, baseZ + 0.5);
        world.getServer().runCommand(towards);
        setMode(context, Mode.FAST);
        for (int variant = 0; variant < 3; variant++) {
            if (variant < 2) {
                placeBlockWall(world, wall, variant);
            } else {
                world.getServer().runOnServer(server -> {
                    ServerLevel level = server.overworld();
                    for (int row = 0; row < WALL_H; row++) {
                        for (int col = 0; col < WALL_W; col++) {
                            level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall), Blocks.SKELETON_SKULL.defaultBlockState(), 2);
                        }
                    }
                });
            }
            context.waitTicks(80);
            waitForChunks(world);
            String kind = variant == 0 ? "sign" : variant == 1 ? "banner" : "head";
            int tested = 0;
            int stale = 0;
            int late = 0;
            for (int col = 3; col < WALL_W; col += 16) {
                for (int row = variant == 1 ? 3 : 2; row < WALL_H; row += 16) {
                    BlockPos pos = new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall);
                    boolean baked = context.computeOnClient(client -> {
                        var be = client.level.getBlockEntity(pos);
                        return be != null && BakedBlocks.INSTANCE.isBaked(be);
                    });
                    if (!baked) {
                        log("break check: " + kind + " at " + pos.toShortString() + " not baked, skipped");
                        continue;
                    }
                    world.getServer().runOnServer(server -> server.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
                    int waited = 0;
                    while (waited < 20 && !context.computeOnClient(client -> client.level.getBlockState(pos).isAir())) {
                        context.waitTick();
                        waited++;
                    }
                    int now = context.computeOnClient(client -> BakedBlocks.INSTANCE.staleMembers());
                    context.waitTick();
                    int next = context.computeOnClient(client -> BakedBlocks.INSTANCE.staleMembers());
                    tested++;
                    stale += now;
                    late += next;
                    context.waitTicks(10);
                }
            }
            check(tested > 0 && stale == 0 && late == 0, "broken " + kind + "s gone at once: " + tested + " broken, baked leftovers " + stale + " same tick, " + late + " next tick");
        }
        placeBlockWall(world, wall, 2);
    }

    private void sodiumChecks(ClientGameTestContext context, TestSingleplayerContext world) {
        String loop = FabricLoader.getInstance().isModLoaded("sodium") ? "Sodium" : "vanilla";
        int wall = baseZ + WALL_DISTANCE;
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wall + 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        placeBlockWall(world, wall, 0);
        String towards = String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -10", baseX + 0.5, baseY + 8, baseZ + 0.5);
        world.getServer().runCommand(towards);
        setMode(context, Mode.FAST);
        context.waitTicks(80);
        waitForChunks(world);
        int before = context.computeOnClient(client -> voltum.render.SodiumBlockEntities.skipped());
        context.waitTicks(20);
        int skipped = context.computeOnClient(client -> voltum.render.SodiumBlockEntities.skipped()) - before;
        check(skipped > 0, "baked signs left out of the " + loop + " block entity loop: " + skipped + " in 1 s");
        compareView(context, world, "sodium-sign-wall", towards, 60, true);
        for (int round = 0; round < ROUNDS; round++) {
            for (int step = 0; step < 2; step++) {
                boolean on = (round + step) % 2 == 0;
                context.runOnClient(client -> voltum.render.SodiumBlockEntities.enabled = on);
                measure(context, "1056 signs with the " + loop + " loop, skipping baked ones " + (on ? "on" : "off"), Mode.FAST);
            }
        }
        context.runOnClient(client -> voltum.render.SodiumBlockEntities.enabled = true);
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 -10", baseX + 0.5, baseY + 8, wall - 28.5));
        setMode(context, Mode.CULL);
        context.waitTicks(80);
        waitForChunks(world);
        context.waitTicks(20);
        int bakedAtLimit = context.computeOnClient(client -> BakedBlocks.INSTANCE.bakedCount(Kind.SIGN));
        Path filtered = context.takeScreenshot("sodium-hide-distance-filtered");
        context.runOnClient(client -> voltum.render.SodiumBlockEntities.enabled = false);
        context.waitTicks(20);
        Path unfiltered = context.takeScreenshot("sodium-hide-distance-unfiltered");
        context.runOnClient(client -> voltum.render.SodiumBlockEntities.enabled = true);
        double hideDiff = differingPercent(filtered, unfiltered);
        check(bakedAtLimit > 0 && hideDiff < MAX_VISUAL_DIFF, String.format(Locale.ROOT,
                "signs across the 32 block hide distance look the same with the %s loop filtered: %.3f%% pixels differ, %d baked", loop, hideDiff, bakedAtLimit));
        setMode(context, Mode.FAST);
        placeBlockWall(world, wall, 2);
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

    private void occlusionWalk(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            for (int row = -1; row < WALL_H + 1; row++) {
                for (int col = -1; col < WALL_W + 1; col++) {
                    level.setBlock(new BlockPos(baseX - WALL_W / 2 + col, baseY + row, wallZ - 1), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
        placeWall(world, 0);
        world.getServer().runCommand("gamemode creative @a");
        double cx = baseX + 0.5;
        double cz = wallZ + 0.5;
        double[][] path = {{-30, -12}, {30, -12}, {30, -6}, {-30, -6}, {-30, -20}, {0, -20}, {-34, -12}, {-34, 8}, {0, 12}, {34, 8}, {34, -12}, {-30, -12}};
        context.runOnClient(client -> {
            lookAt = new double[] {cx, baseY + WALL_H / 2.0, cz};
            client.player.getAbilities().flying = true;
        });
        goTo(context, cx + path[0][0], baseY + 1, cz + path[0][1], 100.0);
        setMode(context, Mode.FAST);
        context.waitTicks(100);
        waitForChunks(world);
        context.waitTicks(40);
        for (int round = 0; round < ROUNDS; round++) {
            for (boolean moving : new boolean[] {false, true}) {
                long[] before = context.computeOnClient(client -> voltum.render.Occlusion.stats());
                startFrames(context);
                if (moving) {
                    for (double[] point : path) {
                        goTo(context, cx + point[0], baseY + 1, cz + point[1], 0.22);
                    }
                } else {
                    context.waitTicks(100);
                }
                long[] times = stopFrames(context);
                long[] after = context.computeOnClient(client -> voltum.render.Occlusion.stats());
                double seconds = (times[times.length - 1] - times[0]) / 1e9;
                long frames = Math.max(1, after[0] - before[0]);
                String line = String.format(Locale.ROOT, "occlusion walk, %-8s %6d frames  %7.1f tests/frame  %6.1f us/frame  budget used up %5.1f%% of frames  %5.2f cache resets/s",
                        moving ? "walking" : "still", frames, (double) (after[1] - before[1]) / frames, (after[2] - before[2]) / 1000.0 / frames,
                        100.0 * (after[3] - before[3]) / frames, (after[4] - before[4]) / seconds);
                log(line);
                results.add(line);
            }
        }
        context.runOnClient(client -> lookAt = null);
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
                String options = System.getenv("SHADER_OPTIONS");
                if (options != null) {
                    Files.writeString(folder.resolve(target.getFileName() + ".txt"), options.replace(';', '\n') + "\n");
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
            VoltumConfig.cushionBake = VoltumConfig.standBake;
            VoltumConfig.blockDisplayBake = VoltumConfig.standBake;
            VoltumConfig.textDisplayBake = VoltumConfig.standBake;
            VoltumConfig.entityOcclusion = VoltumConfig.headOcclusion;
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
        long[] uploadsBefore = context.computeOnClient(client -> {
            BakedBlocks.INSTANCE.longestBake(true);
            return BakedBlocks.gpuUploads();
        });
        startFrames(context);
        log("window " + name + " start " + LocalTime.now().format(TIME));
        context.waitTicks(envInt("FH_WINDOW_TICKS", 100));
        long[] times = stopFrames(context);
        long[] uploadsAfter = context.computeOnClient(client -> BakedBlocks.gpuUploads());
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
        double low1 = lowFps(sorted, 0.01);
        double low01 = lowFps(sorted, 0.001);
        double rebuilt = uploadsAfter[0] - uploadsBefore[0];
        double max = sorted[sorted.length - 1];
        double bake = context.computeOnClient(client -> BakedBlocks.INSTANCE.longestBake(false)) / 1e6;
        samples.computeIfAbsent(name, k -> new ArrayList<>()).add(new double[]{fps, median, p99, worldMs, mspt, low1, low01, rebuilt, max, bake});
        log(name + ": baked parts drawn from the GPU last frame: " + context.computeOnClient(client -> BakedBlocks.gpuDraws()));
        log(String.format(Locale.ROOT, "%-72s %7.1f FPS  1%% low %6.1f  0.1%% low %6.1f  median %6.2f ms  p99 %6.2f ms  max %6.2f ms  longest bake %5.2f ms  world %6.2f ms  server %5.1f mspt  meshes rebuilt %.0f",
                name, fps, low1, low01, median, p99, max, bake, worldMs, mspt, rebuilt));
    }

    private static double lowFps(double[] sorted, double fraction) {
        int count = Math.max(1, (int) Math.round(sorted.length * fraction));
        double total = 0.0;
        for (int i = sorted.length - count; i < sorted.length; i++) {
            total += sorted[i];
        }
        return 1000.0 * count / total;
    }

    private void summary() {
        results.add("median of " + ROUNDS + " rounds:");
        for (Map.Entry<String, List<double[]>> entry : samples.entrySet()) {
            List<double[]> list = entry.getValue();
            if (list.get(0).length > 5) {
                results.add(String.format(Locale.ROOT, "%-72s %7.1f FPS  1%% low %6.1f  0.1%% low %6.1f  median %6.2f ms  p99 %6.2f ms  max %6.2f ms  longest bake %5.2f ms  world %6.2f ms  meshes rebuilt %.0f",
                        entry.getKey(), median(list, 0), median(list, 5), median(list, 6), median(list, 1), median(list, 2), median(list, 8), median(list, 9), median(list, 3), median(list, 7)));
                continue;
            }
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
        if (!condition && voltum.render.BetterBlockEntities.signs() && message.toLowerCase(Locale.ROOT).contains("sign")) {
            log("SKIP (Better Block Entities renders signs) " + message);
            results.add("SKIP (Better Block Entities renders signs) " + message);
            return;
        }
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
