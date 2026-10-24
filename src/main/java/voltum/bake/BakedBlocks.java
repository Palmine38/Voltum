package voltum.bake;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import voltum.Voltum;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import voltum.render.Cameras;
import voltum.render.HeadRendering;
import voltum.render.IrisCompat;
import voltum.render.MoreCullingCompat;
import voltum.render.Occlusion;
import voltum.render.Shaders;
import voltum.render.VertexRecorder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
//#if MC >= 1.21.9 && MC < 26.1
import net.minecraft.client.renderer.entity.ItemRenderer;
//#endif
//#if MC >= 1.21.9
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemDisplayContext;
//#endif
//#if MC >= 26.1
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.math.MatrixUtil;
import net.minecraft.client.resources.model.geometry.BakedQuad;
//#endif
//#if MC >= 26.1 && MC < 26.3
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
//#endif
//#if MC >= 26.1 && MC < 26.2
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
//#endif
//#if MC >= 26.2 && MC < 26.3
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//#endif
//#if MC >= 26.3
import net.minecraft.client.resources.model.geometry.ItemQuads;
//#endif
import java.util.Set;
import java.util.Locale;
import java.util.Map;
//#if MC >= 26.2
import net.minecraft.util.LightCoordsUtil;
//#else
import net.minecraft.client.renderer.LevelRenderer;
//#endif
//#if MC >= 1.21.9
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.util.FormattedCharSequence;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
//#else
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
//#endif
//#if MC >= 26.2
import net.minecraft.client.gui.font.TextRenderable;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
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
//#if MC >= 1.21.11
import net.minecraft.client.model.object.banner.BannerFlagModel;
//#elif MC >= 1.21.9
import net.minecraft.client.model.BannerFlagModel;
//#endif
//#if MC < 26.2
import voltum.mixin.LevelRendererAccessor;
//#endif

public final class BakedBlocks {

    public static final BakedBlocks INSTANCE = new BakedBlocks();

    private static final int REBUILDS_PER_FRAME = 16;
    private static final long REBUILD_NANOS = 2000000L;
    private static final int CHECK_INTERVAL = 4;
    private static final int RETRY_TICKS = 20;
    private static final int UNSTABLE_WINDOW = 40;
    private static final int UNSTABLE_COOLDOWN = 100;

    @SuppressWarnings("unchecked")
    private final Long2ObjectOpenHashMap<Section>[] sections = new Long2ObjectOpenHashMap[Kind.ALL.length];
    private final LongLinkedOpenHashSet[] pending = new LongLinkedOpenHashSet[Kind.ALL.length];
    private final PoseStack poseStack = new PoseStack();
    private ClientLevel level;
    private int atlasGeneration;
    private int frame;
    private int tick;
    private final int[] rebuilds = new int[Kind.ALL.length];
    private boolean recording;
    private boolean textFiltering;
    private boolean unicodeFont;
    private Object2IntMap<BlockState> irisIds;
    private Section recordingSection;
    private BlockEntity recordingMember;
    private Flag memberFlag;

    private BakedBlocks() {
        for (int i = 0; i < Kind.ALL.length; i++) {
            sections[i] = new Long2ObjectOpenHashMap<>();
            pending[i] = new LongLinkedOpenHashSet();
        }
    }

    public static final class Section {
        final long key;
        final Kind kind;
        final int originX;
        final int originY;
        final int originZ;
        final List<BlockEntity> members = new ArrayList<>();
        final List<BlockState> states = new ArrayList<>();
        final List<Object> firsts = new ArrayList<>();
        final List<Object> seconds = new ArrayList<>();
        final IntArrayList lights = new IntArrayList();
        final IntArrayList outlineMembers = new IntArrayList();
        final BooleanArrayList outlines = new BooleanArrayList();
        final List<Group> groups = new ArrayList<>();
        Group recordingGroup;
        SectionMesh mesh;
        Flag flag;
        int tag = -1;
        boolean shaders;
        boolean entity;
        boolean baked;
        int replayedFrame = -1;
        Object replayedTarget;
        int shadowFrame = -1;
        Object shadowTrigger;
        boolean drawn;
        double minX;
        double minY;
        double minZ;
        double maxX;
        double maxY;
        double maxZ;
        double viewDistance;
        boolean[] inRange = new boolean[0];
        int occlusionGeneration = -1;
        boolean occluded;
        int lastDirtyTick = -UNSTABLE_WINDOW;
        int cooldownUntil = Integer.MIN_VALUE;

