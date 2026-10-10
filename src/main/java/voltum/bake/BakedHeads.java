package voltum.bake;

import voltum.render.VertexRecorder;
import voltum.render.IrisCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import voltum.Voltum;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import voltum.render.Cameras;
import voltum.render.HeadCulling;
import voltum.render.HeadOcclusion;
import voltum.render.HeadRendering;
import voltum.render.Shaders;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
//#if MC >= 26.2
import net.minecraft.util.LightCoordsUtil;
//#else
import net.minecraft.client.renderer.LevelRenderer;
//#endif
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
//#if MC >= 1.21.9
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
//#else
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
//#endif
//#if MC >= 26.3
import net.minecraft.client.renderer.texture.UvMapping;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
//#endif
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.CameraRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.CameraRenderState;
//#endif
//#if MC < 26.2
import voltum.mixin.LevelRendererAccessor;
//#endif

public final class BakedHeads {

    public static final BakedHeads INSTANCE = new BakedHeads();

    private static final int REBUILDS_PER_FRAME = 16;
    private static final int CHECK_INTERVAL = 4;
    private static final int RETRY_TICKS = 20;
    private static final int UNSTABLE_WINDOW = 40;
    private static final int UNSTABLE_COOLDOWN = 100;

    private final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final PoseStack poseStack = new PoseStack();
    private ClientLevel level;
    private int atlasGeneration;
    private int frame;
    private int tick;
    private boolean recording;
    private Object2IntMap<BlockState> irisIds;

    private BakedHeads() {
    }

    public static final class Section {
        final long key;
        final int originX;
        final int originY;
        final int originZ;
        final List<SkullBlockEntity> members = new ArrayList<>();
        final List<BlockState> states = new ArrayList<>();
        final List<ResolvableProfile> owners = new ArrayList<>();
        final it.unimi.dsi.fastutil.ints.IntArrayList lights = new it.unimi.dsi.fastutil.ints.IntArrayList();
        final List<Group> groups = new ArrayList<>();
        Group recordingGroup;
        boolean shaders;
        boolean baked;
        int replayedFrame = -1;
        Object replayedTarget;
        boolean drawn;
        double minX;
        double minY;
        double minZ;
        double maxX;
        double maxY;
        double maxZ;
        double viewDistance;
        int occlusionGeneration = -1;
        boolean occluded;
        int lastDirtyTick = Integer.MIN_VALUE;
        int cooldownUntil = Integer.MIN_VALUE;

        Section(long key) {
            this.key = key;
            this.originX = SectionPos.sectionToBlockCoord(SectionPos.x(key));
            this.originY = SectionPos.sectionToBlockCoord(SectionPos.y(key));
            this.originZ = SectionPos.sectionToBlockCoord(SectionPos.z(key));
        }

        Group group(int id) {
            for (Group group : groups) {
                if (group.id == id) {
                    return group;
                }
            }
            Group group = new Group(id);
            groups.add(group);
            return group;
        }

        VertexRecorder recorder(RenderType type) {
            return recordingGroup.layers.computeIfAbsent(type, t -> new VertexRecorder());
        }
    }

    static final class Group {
        final int id;
        final Reference2ObjectLinkedOpenHashMap<RenderType, VertexRecorder> layers = new Reference2ObjectLinkedOpenHashMap<>();

        Group(int id) {
            this.id = id;
        }
    }

