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
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.Rotations;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import voltum.Voltum;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import voltum.render.Cameras;
import voltum.render.IrisCompat;
import voltum.render.Shaders;
import voltum.render.VertexRecorder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
//#if MC >= 1.21.9
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.CameraRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.CameraRenderState;
//#endif

public final class BakedEntities {

    public static final BakedEntities INSTANCE = new BakedEntities();

    private static final int STABLE_TICKS = 20;
    private static final int REJECT_TICKS = 100;
    private static final int REBUILDS_PER_FRAME = 8;
    private static final long REBUILD_NANOS = 2000000L;
    private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();

    private final Long2ObjectOpenHashMap<BakedBlocks.Section> sections = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final Reference2ObjectOpenHashMap<ArmorStand, Member> members = new Reference2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<List<ArmorStand>> stands = new Long2ObjectOpenHashMap<>();
    private final PoseStack poseStack = new PoseStack();
    private ClientLevel level;
    private int atlasGeneration;
    private int tick;
    private int frame;
    private int rebuilds;
    private boolean shaders;
    private Frustum frustum;

    private static final class Member {
        long fingerprint;
        int stableSince;
        int rejectedUntil = Integer.MIN_VALUE;
        BakedBlocks.Section section;
    }

    private BakedEntities() {
    }

    public static boolean enabled() {
        return VoltumConfig.entitiesEnabled && VoltumConfig.standBake && (!Shaders.active() || IrisCompat.entityPhase());
    }