        Section(long key, Kind kind) {
            this.key = key;
            this.kind = kind;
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

        private Reference2ObjectOpenHashMap<RenderType, IdRouter> routers;

        VertexConsumer recorder(RenderType type) {
            if (entity && shaders) {
                //#if MC < 1.21.9
                type = IrisCompat.unwrap(type);
                //#endif
                if (routers == null) {
                    routers = new Reference2ObjectOpenHashMap<>();
                }
                IdRouter router = routers.get(type);
                if (router == null) {
                    router = new IdRouter(this, type);
                    routers.put(type, router);
                }
                return router;
            }
            //#if MC < 1.21.9
            if (tag >= 0) {
                type = IrisCompat.tag(type, tag++);
            }
            //#endif
            if (flag != null) {
                MovingLayer layer = recordingGroup.moving.computeIfAbsent(type, t -> new MovingLayer());
                layer.mark(flag, members.size());
                return layer.recorder;
            }
            VertexRecorder recorder = recordingGroup.layers.computeIfAbsent(type, t -> new VertexRecorder());
            recorder.mark(members.size());
            return recorder;
        }

        boolean[] inRange(Vec3 camera) {
            int count = members.size();
            if (inRange.length < count) {
                inRange = new boolean[count];
            }
            double distance = kind.limit(viewDistance);
            double limit = distance * distance;
            for (int i = 0; i < count; i++) {
                BlockPos pos = members.get(i).getBlockPos();
                double dx = pos.getX() + 0.5 - camera.x;
                double dy = pos.getY() + 0.5 - camera.y;
                double dz = pos.getZ() + 0.5 - camera.z;
                inRange[i] = dx * dx + dy * dy + dz * dz < limit;
            }
            return inRange;
        }
    }

    static final class Group {
        final int id;
        final Reference2ObjectLinkedOpenHashMap<RenderType, VertexRecorder> layers = new Reference2ObjectLinkedOpenHashMap<>();
        final Reference2ObjectLinkedOpenHashMap<RenderType, MovingLayer> moving = new Reference2ObjectLinkedOpenHashMap<>();

        Group(int id) {
            this.id = id;
        }
    }

    static final class MovingLayer {
        final VertexRecorder recorder = new VertexRecorder();
        final IntArrayList starts = new IntArrayList();
        final IntArrayList members = new IntArrayList();
        final List<Flag> flags = new ArrayList<>();
        final List<Matrix4f> poses = new ArrayList<>();
        final List<Matrix3f> normals = new ArrayList<>();

        void mark(Flag flag, int member) {
            if (flags.isEmpty() || flags.get(flags.size() - 1) != flag) {
                starts.add(recorder.data.size());
                members.add(member);
                flags.add(flag);
                poses.add(flag.pose);
                normals.add(flag.normal);
            }
        }

        void replay(VertexConsumer out, PoseStack.Pose pose, float ox, float oy, float oz, long gameTime, float partialTick, boolean[] included) {
            if (recorder.data.isEmpty()) {
                return;
            }
            for (int i = 0; i < flags.size(); i++) {
                if (included == null || included[members.getInt(i)]) {
                    flags.get(i).update(pose, ox, oy, oz, gameTime, partialTick);
                }
            }
            if (included == null) {
                recorder.replay(out, starts, poses, normals);
            } else {
                recorder.replay(out, starts, poses, normals, members, included);
            }
        }
    }

    static final class Flag {
        final Matrix4f pivot;
        final Matrix4f inverse;
        final long seed;
        final Matrix4f pose = new Matrix4f();
        final Matrix3f normal = new Matrix3f();
        private final Matrix4f motion = new Matrix4f();
        private final Matrix3f motionNormal = new Matrix3f();

        Flag(Matrix4f pivot, float angle, BlockPos pos) {
            this.pivot = pivot;
            this.inverse = new Matrix4f().rotationX(-angle).mul(new Matrix4f(pivot).invert());
            this.seed = pos.getX() * 7 + pos.getY() * 9 + pos.getZ() * 13;
        }

        float angle(long gameTime, float partialTick) {
            float phase = ((float) Math.floorMod(seed + gameTime, 100L) + partialTick) / 100.0F;
            return (-0.0125F + 0.01F * Mth.cos((float) (Math.PI * 2) * phase)) * (float) Math.PI;
        }

        void update(PoseStack.Pose base, float ox, float oy, float oz, long gameTime, float partialTick) {
            motion.set(pivot).rotateX(angle(gameTime, partialTick)).mul(inverse);
            motion.normal(motionNormal);
            pose.set(base.pose()).translate(ox, oy, oz).mul(motion);
            normal.set(base.normal()).mul(motionNormal);
        }
    }

    public boolean active(Kind kind) {
        return kind.bake() && (!shaderPack() || IrisCompat.available());
    }

    public static void gpu(boolean enabled) {
        SectionMesh.enabled = enabled;
    }

    public static int gpuDraws() {
        return SectionMesh.lastDraws;
    }

