package voltum.bake;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
//#if MC < 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.DisplayEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.Rotations;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import voltum.Voltum;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import voltum.render.Cameras;
import voltum.render.IrisCompat;
import voltum.render.Occlusion;
import voltum.render.Shaders;
import voltum.render.VertexRecorder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
//#if MC >= 1.21.9
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.CameraRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.CameraRenderState;
//#endif
//#if MC >= 26.3
import net.minecraft.client.renderer.entity.state.CushionRenderState;
import net.minecraft.world.entity.decoration.Cushion;
//#endif

public final class BakedEntities {

    public static final BakedEntities INSTANCE = new BakedEntities();

    private static final int STABLE_TICKS = 20;
    private static final int REJECT_TICKS = 100;
    private static final int CALM_TICKS = 600;
    private static final int MAX_STRIKES = 5;
    private static final int REBUILDS_PER_FRAME = 8;
    private static final long MIN_REBUILD_NANOS = 500000L;
    private static final double STAND_MARGIN = 0.75;
    private static final double MARGIN = 0.0625;
    private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();
    private static final boolean[] NONE = new boolean[0];
    private static final Optional<Boolean> FOUND = Optional.of(Boolean.TRUE);
    private static final byte SEE_THROUGH = 2;
    private static final int TURN = 6;
    private static final Display.BillboardConstraints[] CONSTRAINTS = Display.BillboardConstraints.values();

    public static boolean unrotated;
    public static boolean billboardBake = true;

    private final Long2ObjectOpenHashMap<BakedBlocks.Section> sections = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<BakedBlocks.Section> billboards = new Long2ObjectOpenHashMap<>();
    private final Quaternionf turn = new Quaternionf();
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final Reference2ObjectOpenHashMap<Entity, Member> members = new Reference2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<List<Entity>> tracked = new Long2ObjectOpenHashMap<>();
    private PoseStack poseStack = new PoseStack();
    private ClientLevel level;
    private int atlasGeneration;
    private int tick;
    private int frame;
    private int rebuilds;
    private int occludedSections;
    private final int[] drawStats = new int[4];
    private final float[] bounds = new float[6];
    private boolean shaders;
    private Frustum frustum;

    private static final class Member {
        long fingerprint;
        int light;
        int stableSince;
        int rejectedUntil = Integer.MIN_VALUE;
        int strikes;
        int lastChange = -CALM_TICKS;
        BakedBlocks.Section section;

        int stableTicks() {
            return STABLE_TICKS << Math.max(0, strikes - 1);
        }
    }

    private BakedEntities() {
    }

    public static boolean enabled() {
        return VoltumConfig.entitiesEnabled && (VoltumConfig.standBake || cushions() || VoltumConfig.blockDisplayBake || VoltumConfig.textDisplayBake) && (!Shaders.active() || IrisCompat.entityPhase());
    }

    private static boolean cushions() {
        //#if MC >= 26.3
        return VoltumConfig.cushionBake;
        //#else
        return false;
        //#endif
    }

    private static boolean bakes(Entity entity) {
        if (entity instanceof ArmorStand) {
            return VoltumConfig.standBake;
        }
        if (entity instanceof Display.BlockDisplay) {
            return VoltumConfig.blockDisplayBake;
        }
        if (entity instanceof Display.TextDisplay) {
            return VoltumConfig.textDisplayBake && !Shaders.active();
        }
        //#if MC >= 26.3
        if (entity instanceof Cushion) {
            return VoltumConfig.cushionBake;
        }
        //#endif
        return false;
    }

    public int bakedCount() {
        return bakedCount(Entity.class);
    }

    public int bakedCount(Class<? extends Entity> type) {
        int count = 0;
        for (var entry : members.reference2ObjectEntrySet()) {
            Member member = entry.getValue();
            if (member.section != null && member.section.baked && type.isInstance(entry.getKey())) {
                count++;
            }
        }
        return count;
    }

    public int occludedSections() {
        return occludedSections;
    }

    public int[] drawStats() {
        return drawStats.clone();
    }

    public static void flushSolid() {
        SectionMesh.flush(false);
    }