    public boolean active() {
        return VoltumConfig.headsEnabled && VoltumConfig.headBake && (!shaderPack() || IrisCompat.available());
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isBaked(BlockEntity blockEntity) {
        Section section = blockEntity instanceof BakeableHead head ? head.fh$section() : null;
        return section != null && section.baked;
    }

    private boolean occluded(Section section) {
        if (!HeadOcclusion.active() || Shaders.shadowPass()) {
            return false;
        }
        int generation = HeadOcclusion.generation();
        if (section.occlusionGeneration == generation) {
            return section.occluded;
        }
        boolean hidden = true;
        boolean settled = true;
        for (SkullBlockEntity member : section.members) {
            boolean memberHidden = HeadCulling.occluded(member);
            settled &= HeadOcclusion.settled();
            if (!memberHidden) {
                hidden = false;
                break;
            }
        }
        if (settled) {
            section.occlusionGeneration = generation;
            section.occluded = hidden;
        }
        return hidden;
    }

    public int bakedCount() {
        int count = 0;
        for (Section section : sections.values()) {
            if (section.baked) {
                count += section.members.size();
            }
        }
        return count;
    }

    private Section enter(BlockEntity blockEntity, boolean plain) {
        if (recording || !(blockEntity instanceof SkullBlockEntity skull) || !active()) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != level || HeadAtlas.INSTANCE.getGeneration() != atlasGeneration) {
            clear();
            level = minecraft.level;
            atlasGeneration = HeadAtlas.INSTANCE.getGeneration();
        }
        if (skull.getLevel() != level) {
            return null;
        }
        Section section = ((BakeableHead) skull).fh$section();
        if (section != null && section.baked && section.shaders != shaderPack()) {
            unbake(section);
        }
        if (!plain) {
            if (section != null) {
                unbake(section);
                section.cooldownUntil = tick + UNSTABLE_COOLDOWN;
            }
            return null;
        }
        if (section == null || !section.baked) {
            request(skull);
            return null;
        }
        return section;
    }

    private int range(Section section, Vec3 camera) {
        double fx = Math.max(Math.abs(camera.x - section.minX), Math.abs(camera.x - section.maxX));
        double fy = Math.max(Math.abs(camera.y - section.minY), Math.abs(camera.y - section.maxY));
        double fz = Math.max(Math.abs(camera.z - section.minZ), Math.abs(camera.z - section.maxZ));
        double far = fx * fx + fy * fy + fz * fz;
        double nx = Math.clamp(camera.x, section.minX, section.maxX) - camera.x;
        double ny = Math.clamp(camera.y, section.minY, section.maxY) - camera.y;
        double nz = Math.clamp(camera.z, section.minZ, section.maxZ) - camera.z;
        double near = nx * nx + ny * ny + nz * nz;
        double distance = HeadCulling.limit(section.viewDistance);
        double limit = distance * distance;
        if (near >= limit) {
            return 0;
        }
        return far >= limit ? -1 : 1;
    }

    //#if MC >= 1.21.9
    public static final BlockEntityRenderState HIDDEN = new BlockEntityRenderState();

    public static final class BakedState extends BlockEntityRenderState {
        final Section section;

        BakedState(Section section, BlockEntity trigger) {
            this.section = section;
            this.blockPos = trigger.getBlockPos();
        }
    }

    public BlockEntityRenderState extract(BlockEntity blockEntity, Object crumbling) {
        Section section = enter(blockEntity, crumbling == null);
        if (section == null) {
            return null;
        }
        int pass = section.shaders && Shaders.shadowPass() ? frame * 2 + 1 : frame * 2;
        if (section.replayedFrame != pass) {
            section.replayedFrame = pass;
            int range = range(section, Cameras.position());
            section.drawn = range >= 0;
            if (range > 0 && !occluded(section)) {
                return new BakedState(section, blockEntity);
            }
        }
        return section.drawn ? HIDDEN : null;
    }