    public static long[] gpuUploads() {
        return new long[] {SectionMesh.builds, SectionMesh.uploads};
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isBaked(BlockEntity blockEntity) {
        Section section = ((Bakeable) blockEntity).voltum$section();
        return section != null && section.baked;
    }

    private boolean occluded(Section section) {
        if (!Occlusion.active() || !section.kind.occlusion() || Shaders.shadowPass()) {
            return false;
        }
        int generation = Occlusion.generation();
        if (section.occlusionGeneration == generation) {
            return section.occluded;
        }
        boolean hidden = true;
        boolean settled = true;
        for (BlockEntity member : section.members) {
            boolean memberHidden = section.kind.occluded(member);
            settled &= Occlusion.settled();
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
        for (Kind kind : Kind.ALL) {
            count += bakedCount(kind);
        }
        return count;
    }

    public int bakedCount(Kind kind) {
        int count = 0;
        for (Section section : sections[kind.ordinal()].values()) {
            if (section.baked) {
                count += section.members.size();
            }
        }
        return count;
    }

    private Section enter(BlockEntity blockEntity, boolean plain) {
        if (recording) {
            return null;
        }
        Kind kind = Kind.of(blockEntity);
        if (kind == null || !active(kind)) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != level) {
            clear();
            level = minecraft.level;
        }
        if (HeadAtlas.INSTANCE.getGeneration() != atlasGeneration) {
            clear(Kind.HEAD);
            atlasGeneration = HeadAtlas.INSTANCE.getGeneration();
        }
        if (blockEntity.getLevel() != level) {
            return null;
        }
        Section section = ((Bakeable) blockEntity).voltum$section();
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
            request(blockEntity, kind);
            return null;
        }
        return section;
    }

    private boolean outlinesChanged(Section section) {
        for (int i = 0; i < section.outlineMembers.size(); i++) {
            BlockEntity member = section.members.get(section.outlineMembers.getInt(i));
            if (Kind.outlineVisible(member.getBlockPos()) != section.outlines.getBoolean(i)) {
                markDirty(section);
                return true;
            }
        }
        return false;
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
        double distance = section.kind.limit(section.viewDistance);
        double limit = distance * distance;
        if (near >= limit) {
            return 0;
        }
        return far >= limit ? -1 : 1;
    }

    //#if MC >= 1.21.9
    public static final BlockEntityRenderState HIDDEN = new BlockEntityRenderState();
    //#if MC >= 26.3
    private static final Set<RenderType> SOLID_TEXT = Collections.newSetFromMap(new IdentityHashMap<>());

    public static boolean translucentPhase(RenderType type) {
        return type.hasBlending() && !type.forceSolidModelPhase() && !SOLID_TEXT.contains(type);
    }
    //#endif

    private boolean submittingLevel;

    public void beginSubmit() {
        submittingLevel = true;
    }

    public void endSubmit() {
        submittingLevel = false;
        //#if MC < 26.2
        SectionMesh.flush(false);
        //#endif
    }

    public void flush(boolean sorted) {
        SectionMesh.flush(sorted);
    }
    //#if MC >= 26.3

    public void prepareGpu() {
        SectionMesh.prepare();
    }

    public void draw(com.mojang.renderpearl.api.commands.RenderPass pass, boolean sorted, net.minecraft.client.renderer.oit.OitStage stage, boolean last) {
        SectionMesh.draw(pass, sorted, stage, last);
    }
    //#endif

    public static final class BakedState extends BlockEntityRenderState {
        final Section section;
        final long gameTime;
        final float partialTick;
        final boolean[] members;

        BakedState(Section section, BlockEntity trigger, float partialTick, boolean[] members) {
            this.section = section;
            this.members = members;
            this.blockPos = trigger.getBlockPos();
            this.gameTime = trigger.getLevel().getGameTime();
            this.partialTick = partialTick;
        }
    }