    public int rebuilds() {
        return rebuilds;
    }

    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != level) {
            clear();
            level = minecraft.level;
        }
        if (level == null) {
            return;
        }
        if (!enabled()) {
            if (!members.isEmpty() || !sections.isEmpty() || !billboards.isEmpty()) {
                clear();
            }
            return;
        }
        if (Shaders.active() != shaders) {
            clear();
            shaders = Shaders.active();
        }
        if (HeadAtlas.INSTANCE.getGeneration() != atlasGeneration) {
            atlasGeneration = HeadAtlas.INSTANCE.getGeneration();
            for (BakedBlocks.Section section : sections.values()) {
                pending.add(section.key);
            }
            for (BakedBlocks.Section section : billboards.values()) {
                pending.add(section.key);
            }
        }
        tick++;
        for (List<Entity> list : tracked.values()) {
            list.clear();
        }
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        for (Entity entity : level.entitiesForRendering()) {
            if (!bakes(entity)) {
                continue;
            }
            long key = SectionPos.asLong(entity.blockPosition());
            tracked.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
            Member member = members.get(entity);
            boolean created = member == null;
            if (created) {
                member = new Member();
                member.stableSince = tick;
                members.put(entity, member);
            }
            long fingerprint = fingerprint(entity, dispatcher);
            boolean changed = fingerprint != member.fingerprint;
            if (created || changed || (tick + entity.getId() & 3) == 0) {
                int light = dispatcher.getPackedLightCoords(entity, 1.0F);
                changed |= light != member.light;
                member.light = light;
            }
            if (changed) {
                member.fingerprint = fingerprint;
                member.stableSince = tick;
                if (member.section != null) {
                    member.strikes = tick - member.lastChange > CALM_TICKS ? 0 : Math.min(member.strikes + 1, MAX_STRIKES);
                    member.lastChange = tick;
                    unbake(member.section);
                }
            } else if (member.section == null && tick - member.stableSince >= member.stableTicks() && tick >= member.rejectedUntil && candidate(entity, dispatcher)
                    && joins(entity, member, dispatcher, key)) {
                pending.add(key);
            }
        }
        var iterator = members.reference2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Entity entity = entry.getKey();
            if (entity.isRemoved() || entity.level() != level) {
                if (entry.getValue().section != null) {
                    unbake(entry.getValue().section);
                }
                iterator.remove();
            }
        }
        tracked.values().removeIf(List::isEmpty);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean joins(Entity entity, Member member, EntityRenderDispatcher dispatcher, long key) {
        BakedBlocks.Section section = (billboard(entity) ? billboards : sections).get(key);
        if (section == null || !section.baked) {
            return true;
        }
        try {
            EntityRenderer renderer = dispatcher.getRenderer(entity);
            if (bakeable(entity, renderer.createRenderState(entity, 1.0F))) {
                return true;
            }
            member.rejectedUntil = tick + REJECT_TICKS;
        } catch (RuntimeException e) {
            member.rejectedUntil = Integer.MAX_VALUE;
        }
        return false;
    }

    public void beginFrame() {
        frame++;
        int budget = REBUILDS_PER_FRAME;
        long deadline = Math.max(BakedBlocks.INSTANCE.bakeDeadline(), System.nanoTime() + MIN_REBUILD_NANOS);
        while (budget-- > 0 && !pending.isEmpty()) {
            rebuild(pending.removeFirstLong());
            if (System.nanoTime() > deadline) {
                break;
            }
        }
    }

    public boolean isBaked(Entity entity) {
        return baked(entity) != null;
    }

    private BakedBlocks.Section baked(Entity entity) {
        Member member = members.get(entity);
        return member == null || member.section == null || !member.section.baked ? null : member.section;
    }

    private static boolean hitboxes() {
        //#if MC >= 1.21.9
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES) && !minecraft.showOnlyReducedInfo();
        //#else
        return Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes();
        //#endif
    }

    public int cull(Entity entity, Frustum frustum) {
        BakedBlocks.Section section = baked(entity);
        if (section == null) {
            return 0;
        }
        if (!Shaders.shadowPass()) {
            this.frustum = frustum;
            if (section.replayedFrame != frame) {
                section.replayedFrame = frame;
                section.drawn = !hitboxes();
            }
            return section.drawn ? 1 : 0;
        }
        if (!section.shaders || section.mesh == null) {
            return 0;
        }
        if (section.shadowFrame == frame) {
            return 1;
        }
        section.shadowFrame = frame;
        if (frustum != null && !frustum.isVisible(box(section))) {
            return 1;
        }
        section.shadowTrigger = entity;
        return 2;
    }

    private static AABB box(BakedBlocks.Section section) {
        AABB box = section.bounds;
        if (box == null) {
            box = section.bounds = new AABB(section.minX, section.minY, section.minZ, section.maxX, section.maxY, section.maxZ);
        }
        return box;
    }

    private BakedBlocks.Section shadowSection(Entity entity) {
        if (!Shaders.shadowPass()) {
            return null;
        }
        BakedBlocks.Section section = baked(entity);
        if (section == null || section.shadowTrigger != entity) {
            return null;
        }
        section.shadowTrigger = null;
        return section;
    }

    private static boolean[] mask(BakedBlocks.Section section, Vec3 camera) {
        List<Entity> entities = section.entities;
        int count = entities.size();
        if (section.inRange.length < count) {
            section.inRange = new boolean[count];
        }
        boolean[] mask = section.inRange;
        boolean all = true;
        boolean any = false;
        for (int i = 0; i < count; i++) {
            boolean in = entities.get(i).shouldRender(camera.x, camera.y, camera.z);
            mask[i] = in;
            all &= in;
            any |= in;
        }
        return all ? null : any ? mask : NONE;
    }

    private boolean occluded(BakedBlocks.Section section) {
        if (!VoltumConfig.entityOcclusionActive() || !Occlusion.active()) {
            return false;
        }
        int generation = Occlusion.generation();
        if (section.occlusionGeneration == generation) {
            return section.occluded;
        }
        boolean hidden = Occlusion.sectionHidden(section.minX, section.minY, section.minZ, section.maxX, section.maxY, section.maxZ);
        if (Occlusion.settled()) {
            section.occlusionGeneration = generation;
            section.occluded = hidden;
        }
        return hidden;
    }

    //#if MC >= 1.21.9
    public void draw(PoseStack poseStack, SubmitNodeCollector out) {
    //#else
    public void draw(PoseStack poseStack, MultiBufferSource buffers) {
    //#endif
        if (sections.isEmpty() && billboards.isEmpty() || level == null) {
            return;
        }
        Vec3 camera = Cameras.position();
        float yRot = Cameras.yRot();
        float xRot = Cameras.xRot();
        long gameTime = level.getGameTime();
        int occluded = 0;
        int[] stats = drawStats;
        java.util.Arrays.fill(stats, 0);
        for (Long2ObjectOpenHashMap<BakedBlocks.Section> map : List.of(billboards, sections)) {
            for (BakedBlocks.Section section : map.values()) {
                stats[0]++;
                if (!section.baked || section.replayedFrame != frame || !section.drawn) {
                    continue;
                }
                stats[1]++;
                if (frustum != null && !frustum.isVisible(box(section))) {
                    continue;
                }
                stats[2]++;
                if (occluded(section)) {
                    occluded++;
                    continue;
                }
                boolean[] mask = mask(section, camera);
                if (mask == NONE) {
                    continue;
                }
                stats[3]++;
                poseStack.pushPose();
                poseStack.translate(section.originX - camera.x, section.originY - camera.y, section.originZ - camera.z);
                if (section.billboards) {
                    turn(section, poseStack.last(), yRot, xRot);
                    //#if MC >= 1.21.9
                    submitTurned(section, poseStack, out, mask);
                    //#else
                    replayTurned(section, buffers, mask);
                    //#endif
                } else if (!SectionMesh.queue(section, poseStack.last(), 0.0F, 0.0F, 0.0F, gameTime, 0.0F, mask)) {
                    //#if MC >= 1.21.9
                    submit(section, poseStack, out, 0.0F, 0.0F, 0.0F, mask);
                    //#else
                    replay(section, poseStack.last(), buffers, 0.0F, 0.0F, 0.0F, mask);
                    //#endif
                }
                poseStack.popPose();
            }
        }
        occludedSections = occluded;
    }

    //#if MC >= 1.21.9
    public static final class BakedState extends EntityRenderState {
        final BakedBlocks.Section section;

        BakedState(BakedBlocks.Section section, Entity trigger) {
            this.section = section;
            this.x = trigger.getX();
            this.y = trigger.getY();
            this.z = trigger.getZ();
        }
    }

    public EntityRenderState extract(Entity entity) {
        BakedBlocks.Section section = shadowSection(entity);
        return section == null ? null : new BakedState(section, entity);
    }

    public boolean submit(EntityRenderState state, double dx, double dy, double dz, PoseStack poseStack, SubmitNodeCollector out) {
        if (!(state instanceof BakedState baked)) {
            return false;
        }
        BakedBlocks.Section section = baked.section;
        if (!section.baked) {
            return true;
        }
        boolean[] mask = mask(section, Cameras.position());
        if (mask == NONE) {
            return true;
        }
        poseStack.pushPose();
        poseStack.translate(dx, dy, dz);
        float ox = (float) (section.originX - baked.x);
        float oy = (float) (section.originY - baked.y);
        float oz = (float) (section.originZ - baked.z);
        if (!SectionMesh.queue(section, poseStack.last(), ox, oy, oz, level.getGameTime(), 0.0F, mask)) {
            submit(section, poseStack, out, ox, oy, oz, mask);
        }
        poseStack.popPose();
        return true;
    }

    private static void submit(BakedBlocks.Section section, PoseStack poseStack, SubmitNodeCollector out, float ox, float oy, float oz, boolean[] mask) {
        boolean[] members = mask == null ? null : mask.clone();
        for (BakedBlocks.Group group : section.groups) {
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    out.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> replay(recorder, pose, consumer, ox, oy, oz, members));
                }
            }
        }
    }

    private static void submitTurned(BakedBlocks.Section section, PoseStack poseStack, SubmitNodeCollector out, boolean[] mask) {
        boolean[] members = mask == null ? null : mask.clone();
        Matrix4f[] poses = section.turnPoses;
        Matrix3f[] normals = section.turnNormals;
        for (BakedBlocks.Group group : section.groups) {
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    out.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> recorder.replay(consumer, members, poses, normals));
                }
            }
        }
    }
    //#else
    private static void replayTurned(BakedBlocks.Section section, MultiBufferSource buffers, boolean[] mask) {
        for (BakedBlocks.Group group : section.groups) {
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    recorder.replay(buffers.getBuffer(layer.getKey()), mask, section.turnPoses, section.turnNormals);
                }
            }
        }
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endLastBatch();
        }
    }

    public boolean renderShadow(Entity entity, double dx, double dy, double dz, PoseStack poseStack, MultiBufferSource buffers) {
        BakedBlocks.Section section = shadowSection(entity);
        if (section == null) {
            return false;
        }
        boolean[] mask = mask(section, Cameras.position());
        if (mask == NONE) {
            return true;
        }
        poseStack.pushPose();
        poseStack.translate(dx, dy, dz);
        float ox = (float) (section.originX - entity.getX());
        float oy = (float) (section.originY - entity.getY());
        float oz = (float) (section.originZ - entity.getZ());
        if (SectionMesh.queue(section, poseStack.last(), ox, oy, oz, level.getGameTime(), 0.0F, mask)) {
            SectionMesh.insideEntities = true;
            try {
                SectionMesh.flush(false);
                SectionMesh.flush(true);
            } finally {
                SectionMesh.insideEntities = false;
            }
        } else {
            replay(section, poseStack.last(), buffers, ox, oy, oz, mask);
        }
        poseStack.popPose();
        return true;
    }

    private static void replay(BakedBlocks.Section section, PoseStack.Pose pose, MultiBufferSource buffers, float ox, float oy, float oz, boolean[] mask) {
        for (BakedBlocks.Group group : section.groups) {
            if (section.shaders) {
                IrisCompat.setIds(group.id);
            }
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    replay(recorder, pose, buffers.getBuffer(layer.getKey()), ox, oy, oz, mask);
                }
            }
        }
        if (section.shaders) {
            IrisCompat.resetIds(true);
        }
    }
    //#endif

    private void turn(BakedBlocks.Section section, PoseStack.Pose pose, float cameraYRot, float cameraXRot) {
        float[] turns = section.turns;
        Matrix4f[] poses = section.turnPoses;
        Matrix3f[] normals = section.turnNormals;
        for (int i = 0, n = poses.length; i < n; i++) {
            int at = i * TURN;
            float yRot = turns[at + 3];
            float xRot = turns[at + 4];
            switch (CONSTRAINTS[(int) turns[at + 5]]) {
                case VERTICAL -> yRot = cameraYRot - 180.0F;
                case HORIZONTAL -> xRot = -cameraXRot;
                case CENTER -> {
                    yRot = cameraYRot - 180.0F;
                    xRot = -cameraXRot;
                }
                default -> {
                }
            }
            turn.rotationYXZ((float) (-Math.PI / 180.0) * yRot, (float) (Math.PI / 180.0) * xRot, 0.0F);
            float x = turns[at];
            float y = turns[at + 1];
            float z = turns[at + 2];
            poses[i].set(pose.pose()).translate(x, y, z).rotate(turn).translate(-x, -y, -z);
            normals[i].set(pose.normal()).rotate(turn);
        }
    }

    private static void replay(VertexRecorder recorder, PoseStack.Pose pose, VertexConsumer out, float ox, float oy, float oz, boolean[] mask) {
        Matrix4f matrix = pose.pose();
        boolean translation = (matrix.properties() & Matrix4fc.PROPERTY_TRANSLATION) != 0;
        if (mask != null) {
            if (translation) {
                recorder.replay(out, mask, null, null, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32());
            } else {
                recorder.replay(out, mask, matrix, pose.normal(), ox, oy, oz);
            }
        } else if (translation) {
            recorder.replay(out, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32());
        } else {
            recorder.replay(out, matrix, pose.normal(), ox, oy, oz);
        }
    }

    private static boolean nameShown(Entity entity, EntityRenderDispatcher dispatcher) {
        return entity.hasCustomName() && (entity.isCustomNameVisible() || entity == dispatcher.crosshairPickEntity);
    }

    private static boolean candidate(Entity entity, EntityRenderDispatcher dispatcher) {
        if (nameShown(entity, dispatcher) || entity.isCurrentlyGlowing() || entity.displayFireAnimation() || entity.isPassenger()) {
            return false;
        }
        if (entity instanceof ArmorStand stand) {
            return !stand.isFullyFrozen() && stand.hurtTime == 0 && stand.level().getGameTime() - stand.lastHit > 10 && !stand.isVehicle();
        }
        if (entity instanceof Display display) {
            return display(display);
        }
        return true;
    }

    private static boolean display(Display display) {
        Display.RenderState state = display.renderState();
        if (state == null || state.billboardConstraints() != Display.BillboardConstraints.FIXED && (!billboardBake || Shaders.active()) || shadow(display, state)) {
            return false;
        }
        if (display instanceof Display.TextDisplay text) {
            Display.TextDisplay.TextRenderState textState = text.textRenderState();
            return textState != null && (textState.flags() & SEE_THROUGH) == 0
                    //#if MC >= 26.4
                    && textState.text().<Boolean>visitUnbounded((style, string) -> style.isObfuscated() ? FOUND : Optional.empty(), Style.EMPTY).isEmpty();
                    //#else
                    && textState.text().<Boolean>visit((style, string) -> style.isObfuscated() ? FOUND : Optional.empty(), Style.EMPTY).isEmpty();
                    //#endif
        }
        return true;
    }

    private static boolean billboard(Entity entity) {
        if (!(entity instanceof Display display)) {
            return false;
        }
        Display.RenderState state = display.renderState();
        return state != null && state.billboardConstraints() != Display.BillboardConstraints.FIXED;
    }

    private static boolean shadow(Display display, Display.RenderState state) {
        float progress = display.calculateInterpolationProgress(1.0F);
        return state.shadowRadius().get(progress) > 0.0F && state.shadowStrength().get(progress) > 0.0F && Minecraft.getInstance().options.entityShadows().get();
    }

    private static long fingerprint(Entity entity, EntityRenderDispatcher dispatcher) {
        long h = Double.doubleToLongBits(entity.getX());
        h = h * 31 + Double.doubleToLongBits(entity.getY());
        h = h * 31 + Double.doubleToLongBits(entity.getZ());
        h = h * 31 + Double.doubleToLongBits(entity.xOld);
        h = h * 31 + Double.doubleToLongBits(entity.yOld);
        h = h * 31 + Double.doubleToLongBits(entity.zOld);
        h = h * 31 + Float.floatToIntBits(entity.getYRot());
        h = h * 31 + Float.floatToIntBits(entity.yRotO);
        int flags = (entity.isInvisible() ? 1 : 0) | (entity.isCurrentlyGlowing() ? 2 : 0) | (entity.displayFireAnimation() ? 4 : 0)
                | (entity.hasCustomName() ? 8 : 0) | (entity.isCustomNameVisible() ? 16 : 0) | (nameShown(entity, dispatcher) ? 32 : 0)
                | (entity.isPassenger() ? 64 : 0) | (Minecraft.getInstance().player != null && entity.isInvisibleTo(Minecraft.getInstance().player) ? 128 : 0);
        h = h * 31 + flags;
        if (entity instanceof ArmorStand stand) {
            return stand(h, stand);
        }
        if (entity instanceof Display display) {
            return display(h, display);
        }
        //#if MC >= 26.3
        if (entity instanceof Cushion cushion) {
            h = h * 31 + cushion.getColor().ordinal();
        }
        //#endif
        return h;
    }

    private static long stand(long h, ArmorStand stand) {
        h = h * 31 + Float.floatToIntBits(stand.yBodyRot);
        h = h * 31 + Float.floatToIntBits(stand.yBodyRotO);
        h = h * 31 + Float.floatToIntBits(stand.getScale());
        h = rotations(h, stand.getHeadPose());
        h = rotations(h, stand.getBodyPose());
        h = rotations(h, stand.getLeftArmPose());
        h = rotations(h, stand.getRightArmPose());
        h = rotations(h, stand.getLeftLegPose());
        h = rotations(h, stand.getRightLegPose());
        int flags = (stand.isSmall() ? 1 : 0) | (stand.showArms() ? 2 : 0) | (stand.showBasePlate() ? 4 : 0) | (stand.isMarker() ? 8 : 0)
                | (stand.isFullyFrozen() ? 16 : 0) | (stand.hurtTime > 0 ? 32 : 0) | (stand.isVehicle() ? 64 : 0);
        h = h * 31 + flags;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = stand.getItemBySlot(slot);
            h = h * 31 + System.identityHashCode(item);
            h = h * 31 + item.getCount();
        }
        long sinceHit = stand.level().getGameTime() - stand.lastHit;
        if (sinceHit >= 0 && sinceHit <= 10) {
            h = h * 31 + stand.level().getGameTime();
        }
        return h;
    }

    private static long display(long h, Display display) {
        Minecraft minecraft = Minecraft.getInstance();
        h = h * 31 + Float.floatToIntBits(display.getXRot());
        h = h * 31 + Float.floatToIntBits(display.xRotO);
        h = h * 31 + System.identityHashCode(display.renderState());
        h = h * 31 + Float.floatToIntBits(display.calculateInterpolationProgress(1.0F));
        h = h * 31 + (minecraft.options.entityShadows().get() ? 1 : 0);
        if (display instanceof Display.BlockDisplay block) {
            h = h * 31 + System.identityHashCode(block.blockRenderState());
        } else if (display instanceof Display.TextDisplay text) {
            h = h * 31 + System.identityHashCode(text.textRenderState());
            h = h * 31 + Float.floatToIntBits(minecraft.options.getBackgroundOpacity(0.25F));
            h = h * 31 + (minecraft.options.forceUnicodeFont().get() ? 1 : 0);
        }
        return h;
    }

    private static long rotations(long h, Rotations rotations) {
        //#if MC >= 1.21.5
        h = h * 31 + Float.floatToIntBits(rotations.x());
        h = h * 31 + Float.floatToIntBits(rotations.y());
        return h * 31 + Float.floatToIntBits(rotations.z());
        //#else
        h = h * 31 + Float.floatToIntBits(rotations.getX());
        h = h * 31 + Float.floatToIntBits(rotations.getY());
        return h * 31 + Float.floatToIntBits(rotations.getZ());
        //#endif
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void rebuild(long key) {
        BakedBlocks.Section old = sections.remove(key);
        if (old != null) {
            unbake(old);
        }
        old = billboards.remove(key);
        if (old != null) {
            unbake(old);
        }
        List<Entity> list = tracked.get(key);
        if (list == null || list.isEmpty() || level == null) {
            return;
        }
        rebuilds++;
        if (bake(key, list, false)) {
            bake(key, list, true);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean bake(long key, List<Entity> list, boolean turning) {
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        BakedBlocks.Section section = new BakedBlocks.Section(key, null);
        section.entity = true;
        section.billboards = turning;
        section.shaders = Shaders.active();
        FloatArrayList turns = turning ? new FloatArrayList() : null;
        section.recordingGroup = section.group(0);
        //#if MC >= 1.21.9
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = Cameras.position();
        //#else
        MultiBufferSource recorder = section::recorder;
        //#endif
        List<Member> baked = new ArrayList<>();
        int outer = section.shaders ? IrisCompat.currentEntity() : 0;
        try {
            for (Entity entity : list) {
                Member member = members.get(entity);
                if (member == null || billboard(entity) != turning || entity.isRemoved() || tick - member.stableSince < member.stableTicks() || tick < member.rejectedUntil
                        || !candidate(entity, dispatcher)) {
                    continue;
                }
                EntityRenderer renderer = dispatcher.getRenderer(entity);
                EntityRenderState state = renderer.createRenderState(entity, 1.0F);
                if (!bakeable(entity, state)) {
                    member.rejectedUntil = tick + REJECT_TICKS;
                    continue;
                }
                int previous = section.shaders ? IrisCompat.currentEntity() : 0;
                if (section.shaders) {
                    IrisCompat.setEntity(IrisCompat.entityId(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())));
                }
                poseStack.pushPose();
                unrotated = turning;
                try {
                    //#if MC >= 1.21.9
                    BakedBlocks.INSTANCE.record(section, () -> dispatcher.submit(state, cameraState, entity.getX() - section.originX, entity.getY() - section.originY,
                            entity.getZ() - section.originZ, poseStack, BakedBlocks.INSTANCE.collector));
                    //#else
                    int light = dispatcher.getPackedLightCoords(entity, 1.0F);
                    dispatcher.render(entity, entity.getX() - section.originX, entity.getY() - section.originY, entity.getZ() - section.originZ, 1.0F, poseStack, recorder, light);
                    //#endif
                } finally {
                    unrotated = false;
                }
                poseStack.popPose();
                if (turning) {
                    turns.add((float) (entity.getX() - section.originX));
                    turns.add((float) (entity.getY() - section.originY));
                    turns.add((float) (entity.getZ() - section.originZ));
                    turns.add(entity.getYRot());
                    turns.add(entity.getXRot());
                    turns.add(((Display) entity).renderState().billboardConstraints().ordinal());
                }
                if (section.shaders) {
                    IrisCompat.setEntity(previous);
                }
                baked.add(member);
                member.light = dispatcher.getPackedLightCoords(entity, 1.0F);
                AABB box = entity instanceof Display ? drawnBox(section, entity, turning) : entity.getBoundingBox().inflate(entity instanceof ArmorStand ? STAND_MARGIN : MARGIN);
                section.entities.add(entity);
                if (baked.size() == 1) {
                    section.minX = box.minX;
                    section.minY = box.minY;
                    section.minZ = box.minZ;
                    section.maxX = box.maxX;
                    section.maxY = box.maxY;
                    section.maxZ = box.maxZ;
                } else {
                    section.minX = Math.min(section.minX, box.minX);
                    section.minY = Math.min(section.minY, box.minY);
                    section.minZ = Math.min(section.minZ, box.minZ);
                    section.maxX = Math.max(section.maxX, box.maxX);
                    section.maxY = Math.max(section.maxY, box.maxY);
                    section.maxZ = Math.max(section.maxZ, box.maxZ);
                }
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not bake the entities of a section, they are drawn the normal way", e);
            poseStack = new PoseStack();
            if (section.shaders) {
                IrisCompat.setEntity(outer);
            }
            for (Entity entity : list) {
                Member member = members.get(entity);
                if (member != null) {
                    member.rejectedUntil = Integer.MAX_VALUE;
                }
            }
            return false;
        }
        if (baked.isEmpty()) {
            return true;
        }
        if (turning) {
            section.turns = turns.toFloatArray();
            section.turnPoses = new Matrix4f[baked.size()];
            section.turnNormals = new Matrix3f[baked.size()];
            for (int i = 0; i < baked.size(); i++) {
                section.turnPoses[i] = new Matrix4f();
                section.turnNormals[i] = new Matrix3f();
            }
        }
        section.baked = true;
        for (Member member : baked) {
            member.section = section;
        }
        (turning ? billboards : sections).put(key, section);
        return true;
    }

    private AABB drawnBox(BakedBlocks.Section section, Entity entity, boolean turning) {
        float[] box = bounds;
        java.util.Arrays.fill(box, 0, 3, Float.POSITIVE_INFINITY);
        java.util.Arrays.fill(box, 3, 6, Float.NEGATIVE_INFINITY);
        int member = section.entities.size();
        boolean any = false;
        for (BakedBlocks.Group group : section.groups) {
            for (VertexRecorder recorder : group.layers.values()) {
                any |= recorder.bounds(member, box);
            }
        }
        if (!any) {
            return entity.getBoundingBox().inflate(MARGIN);
        }
        if (turning) {
            double x = entity.getX() - section.originX;
            double y = entity.getY() - section.originY;
            double z = entity.getZ() - section.originZ;
            double dx = Math.max(Math.abs(box[0] - x), Math.abs(box[3] - x));
            double dy = Math.max(Math.abs(box[1] - y), Math.abs(box[4] - y));
            double dz = Math.max(Math.abs(box[2] - z), Math.abs(box[5] - z));
            double radius = Math.sqrt(dx * dx + dy * dy + dz * dz) + MARGIN;
            return new AABB(entity.getX() - radius, entity.getY() - radius, entity.getZ() - radius, entity.getX() + radius, entity.getY() + radius, entity.getZ() + radius);
        }
        return new AABB(section.originX + box[0], section.originY + box[1], section.originZ + box[2], section.originX + box[3], section.originY + box[4],
                section.originZ + box[5]).inflate(MARGIN);
    }

    private static boolean bakeable(Entity entity, EntityRenderState state) {
        if (state.nameTag != null || state.displayFireAnimation || hitboxes()) {
            return false;
        }
        //#if MC >= 1.21.6
        if (state.leashStates != null && !state.leashStates.isEmpty()) {
            return false;
        }
        //#if MC >= 1.21.9
        if (state.outlineColor != 0 || !state.shadowPieces.isEmpty()) {
            return false;
        }
        //#endif
        //#else
        if (state.leashState != null) {
            return false;
        }
        //#endif
        //#if MC >= 26.3
        if (entity instanceof Cushion) {
            return state instanceof CushionRenderState;
        }
        //#endif
        if (entity instanceof Display) {
            return state instanceof DisplayEntityRenderState display && display.renderState != null && display.hasSubState();
        }
        if (!(entity instanceof ArmorStand) || !(state instanceof ArmorStandRenderState stand) || stand.wiggle < 5.0F && stand.wiggle >= 0.0F) {
            return false;
        }
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = ((ArmorStand) entity).getItemBySlot(slot);
            if (item.is(Items.COMPASS) || item.is(Items.RECOVERY_COMPASS) || item.is(Items.CLOCK)) {
                return false;
            }
        }
        return true;
    }

    private void unbake(BakedBlocks.Section section) {
        if (section.mesh != null) {
            section.mesh.close();
            section.mesh = null;
        }
        section.baked = false;
        for (Entity entity : section.entities) {
            Member member = members.get(entity);
            if (member != null && member.section == section) {
                member.section = null;
            }
        }
        Long2ObjectOpenHashMap<BakedBlocks.Section> map = section.billboards ? billboards : sections;
        if (map.get(section.key) == section) {
            map.remove(section.key);
            pending.add(section.key);
        }
    }

    public void clear() {
        for (BakedBlocks.Section section : sections.values()) {
            if (section.mesh != null) {
                section.mesh.close();
                section.mesh = null;
            }
            section.baked = false;
        }
        for (BakedBlocks.Section section : billboards.values()) {
            section.baked = false;
        }
        sections.clear();
        billboards.clear();
        pending.clear();
        members.clear();
        tracked.clear();
    }
}