    public int bakedCount() {
        int count = 0;
        for (Member member : members.values()) {
            if (member.section != null && member.section.baked) {
                count++;
            }
        }
        return count;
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
            if (!members.isEmpty() || !sections.isEmpty()) {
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
        }
        tick++;
        for (List<ArmorStand> list : stands.values()) {
            list.clear();
        }
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ArmorStand stand)) {
                continue;
            }
            long key = SectionPos.asLong(stand.blockPosition());
            stands.computeIfAbsent(key, k -> new ArrayList<>()).add(stand);
            Member member = members.get(stand);
            if (member == null) {
                member = new Member();
                member.stableSince = tick;
                members.put(stand, member);
            }
            long fingerprint = fingerprint(stand, dispatcher);
            if (fingerprint != member.fingerprint) {
                member.fingerprint = fingerprint;
                member.stableSince = tick;
                if (member.section != null) {
                    unbake(member.section);
                }
            } else if (member.section == null && tick - member.stableSince >= STABLE_TICKS && tick >= member.rejectedUntil && candidate(stand)) {
                pending.add(key);
            }
        }
        var iterator = members.reference2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ArmorStand stand = entry.getKey();
            if (stand.isRemoved() || stand.level() != level) {
                if (entry.getValue().section != null) {
                    unbake(entry.getValue().section);
                }
                iterator.remove();
            }
        }
        stands.values().removeIf(List::isEmpty);
    }

    public void beginFrame() {
        frame++;
        int budget = REBUILDS_PER_FRAME;
        long deadline = System.nanoTime() + REBUILD_NANOS;
        while (budget-- > 0 && !pending.isEmpty()) {
            rebuild(pending.removeFirstLong());
            if (System.nanoTime() > deadline) {
                break;
            }
        }
    }

    private BakedBlocks.Section baked(Entity entity) {
        if (!(entity instanceof ArmorStand stand)) {
            return null;
        }
        Member member = members.get(stand);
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
                section.drawn = !hitboxes() && inRange(section, Cameras.position());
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
        return new AABB(section.minX, section.minY, section.minZ, section.maxX, section.maxY, section.maxZ);
    }

    private BakedBlocks.Section shadowSection(Entity entity) {
        if (!Shaders.shadowPass() || !(entity instanceof ArmorStand)) {
            return null;
        }
        BakedBlocks.Section section = baked(entity);
        if (section == null || section.shadowTrigger != entity) {
            return null;
        }
        section.shadowTrigger = null;
        return section;
    }

    //#if MC >= 1.21.9
    public void draw(PoseStack poseStack, SubmitNodeCollector out) {
    //#else
    public void draw(PoseStack poseStack, MultiBufferSource buffers) {
    //#endif
        if (sections.isEmpty() || level == null) {
            return;
        }
        Vec3 camera = Cameras.position();
        long gameTime = level.getGameTime();
        for (BakedBlocks.Section section : sections.values()) {
            if (!section.baked || section.replayedFrame != frame || !section.drawn || frustum != null && !frustum.isVisible(box(section))) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(section.originX - camera.x, section.originY - camera.y, section.originZ - camera.z);
            if (!SectionMesh.queue(section, poseStack.last(), 0.0F, 0.0F, 0.0F, gameTime, 0.0F)) {
                //#if MC >= 1.21.9
                submit(section, poseStack, out, 0.0F, 0.0F, 0.0F);
                //#else
                replay(section, poseStack.last(), buffers, 0.0F, 0.0F, 0.0F);
                //#endif
            }
            poseStack.popPose();
        }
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
        poseStack.pushPose();
        poseStack.translate(dx, dy, dz);
        float ox = (float) (section.originX - baked.x);
        float oy = (float) (section.originY - baked.y);
        float oz = (float) (section.originZ - baked.z);
        if (!SectionMesh.queue(section, poseStack.last(), ox, oy, oz, level.getGameTime(), 0.0F)) {
            submit(section, poseStack, out, ox, oy, oz);
        }
        poseStack.popPose();
        return true;
    }

    private static void submit(BakedBlocks.Section section, PoseStack poseStack, SubmitNodeCollector out, float ox, float oy, float oz) {
        for (BakedBlocks.Group group : section.groups) {
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    out.submitCustomGeometry(poseStack, layer.getKey(), (pose, consumer) -> replay(recorder, pose, consumer, ox, oy, oz));
                }
            }
        }
    }
    //#else
    public boolean renderShadow(Entity entity, double dx, double dy, double dz, PoseStack poseStack, MultiBufferSource buffers) {
        BakedBlocks.Section section = shadowSection(entity);
        if (section == null) {
            return false;
        }
        poseStack.pushPose();
        poseStack.translate(dx, dy, dz);
        float ox = (float) (section.originX - entity.getX());
        float oy = (float) (section.originY - entity.getY());
        float oz = (float) (section.originZ - entity.getZ());
        if (SectionMesh.queue(section, poseStack.last(), ox, oy, oz, level.getGameTime(), 0.0F)) {
            SectionMesh.insideEntities = true;
            try {
                SectionMesh.flush(false);
                SectionMesh.flush(true);
            } finally {
                SectionMesh.insideEntities = false;
            }
        } else {
            replay(section, poseStack.last(), buffers, ox, oy, oz);
        }
        poseStack.popPose();
        return true;
    }

    private static void replay(BakedBlocks.Section section, PoseStack.Pose pose, MultiBufferSource buffers, float ox, float oy, float oz) {
        for (BakedBlocks.Group group : section.groups) {
            if (section.shaders) {
                IrisCompat.setIds(group.id);
            }
            for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                VertexRecorder recorder = layer.getValue();
                if (!recorder.data.isEmpty()) {
                    replay(recorder, pose, buffers.getBuffer(layer.getKey()), ox, oy, oz);
                }
            }
        }
        if (section.shaders) {
            IrisCompat.resetIds(true);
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

    private static boolean inRange(BakedBlocks.Section section, Vec3 camera) {
        double dx = Math.max(Math.abs(section.minX - camera.x), Math.abs(section.maxX - camera.x));
        double dy = Math.max(Math.abs(section.minY - camera.y), Math.abs(section.maxY - camera.y));
        double dz = Math.max(Math.abs(section.minZ - camera.z), Math.abs(section.maxZ - camera.z));
        double limit = section.viewDistance * Entity.getViewScale();
        return dx * dx + dy * dy + dz * dz < limit * limit;
    }

    private boolean candidate(ArmorStand stand) {
        return !stand.hasCustomName() && !stand.isCurrentlyGlowing() && !stand.displayFireAnimation() && !stand.isFullyFrozen() && stand.hurtTime == 0
                && stand.level().getGameTime() - stand.lastHit > 10 && !stand.isPassenger() && !stand.isVehicle();
    }

    private static long fingerprint(ArmorStand stand, EntityRenderDispatcher dispatcher) {
        long h = Double.doubleToLongBits(stand.getX());
        h = h * 31 + Double.doubleToLongBits(stand.getY());
        h = h * 31 + Double.doubleToLongBits(stand.getZ());
        h = h * 31 + Double.doubleToLongBits(stand.xOld);
        h = h * 31 + Double.doubleToLongBits(stand.yOld);
        h = h * 31 + Double.doubleToLongBits(stand.zOld);
        h = h * 31 + Float.floatToIntBits(stand.getYRot());
        h = h * 31 + Float.floatToIntBits(stand.yRotO);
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
                | (stand.isInvisible() ? 16 : 0) | (stand.isCurrentlyGlowing() ? 32 : 0) | (stand.displayFireAnimation() ? 64 : 0)
                | (stand.isFullyFrozen() ? 128 : 0) | (stand.hasCustomName() ? 256 : 0) | (stand.hurtTime > 0 ? 512 : 0)
                | (Minecraft.getInstance().player != null && stand.isInvisibleTo(Minecraft.getInstance().player) ? 1024 : 0);
        h = h * 31 + flags;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = stand.getItemBySlot(slot);
            h = h * 31 + System.identityHashCode(item);
            h = h * 31 + item.getCount();
        }
        h = h * 31 + dispatcher.getPackedLightCoords(stand, 1.0F);
        long sinceHit = stand.level().getGameTime() - stand.lastHit;
        if (sinceHit >= 0 && sinceHit <= 10) {
            h = h * 31 + stand.level().getGameTime();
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
        List<ArmorStand> list = stands.get(key);
        if (list == null || list.isEmpty() || level == null) {
            return;
        }
        rebuilds++;
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        BakedBlocks.Section section = new BakedBlocks.Section(key, null);
        section.entity = true;
        section.shaders = Shaders.active();
        section.recordingGroup = section.group(0);
        //#if MC >= 1.21.9
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = Cameras.position();
        //#else
        MultiBufferSource recorder = section::recorder;
        //#endif
        List<Member> baked = new ArrayList<>();
        double viewDistance = Double.MAX_VALUE;
        try {
            for (ArmorStand stand : list) {
                Member member = members.get(stand);
                if (member == null || stand.isRemoved() || tick - member.stableSince < STABLE_TICKS || tick < member.rejectedUntil || !candidate(stand)) {
                    continue;
                }
                EntityRenderer renderer = dispatcher.getRenderer(stand);
                EntityRenderState state = renderer.createRenderState(stand, 1.0F);
                if (!bakeable(stand, state)) {
                    member.rejectedUntil = tick + REJECT_TICKS;
                    continue;
                }
                int previous = section.shaders ? IrisCompat.currentEntity() : 0;
                if (section.shaders) {
                    IrisCompat.setEntity(IrisCompat.entityId(BuiltInRegistries.ENTITY_TYPE.getKey(stand.getType())));
                }
                poseStack.pushPose();
                //#if MC >= 1.21.9
                BakedBlocks.INSTANCE.record(section, () -> dispatcher.submit(state, cameraState, stand.getX() - section.originX, stand.getY() - section.originY,
                        stand.getZ() - section.originZ, poseStack, BakedBlocks.INSTANCE.collector));
                //#else
                int light = dispatcher.getPackedLightCoords(stand, 1.0F);
                dispatcher.render(stand, stand.getX() - section.originX, stand.getY() - section.originY, stand.getZ() - section.originZ, 1.0F, poseStack, recorder, light);
                //#endif
                poseStack.popPose();
                if (section.shaders) {
                    IrisCompat.setEntity(previous);
                }
                baked.add(member);
                AABB box = stand.getBoundingBox();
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
                double size = box.getSize();
                viewDistance = Math.min(viewDistance, (Double.isNaN(size) ? 1.0 : size) * 4.0 * 64.0);
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not bake the armor stands of a section, they are drawn the normal way", e);
            for (ArmorStand stand : list) {
                Member member = members.get(stand);
                if (member != null) {
                    member.rejectedUntil = Integer.MAX_VALUE;
                }
            }
            return;
        }
        if (baked.isEmpty()) {
            return;
        }
        section.viewDistance = viewDistance;
        section.baked = true;
        for (Member member : baked) {
            member.section = section;
        }
        sections.put(key, section);
    }

    private static boolean bakeable(ArmorStand entity, EntityRenderState state) {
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
        if (!(state instanceof ArmorStandRenderState stand) || stand.wiggle < 5.0F && stand.wiggle >= 0.0F) {
            return false;
        }
        //#if MC >= 1.21.6
        //#if MC >= 1.21.11
        return !animated(stand.headItem) && !animated(stand.rightHandItemState) && !animated(stand.leftHandItemState);
        //#else
        return !animated(stand.headItem) && !animated(stand.rightHandItem) && !animated(stand.leftHandItem);
        //#endif
        //#else
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = entity.getItemBySlot(slot);
            if (item.is(Items.COMPASS) || item.is(Items.RECOVERY_COMPASS) || item.is(Items.CLOCK)) {
                return false;
            }
        }
        return true;
        //#endif
    }

    //#if MC >= 1.21.6
    private static boolean animated(ItemStackRenderState item) {
        return item != null && item.isAnimated();
    }
    //#endif

    private void unbake(BakedBlocks.Section section) {
        if (section.mesh != null) {
            section.mesh.close();
            section.mesh = null;
        }
        section.baked = false;
        for (Member member : members.values()) {
            if (member.section == section) {
                member.section = null;
            }
        }
        if (sections.get(section.key) == section) {
            sections.remove(section.key);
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
        sections.clear();
        pending.clear();
        members.clear();
        stands.clear();
    }
}