    public BlockEntityRenderState extract(BlockEntity blockEntity, float partialTick, Object crumbling) {
        Section section = enter(blockEntity, crumbling == null);
        if (section == null) {
            return null;
        }
        int pass = section.shaders && Shaders.shadowPass() ? frame * 2 + 1 : frame * 2;
        if (section.replayedFrame != pass) {
            if (outlinesChanged(section)) {
                return null;
            }
            section.replayedFrame = pass;
            Vec3 camera = Cameras.position();
            int range = range(section, camera);
            if (range != 0 && !occluded(section)) {
                return new BakedState(section, blockEntity, partialTick, range > 0 ? null : section.inRange(camera).clone());
            }
        }
        return HIDDEN;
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
        long gameTime = state.gameTime;
        float partialTick = state.partialTick;
        boolean[] members = state.members;
        if ((submittingLevel || section.shaders && Shaders.shadowPass()) && SectionMesh.queue(section, poseStack.last(), ox, oy, oz, gameTime, partialTick, members)) {
            return;
        }
        boolean iris = section.shaders && IrisCompat.available();
        boolean ids = iris && irisIds != null && IrisCompat.renderingLevel();
        if (iris) {
            IrisCompat.setRenderingBlockEntities(true);
        }
        try {
            boolean ordered = section.kind == Kind.BANNER;
            for (Group group : section.groups) {
                if (ids) {
                    IrisCompat.setBlockEntity(group.id);
                }
                int order = 0;
                for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                    VertexRecorder recorder = layer.getValue();
                    if (!recorder.data.isEmpty()) {
                        OrderedSubmitNodeCollector target = ordered ? out.order(order++) : out;
                        target.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> replay(recorder, pose, consumer, ox, oy, oz, members));
                    }
                }
                for (Map.Entry<RenderType, MovingLayer> layer : group.moving.entrySet()) {
                    MovingLayer moving = layer.getValue();
                    if (!moving.recorder.data.isEmpty()) {
                        OrderedSubmitNodeCollector target = ordered ? out.order(order++) : out;
                        target.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> moving.replay(consumer, pose, ox, oy, oz, gameTime, partialTick, members));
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
    public boolean render(BlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffers) {
        Section section = enter(blockEntity, buffers instanceof MultiBufferSource.BufferSource);
        if (section == null) {
            return false;
        }
        if (section.replayedFrame != frame || section.replayedTarget != buffers) {
            if (outlinesChanged(section)) {
                return false;
            }
            section.replayedFrame = frame;
            section.replayedTarget = buffers;
            Vec3 camera = Cameras.position();
            int range = range(section, camera);
            if (range < 0 && !occluded(section)) {
                boolean[] members = section.inRange(camera);
                if (!((buffers == Minecraft.getInstance().renderBuffers().bufferSource() || section.shaders && Shaders.shadowPass())
                        && queue(section, blockEntity, partialTick, poseStack.last(), members))) {
                    replay(section, blockEntity, partialTick, poseStack.last(), buffers, members);
                }
            } else if (range > 0 && !occluded(section) && !((buffers == Minecraft.getInstance().renderBuffers().bufferSource() || section.shaders && Shaders.shadowPass())
                    && queue(section, blockEntity, partialTick, poseStack.last(), null))) {
                replay(section, blockEntity, partialTick, poseStack.last(), buffers, null);
            }
        }
        return true;
    }

    private static boolean queue(Section section, BlockEntity trigger, float partialTick, PoseStack.Pose pose, boolean[] members) {
        BlockPos pos = trigger.getBlockPos();
        return SectionMesh.queue(section, pose, section.originX - pos.getX(), section.originY - pos.getY(), section.originZ - pos.getZ(),
                trigger.getLevel().getGameTime(), partialTick, members);
    }

    public void flush(boolean sorted) {
        SectionMesh.flush(sorted);
    }

    private void replay(Section section, BlockEntity trigger, float partialTick, PoseStack.Pose pose, MultiBufferSource buffers, boolean[] members) {
        BlockPos pos = trigger.getBlockPos();
        float ox = section.originX - pos.getX();
        float oy = section.originY - pos.getY();
        float oz = section.originZ - pos.getZ();
        long gameTime = trigger.getLevel().getGameTime();
        boolean iris = section.shaders && irisIds != null && IrisCompat.renderingLevel();
        boolean tagged = iris && section.kind == Kind.BANNER && IrisCompat.tagging();
        for (Group group : section.groups) {
            if (iris) {
                IrisCompat.setBlockEntity(group.id);
            }
            boolean grouped = tagged && IrisCompat.startGroup(buffers);
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                if (!layer.getValue().data.isEmpty()) {
                    RenderType type = iris ? IrisCompat.wrap(layer.getKey()) : layer.getKey();
                    replay(layer.getValue(), pose, buffers.getBuffer(type), ox, oy, oz, members);
                }
            }
            for (Map.Entry<RenderType, MovingLayer> layer : group.moving.entrySet()) {
                if (!layer.getValue().recorder.data.isEmpty()) {
                    RenderType type = iris ? IrisCompat.wrap(layer.getKey()) : layer.getKey();
                    layer.getValue().replay(buffers.getBuffer(type), pose, ox, oy, oz, gameTime, partialTick, members);
                }
            }
            if (grouped) {
                IrisCompat.endGroup(buffers);
            }
        }
        if (iris) {
            IrisCompat.setBlockEntity(0);
        }
    }
    //#endif

    private static void replay(VertexRecorder recorder, PoseStack.Pose pose, VertexConsumer out, float ox, float oy, float oz, boolean[] members) {
        Matrix4f matrix = pose.pose();
        boolean translation = (matrix.properties() & Matrix4fc.PROPERTY_TRANSLATION) != 0;
        if (members != null) {
            if (translation) {
                recorder.replay(out, members, null, null, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32());
            } else {
                recorder.replay(out, members, matrix, pose.normal(), ox, oy, oz);
            }
        } else if (translation) {
            recorder.replay(out, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32());
        } else {
            recorder.replay(out, matrix, pose.normal(), ox, oy, oz);
        }
    }

    public void beginFlag(PoseStack.Pose pose, ModelPart root) {
        Section section = recordingSection;
        if (section == null || section.kind != Kind.BANNER) {
            return;
        }
        //#if MC < 1.21.9
        if (section.shaders && IrisCompat.tagging()) {
            section.tag = 0;
        }
        //#endif
        if (!VoltumConfig.bannerWave) {
            return;
        }
        if (memberFlag == null) {
            ModelPart part = root.getChild("flag");
            PoseStack stack = new PoseStack();
            stack.last().pose().set(pose.pose());
            stack.last().normal().set(pose.normal());
            root.translateAndRotate(stack);
            float angle = part.xRot;
            part.xRot = 0.0F;
            part.translateAndRotate(stack);
            part.xRot = angle;
            memberFlag = new Flag(new Matrix4f(stack.last().pose()), angle, recordingMember.getBlockPos());
        }
        section.flag = memberFlag;
    }

    public void endFlag() {
        if (recordingSection != null) {
            recordingSection.flag = null;
            recordingSection.tag = -1;
        }
    }

    private int irisId(BlockState state) {
        return irisIds == null ? 0 : irisIds.getOrDefault(state, -1);
    }

    private void request(BlockEntity blockEntity, Kind kind) {
        Bakeable bakeable = (Bakeable) blockEntity;
        if (tick < bakeable.voltum$retryTick()) {
            return;
        }
        long key = SectionPos.asLong(blockEntity.getBlockPos());
        Section section = sections[kind.ordinal()].get(key);
        if (section != null && tick < section.cooldownUntil) {
            bakeable.voltum$setRetryTick(section.cooldownUntil);
            return;
        }
        if (!bakeable(blockEntity, kind)) {
            bakeable.voltum$setRetryTick(tick + RETRY_TICKS);
            return;
        }
        pending[kind.ordinal()].add(key);
    }

    public void beginFrame() {
        frame++;
        SectionMesh.beginFrame();
        Object2IntMap<BlockState> ids = shaderPack() && IrisCompat.available() ? IrisCompat.blockStateIds() : null;
        if (ids != irisIds) {
            clear();
            irisIds = ids;
        }
        if (level == null || level != Minecraft.getInstance().level) {
            for (LongLinkedOpenHashSet queue : pending) {
                queue.clear();
            }
            return;
        }
        int budget = REBUILDS_PER_FRAME;
        long deadline = System.nanoTime() + REBUILD_NANOS;
        for (Kind kind : Kind.ALL) {
            LongLinkedOpenHashSet queue = pending[kind.ordinal()];
            if (queue.isEmpty()) {
                continue;
            }
            if (!active(kind)) {
                queue.clear();
                continue;
            }
            Long2ObjectOpenHashMap<Section> map = sections[kind.ordinal()];
            while (!queue.isEmpty() && budget-- > 0) {
                long key = queue.removeFirstLong();
                Section section = map.get(key);
                if (section == null) {
                    section = new Section(key, kind);
                    map.put(key, section);
                }
                rebuild(section);
                if (System.nanoTime() > deadline) {
                    budget = 0;
                }
            }
        }
    }

    public int rebuilds(Kind kind) {
        return rebuilds[kind.ordinal()];
    }

    private void rebuild(Section section) {
        rebuilds[section.kind.ordinal()]++;
        unbake(section);
        Long2ObjectOpenHashMap<Section> map = sections[section.kind.ordinal()];
        LevelChunk chunk = level.getChunkSource().getChunk(SectionPos.x(section.key), SectionPos.z(section.key), false);
        if (chunk == null) {
            map.remove(section.key);
            return;
        }
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        Vec3 camera = Cameras.position();
        section.shaders = shaderPack();
        section.recordingGroup = section.group(0);
        recordingSection = section;
        //#if MC >= 1.21.9
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = camera;
        //#else
        MultiBufferSource recorder = section::recorder;
        //#endif
        int sectionY = SectionPos.y(section.key);
        double viewDistance = Double.MAX_VALUE;
        boolean signTextCulling = section.kind == Kind.SIGN && MoreCullingCompat.pauseSignTextCulling();
        recording = true;
        try {
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (Kind.of(blockEntity) != section.kind || SectionPos.blockToSectionCoord(blockEntity.getBlockPos().getY()) != sectionY) {
                    continue;
                }
                if (!bakeable(blockEntity, section.kind)) {
                    ((Bakeable) blockEntity).voltum$setRetryTick(tick + RETRY_TICKS);
                    continue;
                }
                BlockPos pos = blockEntity.getBlockPos();
                recordingMember = blockEntity;
                memberFlag = null;
                section.flag = null;
                //#if MC >= 1.21.9
                BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(blockEntity);
                if (renderer == null) {
                    continue;
                }
                BlockEntityRenderState state = renderer.createRenderState();
                renderer.extractRenderState(blockEntity, state, 0.0F, camera, null);
                int light = state.lightCoords;
                section.recordingGroup = section.group(irisId(blockEntity.getBlockState()));
                poseStack.pushPose();
                poseStack.translate(pos.getX() - section.originX, pos.getY() - section.originY, pos.getZ() - section.originZ);
                renderer.submit(state, poseStack, collector, cameraState);
                poseStack.popPose();
                //#else
                BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(blockEntity);
                if (renderer == null) {
                    continue;
                }
                int light = light(pos);
                section.recordingGroup = section.group(irisId(blockEntity.getBlockState()));
                poseStack.pushPose();
                poseStack.translate(pos.getX() - section.originX, pos.getY() - section.originY, pos.getZ() - section.originZ);
                //#if MC >= 1.21.5
                renderer.render(blockEntity, 0.0F, poseStack, recorder, light, OverlayTexture.NO_OVERLAY, camera);
                //#else
                renderer.render(blockEntity, 0.0F, poseStack, recorder, light, OverlayTexture.NO_OVERLAY);
                //#endif
                poseStack.popPose();
                //#endif
                section.flag = null;
                if (blockEntity instanceof SignBlockEntity sign && Kind.outlineDependsOnCamera(sign)) {
                    section.outlineMembers.add(section.members.size());
                    section.outlines.add(Kind.outlineVisible(pos));
                }
                section.members.add(blockEntity);
                section.states.add(blockEntity.getBlockState());
                section.firsts.add(section.kind.first(blockEntity));
                section.seconds.add(section.kind.second(blockEntity));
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
            Voltum.LOGGER.warn("Could not bake the {} of a section, they are drawn the normal way", section.kind.name().toLowerCase(Locale.ROOT), e);
            unbake(section);
            section.cooldownUntil = Integer.MAX_VALUE;
            return;
        } finally {
            recording = false;
            recordingSection = null;
            recordingMember = null;
            memberFlag = null;
            section.flag = null;
            section.tag = -1;
            if (signTextCulling) {
                MoreCullingCompat.resumeSignTextCulling();
            }
        }
        if (section.members.isEmpty()) {
            map.remove(section.key);
            return;
        }
        section.viewDistance = viewDistance;
        section.baked = true;
        for (BlockEntity member : section.members) {
            ((Bakeable) member).voltum$setSection(section);
        }
    }

    private boolean bakeable(BlockEntity blockEntity, Kind kind) {
        if (blockEntity.isRemoved() || blockEntity.getLevel() != level) {
            return false;
        }
        BlockState state = blockEntity.getBlockState();
        if (!kind.valid(blockEntity, state)) {
            return false;
        }
        if (kind == Kind.HEAD) {
            SkullBlockEntity skull = (SkullBlockEntity) blockEntity;
            if (skull.getAnimation(0.0F) != skull.getAnimation(1.0F)) {
                return false;
            }
            if (((AbstractSkullBlock) state.getBlock()).getType() == SkullBlock.Types.PLAYER) {
                ResolvableProfile owner = skull.getOwnerProfile();
                if (owner != null) {
                    RenderType type = HeadRendering.playerRenderType(owner);
                    if (type == null || !HeadAtlas.INSTANCE.ready(type)) {
                        return false;
                    }
                }
            }
        }
        //#if MC >= 26.2
        return !level.destructionProgress().containsKey(blockEntity.getBlockPos().asLong());
        //#else
        return !((LevelRendererAccessor) Minecraft.getInstance().levelRenderer).fh$destructionProgress().containsKey(blockEntity.getBlockPos().asLong());
        //#endif
    }

    private boolean unchanged(Section section, int i) {
        BlockEntity member = section.members.get(i);
        if (member.isRemoved() || member.getBlockState() != section.states.get(i) || section.kind.first(member) != section.firsts.get(i)
                || section.kind.second(member) != section.seconds.get(i) || light(member.getBlockPos()) != section.lights.getInt(i)) {
            return false;
        }
        if (section.kind == Kind.HEAD) {
            SkullBlockEntity skull = (SkullBlockEntity) member;
            if (skull.getAnimation(0.0F) != skull.getAnimation(1.0F)) {
                return false;
            }
        }
        //#if MC >= 26.2
        return !level.destructionProgress().containsKey(member.getBlockPos().asLong());
        //#else
        return !((LevelRendererAccessor) Minecraft.getInstance().levelRenderer).fh$destructionProgress().containsKey(member.getBlockPos().asLong());
        //#endif
    }

    private void unbake(Section section) {
        for (BlockEntity member : section.members) {
            if (((Bakeable) member).voltum$section() == section) {
                ((Bakeable) member).voltum$setSection(null);
            }
        }
        section.members.clear();
        section.states.clear();
        section.firsts.clear();
        section.seconds.clear();
        section.lights.clear();
        section.outlineMembers.clear();
        section.outlines.clear();
        section.groups.clear();
        section.recordingGroup = null;
        section.flag = null;
        section.occlusionGeneration = -1;
        section.baked = false;
        if (section.mesh != null) {
            section.mesh.close();
        }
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
        Occlusion.blocksChanged(x, y, z);
        long key = SectionPos.asLong(x, y, z);
        for (Long2ObjectOpenHashMap<Section> map : sections) {
            if (!map.isEmpty()) {
                Section section = map.get(key);
                if (section != null) {
                    markDirty(section);
                }
            }
        }
    }

    public void changed(BlockEntity blockEntity) {
        ((Bakeable) blockEntity).voltum$setRetryTick(0);
        Section section = ((Bakeable) blockEntity).voltum$section();
        if (section != null) {
            markDirty(section);
        }
    }

    public void tick() {
        tick++;
        if (tick % CHECK_INTERVAL != 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (level != minecraft.level) {
            clear();
            return;
        }
        boolean filtering = minecraft.isTextFilteringEnabled();
        boolean unicode = minecraft.options.forceUnicodeFont().get();
        if (filtering != textFiltering || unicode != unicodeFont) {
            textFiltering = filtering;
            unicodeFont = unicode;
            clear(Kind.SIGN);
        }
        for (Long2ObjectOpenHashMap<Section> map : sections) {
            if (map.isEmpty()) {
                continue;
            }
            for (Section section : map.values()) {
                if (!section.baked) {
                    continue;
                }
                for (int i = 0; i < section.members.size(); i++) {
                    if (!unchanged(section, i)) {
                        markDirty(section);
                        break;
                    }
                }
            }
            map.values().removeIf(section -> !section.baked && section.cooldownUntil < tick);
        }
    }

    public void clear() {
        for (Kind kind : Kind.ALL) {
            clear(kind);
        }
    }

    public void clear(Kind kind) {
        Long2ObjectOpenHashMap<Section> map = sections[kind.ordinal()];
        for (Section section : map.values()) {
            unbake(section);
        }
        map.clear();
        pending[kind.ordinal()].clear();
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
    final SubmitNodeCollector collector = (SubmitNodeCollector) Proxy.newProxyInstance(BakedBlocks.class.getClassLoader(),
            new Class<?>[] {SubmitNodeCollector.class}, recordingHandler());

    void record(Section section, Runnable action) {
        recordingSection = section;
        recording = true;
        try {
            action.run();
        } finally {
            recording = false;
            recordingSection = null;
        }
    }

    private Section section() {
        Section section = recordingSection;
        if (section == null) {
            throw new IllegalStateException("block entity recorded outside a section");
        }
        return section;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private InvocationHandler recordingHandler() {
        return (proxy, method, args) -> {
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            return switch (method.getName()) {
                case "order" -> proxy;
                case "submitModel" -> {
                    Section section = section();
                    Model model = (Model) args[0];
                    model.setupAnim(args[1]);
                    boolean flag = model instanceof BannerFlagModel;
                    if (flag) {
                        beginFlag(((PoseStack) args[2]).last(), model.root());
                    }
                    VertexConsumer consumer = section.recorder((RenderType) args[3]);
                    int tint = (int) args[6];
                    //#if MC >= 26.3
                    if (args[7] instanceof UvMapping uv) {
                        consumer = uv.wrap(consumer);
                    }
                    //#else
                    if (args[7] instanceof TextureAtlasSprite sprite) {
                        consumer = sprite.wrap(consumer);
                    }
                    //#endif
                    model.renderToBuffer((PoseStack) args[2], consumer, (int) args[4], (int) args[5], tint);
                    if (flag) {
                        endFlag();
                    }
                    yield null;
                }
                //#if MC < 26.2
                case "submitModelPart" -> {
                    MultiBufferSource buffers = section()::recorder;
                    RenderType type = (RenderType) args[2];
                    TextureAtlasSprite sprite = (TextureAtlasSprite) args[5];
                    //#if MC >= 26.1
                    VertexConsumer consumer = (boolean) args[7] ? ItemFeatureRenderer.getFoilBuffer(buffers, type, (boolean) args[6], true) : buffers.getBuffer(type);
                    //#else
                    VertexConsumer consumer = (boolean) args[7] ? ItemRenderer.getFoilBuffer(buffers, type, (boolean) args[6], true) : buffers.getBuffer(type);
                    //#endif
                    if (sprite != null) {
                        consumer = sprite.wrap(consumer);
                    }
                    ((ModelPart) args[0]).render((PoseStack) args[1], consumer, (int) args[3], (int) args[4], (int) args[8]);
                    yield null;
                }
                //#endif
                case "submitItem" -> {
                    //#if MC >= 26.1
                    recordItem(section(), ((PoseStack) args[0]).last(), (ItemDisplayContext) args[1], (int) args[2], (int) args[3], (int[]) args[5], args[6],
                            (ItemStackRenderState.FoilType) args[7]);
                    //#else
                    ItemRenderer.renderItem((ItemDisplayContext) args[1], (PoseStack) args[0], section()::recorder, (int) args[2], (int) args[3], (int[]) args[5],
                            (List) args[6], (RenderType) args[7], (ItemStackRenderState.FoilType) args[8]);
                    //#endif
                    yield null;
                }
                case "submitCustomGeometry" -> {
                    VertexConsumer recorder = section().recorder((RenderType) args[1]);
                    ((SubmitNodeCollector.CustomGeometryRenderer) args[2]).render(((PoseStack) args[0]).last(), recorder);
                    yield null;
                }
                case "submitText" -> {
                    recordText(section(), new Matrix4f(((PoseStack) args[0]).last().pose()), (float) args[1], (float) args[2], (FormattedCharSequence) args[3],
                            (boolean) args[4], (Font.DisplayMode) args[5], (int) args[6], (int) args[7], (int) args[8], (int) args[9]);
                    yield null;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "Voltum bake collector";
                default -> throw new IllegalStateException("block entity renderer submitted " + method.getName());
            };
        };
    }

    //#if MC >= 26.1
    @SuppressWarnings("unchecked")
    private static void recordItem(Section section, PoseStack.Pose pose, ItemDisplayContext context, int light, int overlay, int[] tints, Object quadList,
                                   ItemStackRenderState.FoilType foil) {
        QuadInstance instance = new QuadInstance();
        instance.setLightCoords(light);
        instance.setOverlayCoords(overlay);
        PoseStack.Pose decal = null;
        if (foil == ItemStackRenderState.FoilType.SPECIAL) {
            decal = pose.copy();
            if (context == ItemDisplayContext.GUI) {
                MatrixUtil.mulComponentWise(decal.pose(), 0.5F);
            } else if (context.firstPerson()) {
                MatrixUtil.mulComponentWise(decal.pose(), 0.75F);
            }
        }
        //#if MC >= 26.3
        for (BakedQuad quad : ((ItemQuads) quadList).all()) {
            BakedQuad.MaterialInfo material = quad.materialInfo();
            RenderType type = switch (foil) {
                case NONE -> material.itemRenderType();
                case STANDARD -> material.itemGlintRenderType();
                case SPECIAL -> material.itemGlintSpecialRenderType();
            };
            instance.setColor(tint(tints, material));
            if (foil == ItemStackRenderState.FoilType.SPECIAL) {
                section.recorder(type).putBakedQuadWithGlint(pose, quad, instance, decal);
            } else {
                section.recorder(type).putBakedQuad(pose, quad, instance);
            }
        }
        //#elif MC >= 26.2
        List<BakedQuad> quads = (List<BakedQuad>) quadList;
        for (BakedQuad quad : quads) {
            BakedQuad.MaterialInfo material = quad.materialInfo();
            instance.setColor(tint(tints, material));
            section.recorder(material.itemRenderType()).putBakedQuad(pose, quad, instance);
        }
        if (foil != ItemStackRenderState.FoilType.NONE) {
            for (BakedQuad quad : quads) {
                RenderType type = quad.materialInfo().itemRenderType();
                boolean translucent = Minecraft.getInstance().gameRenderer.gameRenderState().useShaderTransparency() && type.outputTarget() == OutputTarget.ITEM_ENTITY_TARGET;
                VertexConsumer consumer = section.recorder(translucent ? RenderTypes.glintTranslucent() : RenderTypes.glint());
                if (decal != null) {
                    consumer = new SheetedDecalTextureGenerator(consumer, decal, 0.0078125F);
                }
                consumer.putBakedQuad(pose, quad, instance);
            }
        }
        //#else
        for (BakedQuad quad : (List<BakedQuad>) quadList) {
            BakedQuad.MaterialInfo material = quad.materialInfo();
            RenderType type = material.itemRenderType();
            instance.setColor(tint(tints, material));
            if (foil != ItemStackRenderState.FoilType.NONE) {
                VertexConsumer consumer = section.recorder(ItemFeatureRenderer.getFoilRenderType(type, true));
                if (decal != null) {
                    consumer = new SheetedDecalTextureGenerator(consumer, decal, 0.0078125F);
                }
                consumer.putBakedQuad(pose, quad, instance);
            }
            section.recorder(type).putBakedQuad(pose, quad, instance);
        }
        //#endif
    }

    private static int tint(int[] tints, BakedQuad.MaterialInfo material) {
        int layer = material.tintIndex();
        return material.isTinted() && layer >= 0 && layer < tints.length ? tints[layer] : -1;
    }
    //#endif

    private static void recordText(Section section, Matrix4f pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode,
                                   int light, int color, int background, int outline) {
        Font font = Minecraft.getInstance().font;
        //#if MC >= 26.2
        TextRecorder glyphs = new TextRecorder(section, pose, light, mode, (color >>> 24) == 255 && (background >>> 24) == 0);
        if (outline == 0) {
            font.prepareText(text, x, y, color, shadow, false, background).visit(glyphs);
        } else {
            glyphs.mode = Font.DisplayMode.NORMAL;
            font.prepare8xTextOutline(text, x, y, outline).visit(glyphs);
            glyphs.mode = Font.DisplayMode.POLYGON_OFFSET;
            font.prepareText(text, x, y, color, false, false, 0).visit(glyphs);
        }
        //#else
        MultiBufferSource buffers = section::recorder;
        if (outline == 0) {
            font.drawInBatch(text, x, y, color, shadow, pose, buffers, mode, background, light);
        } else {
            font.drawInBatch8xOutline(text, x, y, color, outline, pose, buffers, light);
        }
        //#endif
    }

    //#if MC >= 26.2
    private static final class TextRecorder implements Font.GlyphVisitor {
        private final Section section;
        private final Matrix4f pose;
        private final int light;
        private final boolean solid;
        Font.DisplayMode mode;

        TextRecorder(Section section, Matrix4f pose, int light, Font.DisplayMode mode, boolean solid) {
            this.section = section;
            this.pose = pose;
            this.light = light;
            this.mode = mode;
            this.solid = solid;
        }

        @Override
        public void acceptRenderable(TextRenderable renderable) {
            RenderType type = renderable.renderType(mode);
            //#if MC >= 26.3
            if (solid) {
                SOLID_TEXT.add(type);
            }
            //#endif
            renderable.render(pose, section.recorder(type), light, false);
        }
    }
    //#endif
    //#endif

    private boolean shaderPack() {
        return Shaders.active();
    }
}