    public void submit(BakedState state, PoseStack poseStack, SubmitNodeCollector out) {
        Section section = state.section;
        if (!section.baked) {
            return;
        }
        BlockPos trigger = state.blockPos;
        float ox = section.originX - trigger.getX();
        float oy = section.originY - trigger.getY();
        float oz = section.originZ - trigger.getZ();
        boolean iris = section.shaders && IrisCompat.available();
        boolean ids = iris && irisIds != null && IrisCompat.renderingLevel();
        if (iris) {
            IrisCompat.setRenderingBlockEntities(true);
        }
        try {
            for (Group group : section.groups) {
                if (ids) {
                    IrisCompat.setBlockEntity(group.id);
                }
                for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                    VertexRecorder recorder = layer.getValue();
                    if (!recorder.data.isEmpty()) {
                        out.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> replay(recorder, pose, consumer, ox, oy, oz));
                    }
                }
            }
        } finally {
            if (iris) {
                IrisCompat.setBlockEntity(0);
                IrisCompat.setRenderingBlockEntities(false);
            }
        }
    }
    //#else
    public boolean render(BlockEntity blockEntity, PoseStack poseStack, MultiBufferSource buffers) {
        Section section = enter(blockEntity, buffers instanceof MultiBufferSource.BufferSource);
        if (section == null) {
            return false;
        }
        if (section.replayedFrame != frame || section.replayedTarget != buffers) {
            section.replayedFrame = frame;
            section.replayedTarget = buffers;
            Vec3 camera = Cameras.position();
            int range = range(section, camera);
            section.drawn = range >= 0;
            if (range > 0 && !occluded(section)) {
                replay(section, blockEntity.getBlockPos(), poseStack.last(), buffers);
            }
        }
        return section.drawn;
    }

    private void replay(Section section, BlockPos trigger, PoseStack.Pose pose, MultiBufferSource buffers) {
        float ox = section.originX - trigger.getX();
        float oy = section.originY - trigger.getY();
        float oz = section.originZ - trigger.getZ();
        boolean iris = section.shaders && irisIds != null && IrisCompat.renderingLevel();
        for (Group group : section.groups) {
            if (iris) {
                IrisCompat.setBlockEntity(group.id);
            }
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                if (!layer.getValue().data.isEmpty()) {
                    RenderType type = iris ? IrisCompat.wrap(layer.getKey()) : layer.getKey();
                    replay(layer.getValue(), pose, buffers.getBuffer(type), ox, oy, oz);
                }
            }
        }
        if (iris) {
            IrisCompat.setBlockEntity(0);
        }
    }
    //#endif

    private static void replay(VertexRecorder recorder, PoseStack.Pose pose, VertexConsumer out, float ox, float oy, float oz) {
        Matrix4f matrix = pose.pose();
        if ((matrix.properties() & Matrix4fc.PROPERTY_TRANSLATION) != 0) {
            recorder.replay(out, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32());
        } else {
            recorder.replay(out, matrix, pose.normal(), ox, oy, oz);
        }
    }

    private int irisId(BlockState state) {
        return irisIds == null ? 0 : irisIds.getOrDefault(state, -1);
    }

    private void request(SkullBlockEntity skull) {
        BakeableHead head = (BakeableHead) skull;
        if (tick < head.fh$retryTick()) {
            return;
        }
        long key = SectionPos.asLong(skull.getBlockPos());
        Section section = sections.get(key);
        if (section != null && tick < section.cooldownUntil) {
            head.fh$setRetryTick(section.cooldownUntil);
            return;
        }
        if (!bakeable(skull)) {
            head.fh$setRetryTick(tick + RETRY_TICKS);
            return;
        }
        pending.add(key);
    }

    public void beginFrame() {
        frame++;
        Object2IntMap<BlockState> ids = shaderPack() && IrisCompat.available() ? IrisCompat.blockStateIds() : null;
        if (ids != irisIds) {
            clear();
            irisIds = ids;
        }
        if (pending.isEmpty()) {
            return;
        }
        if (!active() || level == null || level != Minecraft.getInstance().level) {
            pending.clear();
            return;
        }
        int budget = REBUILDS_PER_FRAME;
        while (!pending.isEmpty() && budget-- > 0) {
            long key = pending.removeFirstLong();
            Section section = sections.get(key);
            if (section == null) {
                section = new Section(key);
                sections.put(key, section);
            }
            rebuild(section);
        }
    }

    private void rebuild(Section section) {
        unbake(section);
        LevelChunk chunk = level.getChunkSource().getChunk(SectionPos.x(section.key), SectionPos.z(section.key), false);
        if (chunk == null) {
            sections.remove(section.key);
            return;
        }
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        Vec3 camera = Cameras.position();
        section.shaders = shaderPack();
        section.recordingGroup = section.group(0);
        //#if MC >= 1.21.9
        recordingSection = section;
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = camera;
        //#else
        MultiBufferSource recorder = section::recorder;
        //#endif
        int sectionY = SectionPos.y(section.key);
        double viewDistance = Double.MAX_VALUE;
        recording = true;
        try {
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (!(blockEntity instanceof SkullBlockEntity skull) || SectionPos.blockToSectionCoord(skull.getBlockPos().getY()) != sectionY) {
                    continue;
                }
                if (!bakeable(skull)) {
                    ((BakeableHead) skull).fh$setRetryTick(tick + RETRY_TICKS);
                    continue;
                }
                BlockPos pos = skull.getBlockPos();
                //#if MC >= 1.21.9
                BlockEntityRenderer<SkullBlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(skull);
                if (renderer == null) {
                    continue;
                }
                BlockEntityRenderState state = renderer.createRenderState();
                renderer.extractRenderState(skull, state, 0.0F, camera, null);
                int light = state.lightCoords;
                section.recordingGroup = section.group(irisId(skull.getBlockState()));
                poseStack.pushPose();
                poseStack.translate(pos.getX() - section.originX, pos.getY() - section.originY, pos.getZ() - section.originZ);
                renderer.submit(state, poseStack, collector, cameraState);
                poseStack.popPose();
                //#else
                BlockEntityRenderer<SkullBlockEntity> renderer = dispatcher.getRenderer(skull);
                if (renderer == null) {
                    continue;
                }
                int light = light(pos);
                section.recordingGroup = section.group(irisId(skull.getBlockState()));
                poseStack.pushPose();
                poseStack.translate(pos.getX() - section.originX, pos.getY() - section.originY, pos.getZ() - section.originZ);
                //#if MC >= 1.21.5
                renderer.render(skull, 0.0F, poseStack, recorder, light, OverlayTexture.NO_OVERLAY, camera);
                //#else
                renderer.render(skull, 0.0F, poseStack, recorder, light, OverlayTexture.NO_OVERLAY);
                //#endif
                poseStack.popPose();
                //#endif
                section.members.add(skull);
                section.states.add(skull.getBlockState());
                section.owners.add(skull.getOwnerProfile());
                section.lights.add(light);
                viewDistance = Math.min(viewDistance, renderer.getViewDistance());
                double cx = pos.getX() + 0.5;
                double cy = pos.getY() + 0.5;
                double cz = pos.getZ() + 0.5;
                if (section.members.size() == 1) {
                    section.minX = section.maxX = cx;
                    section.minY = section.maxY = cy;
                    section.minZ = section.maxZ = cz;
                } else {
                    section.minX = Math.min(section.minX, cx);
                    section.minY = Math.min(section.minY, cy);
                    section.minZ = Math.min(section.minZ, cz);
                    section.maxX = Math.max(section.maxX, cx);
                    section.maxY = Math.max(section.maxY, cy);
                    section.maxZ = Math.max(section.maxZ, cz);
                }
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not bake the heads of a section, they are drawn the normal way", e);
            unbake(section);
            section.cooldownUntil = Integer.MAX_VALUE;
            return;
        } finally {
            recording = false;
            //#if MC >= 1.21.9
            recordingSection = null;
            //#endif
        }
        if (section.members.isEmpty()) {
            sections.remove(section.key);
            return;
        }
        section.viewDistance = viewDistance;
        section.baked = true;
        for (SkullBlockEntity member : section.members) {
            ((BakeableHead) member).fh$setSection(section);
        }
    }

    private boolean bakeable(SkullBlockEntity skull) {
        if (skull.isRemoved() || skull.getLevel() != level || skull.getAnimation(0.0F) != skull.getAnimation(1.0F)) {
            return false;
        }
        BlockState state = skull.getBlockState();
        if (!(state.getBlock() instanceof AbstractSkullBlock block) || !skull.getType().isValid(state)) {
            return false;
        }
        if (block.getType() == SkullBlock.Types.PLAYER) {
            ResolvableProfile owner = skull.getOwnerProfile();
            if (owner != null) {
                RenderType type = HeadRendering.playerRenderType(owner);
                if (type == null || !HeadAtlas.INSTANCE.ready(type)) {
                    return false;
                }
            }
        }
        //#if MC >= 26.2
        return !level.destructionProgress().containsKey(skull.getBlockPos().asLong());
        //#else
        return !((LevelRendererAccessor) Minecraft.getInstance().levelRenderer).fh$destructionProgress().containsKey(skull.getBlockPos().asLong());
        //#endif
    }

    private void unbake(Section section) {
        for (SkullBlockEntity member : section.members) {
            if (((BakeableHead) member).fh$section() == section) {
                ((BakeableHead) member).fh$setSection(null);
            }
        }
        section.members.clear();
        section.states.clear();
        section.owners.clear();
        section.lights.clear();
        section.groups.clear();
        section.recordingGroup = null;
        section.occlusionGeneration = -1;
        section.baked = false;
    }

    private void markDirty(Section section) {
        if (section.baked) {
            if (tick - section.lastDirtyTick < UNSTABLE_WINDOW) {
                section.cooldownUntil = tick + UNSTABLE_COOLDOWN;
            }
            section.lastDirtyTick = tick;
            unbake(section);
        }
    }

    public void sectionDirty(int x, int y, int z) {
        HeadOcclusion.blocksChanged(x, y, z);
        if (sections.isEmpty()) {
            return;
        }
        Section section = sections.get(SectionPos.asLong(x, y, z));
        if (section != null) {
            markDirty(section);
        }
    }

    public void headChanged(SkullBlockEntity skull) {
        Section section = ((BakeableHead) skull).fh$section();
        if (section != null) {
            markDirty(section);
        }
    }

    public void tick() {
        tick++;
        if (tick % CHECK_INTERVAL != 0 || sections.isEmpty()) {
            return;
        }
        if (level != Minecraft.getInstance().level) {
            clear();
            return;
        }
        for (Section section : sections.values()) {
            if (!section.baked) {
                continue;
            }
            for (int i = 0; i < section.members.size(); i++) {
                SkullBlockEntity member = section.members.get(i);
                if (member.isRemoved() || member.getBlockState() != section.states.get(i) || member.getOwnerProfile() != section.owners.get(i)
                        || light(member.getBlockPos()) != section.lights.getInt(i) || !bakeable(member)) {
                    markDirty(section);
                    break;
                }
            }
        }
        sections.values().removeIf(section -> !section.baked && section.cooldownUntil < tick);
    }

    public void clear() {
        for (Section section : sections.values()) {
            unbake(section);
        }
        sections.clear();
        pending.clear();
    }

    private int light(BlockPos pos) {
        //#if MC >= 26.2
        return LightCoordsUtil.getLightCoords(level, pos);
        //#elif MC >= 26.1
        return LevelRenderer.getLightCoords(level, pos);
        //#else
        return LevelRenderer.getLightColor(level, pos);
        //#endif
    }

    //#if MC >= 1.21.9
    private Section recordingSection;

    private final SubmitNodeCollector collector = (SubmitNodeCollector) Proxy.newProxyInstance(BakedHeads.class.getClassLoader(),
            new Class<?>[] {SubmitNodeCollector.class}, recordingHandler());

    @SuppressWarnings({"rawtypes", "unchecked"})
    private InvocationHandler recordingHandler() {
        return (proxy, method, args) -> switch (method.getName()) {
            case "order" -> proxy;
            case "submitModel" -> {
                Section section = recordingSection;
                if (section == null) {
                    throw new IllegalStateException("head recorded outside a section");
                }
                VertexConsumer consumer = section.recorder((RenderType) args[3]);
                int tint = -1;
                //#if MC >= 26.3
                if (args.length >= 9) {
                    tint = (int) args[6];
                    if (args[7] instanceof UvMapping uv) {
                        consumer = uv.wrap(consumer);
                    }
                }
                //#else
                if (args.length >= 10) {
                    tint = (int) args[6];
                    if (args[7] instanceof TextureAtlasSprite sprite) {
                        consumer = sprite.wrap(consumer);
                    }
                }
                //#endif
                Model model = (Model) args[0];
                model.setupAnim(args[1]);
                model.renderToBuffer((PoseStack) args[2], consumer, (int) args[4], (int) args[5], tint);
                yield null;
            }
            case "submitCustomGeometry" -> {
                Section section = recordingSection;
                if (section == null) {
                    throw new IllegalStateException("head recorded outside a section");
                }
                VertexRecorder recorder = section.recorder((RenderType) args[1]);
                ((SubmitNodeCollector.CustomGeometryRenderer) args[2]).render(((PoseStack) args[0]).last(), recorder);
                yield null;
            }
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "Voltum head bake collector";
            default -> throw new IllegalStateException("head renderer submitted " + method.getName());
        };
    }
    //#endif

    private boolean shaderPack() {
        return Shaders.active();
    }
}
