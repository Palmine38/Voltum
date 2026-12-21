package voltum.bake;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
//#if MC >= 1.21.11 && MC < 26.1
import net.minecraft.client.renderer.Sheets;
//#endif
//#if MC >= 26.3
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.oit.OitStage;
//#if MC >= 26.4
import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
//#endif
//#elif MC >= 1.21.6
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.DynamicUniforms;
//#elif MC >= 1.21.5
import com.mojang.blaze3d.buffers.BufferType;
import com.mojang.blaze3d.buffers.BufferUsage;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.renderer.FogParameters;
import org.joml.Matrix4fStack;
//#else
import com.mojang.blaze3d.buffers.BufferUsage;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.CompiledShaderProgram;
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.renderer.FogParameters;
//#endif
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
//#if MC >= 26.3
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
//#else
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
//#endif
//#if MC < 26.2
import com.mojang.blaze3d.vertex.VertexFormat.IndexType;
//#endif
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.objects.Reference2FloatOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;
import voltum.Voltum;
import voltum.render.FlagShader;
import voltum.render.Cameras;
import voltum.render.FogRange;
import voltum.render.IrisCompat;
import voltum.render.IrisShadows;
import voltum.render.Shaders;
import voltum.render.VertexRecorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
//#if MC >= 26.2
import java.util.function.Consumer;
//#elif MC >= 1.21.11
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.joml.Matrix4fStack;

import java.util.function.Consumer;
//#elif MC >= 1.21.6
import voltum.render.UnsortedRenderType;
//#endif
//#if MC >= 26.2
//#if MC < 26.3
import com.mojang.blaze3d.IndexType;
//#endif
import net.minecraft.client.renderer.rendertype.PreparedRenderType;

import java.util.Optional;
//#else
import java.util.OptionalInt;
//#endif

final class SectionMesh {

    static boolean enabled = true;
    static int draws;
    static int lastDraws;
    static int builds;
    static long uploads;
    static boolean insideEntities;

    private static final int ANCHOR_BUDGET = 1 << 18;
    private static final long ANCHOR_NANOS = 1000000L;
    private static final double SORT_SHIFT = 1.0;
    private static final double SORT_SHIFT_PER_BLOCK = 0.2;
    private static final int FLAGS_PER_TASK = 48;
    private static final double FLAG_REACH = 2.0;
    private static final double MAX_FLAG_PIXELS = 0.1;
    //#if MC >= 1.21.9
    private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
    private static final Vector3fc NO_OFFSET = new Vector3f();
    //#elif MC >= 1.21.6
    private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
    private static final Vector3fc NO_OFFSET = RenderSystem.getModelOffset();
    //#endif

    private static final ByteBufferBuilder SCRATCH = new ByteBufferBuilder(1 << 20);
    private static final Reference2ObjectOpenHashMap<RenderType, Batch> MAIN_BATCHES = new Reference2ObjectOpenHashMap<>();
    private static final Reference2ObjectOpenHashMap<RenderType, Batch> SHADOW_BATCHES = new Reference2ObjectOpenHashMap<>();
    private static final Reference2ObjectOpenHashMap<RenderType, Batch> MAIN_ENTITIES = new Reference2ObjectOpenHashMap<>();
    private static final Reference2ObjectOpenHashMap<RenderType, Batch> SHADOW_ENTITIES = new Reference2ObjectOpenHashMap<>();
    private static final Map<GroupKey, Batch> MAIN_GROUPS = new java.util.HashMap<>();
    private static final Map<GroupKey, Batch> SHADOW_GROUPS = new java.util.HashMap<>();
    private static final List<Batch> MAIN = new ArrayList<>();
    private static final List<Batch> SHADOW = new ArrayList<>();
    private static final List<Runnable> RETIRED = new ArrayList<>();
    private static int budget;
    private static long anchorSpent;
    private static boolean broken;

    private final List<Part> parts = new ArrayList<>();
    private final List<Runnable> buffers = new ArrayList<>();
    private final List<Runnable> fixedBuffers = new ArrayList<>();
    private boolean camera;
    private boolean fogged;
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private boolean built;
    private boolean animated;
    private boolean[] members;
    private final List<Part> movingParts = new ArrayList<>();
    private final List<Template> templates = new ArrayList<>();

    private record Template(RenderType type, int group, BakedBlocks.MovingLayer layer, ByteBuffer bytes, int stride, int position, int normal, int tangent,
                            IndexType indexType, int indexCount, MeshData.DrawState drawState) {
    }

    private final Reference2ObjectOpenHashMap<BakedBlocks.Flag, float[]> shapes = new Reference2ObjectOpenHashMap<>();
    private final Reference2ObjectOpenHashMap<BakedBlocks.Flag, float[]> movedShapes = new Reference2ObjectOpenHashMap<>();
    private final Reference2FloatOpenHashMap<BakedBlocks.Flag> angles = new Reference2FloatOpenHashMap<>();
    private double movingX;
    private double movingY;
    private double movingZ;
    private int movingFrame = -1;
    private static int frame;

    //#if MC >= 1.21.6
    private record Part(RenderType type, RenderPipeline pipeline, GpuBuffer vertices, GpuBuffer indices, IndexType indexType, int indexCount,
                        GpuBuffer flags, int group, boolean fixed, boolean fog) {
    }
    //#elif MC >= 1.21.5
    private record Part(RenderType type, GpuBuffer vertices, GpuBuffer indices, IndexType indexType, int indexCount, int group, boolean fixed) {
    }
    //#else
    private record Part(RenderType type, VertexBuffer buffer, int group, boolean fixed) {
    }
    //#endif

    private static final class Placement {
        final Matrix4f pose = new Matrix4f();
        float distance;

        Matrix4f pose() {
            return pose;
        }

        float distance() {
            return distance;
        }
    }

    private static final Vector3f CENTER = new Vector3f();
    private final Placement[] placements = new Placement[6];
    private int usableKey = -1;
    private boolean usableTypes;

    private Placement placement(int index) {
        Placement placement = placements[index];
        if (placement == null) {
            placement = placements[index] = new Placement();
        }
        return placement;
    }

    private static final class Batch {
        final RenderType type;
        final List<Part> parts = new ArrayList<>();
        final List<Placement> shifts = new ArrayList<>();
        ByteBufferBuilder movingBuffer;
        BufferBuilder moving;
        boolean queued;
        //#if MC >= 26.3
        PreparedRenderType prepared;
        GpuBufferSlice[] slices;
        GpuBuffer movingVertices;
        int movingCount;
        GpuBuffer sequentialBuffer;
        IndexType sequentialType;
        //#endif

        int group;
        boolean entity;

        Batch(RenderType type) {
            this.type = type;
        }

        BufferBuilder moving() {
            if (moving == null) {
                if (movingBuffer == null) {
                    movingBuffer = new ByteBufferBuilder(1 << 16);
                }
                moving = builder(movingBuffer, type);
            }
            return moving;
        }
    }

    static boolean usable(BakedBlocks.Section section, PoseStack.Pose pose, boolean shadow) {
        if (!enabled || broken || section.shaders && !shaders() || !shadow && (pose.pose().properties() & Matrix4fc.PROPERTY_TRANSLATION) == 0) {
            return false;
        }
        //#if MC >= 26.3
        boolean oit = Minecraft.getInstance().gameRenderer.useImprovedTransparency();
        int key = (Shaders.active() ? 1 : 0) | (oit ? 2 : 0);
        //#else
        int key = Shaders.active() ? 1 : 0;
        //#endif
        SectionMesh mesh = section.mesh;
        if (mesh != null && mesh.usableKey == key) {
            return mesh.usableTypes;
        }
        //#if MC >= 26.3
        boolean usable = types(section, oit);
        //#else
        boolean usable = types(section);
        //#endif
        if (mesh != null) {
            mesh.usableKey = key;
            mesh.usableTypes = usable;
        }
        return usable;
    }

    //#if MC >= 26.3
    private static boolean types(BakedBlocks.Section section, boolean oit) {
    //#else
    private static boolean types(BakedBlocks.Section section) {
    //#endif
        for (BakedBlocks.Group group : section.groups) {
            for (RenderType type : group.layers.keySet()) {
                if (target(type) == null) {
                    return false;
                }
                //#if MC >= 26.3
                //#if MC >= 26.4
                if (oit && translucent(type) && type.state.pipelineProvider.apply(OitStage.ACCUMULATE) == null) {
                //#else
                if (oit && translucent(type) && type.state.oitPipelineSet == null) {
                //#endif
                    return false;
                }
                //#endif
            }
            for (RenderType type : group.moving.keySet()) {
                if (target(type) == null) {
                    return false;
                }
                //#if MC >= 26.3
                //#if MC >= 26.4
                if (oit && translucent(type) && type.state.pipelineProvider.apply(OitStage.ACCUMULATE) == null) {
                //#else
                if (oit && translucent(type) && type.state.oitPipelineSet == null) {
                //#endif
                    return false;
                }
                //#endif
            }
        }
        return true;
    }

    static boolean queue(BakedBlocks.Section section, PoseStack.Pose pose, float ox, float oy, float oz, long gameTime, float partialTick) {
        return queue(section, pose, ox, oy, oz, gameTime, partialTick, null);
    }

    static boolean queue(BakedBlocks.Section section, PoseStack.Pose pose, float ox, float oy, float oz, long gameTime, float partialTick, boolean[] members) {
        boolean shadow = section.shaders && Shaders.shadowPass();
        if (!usable(section, pose, shadow) || members != null && section.shaders && moving(section)) {
            return false;
        }
        Matrix4f matrix = pose.pose();
        SectionMesh mesh = section.mesh;
        if (mesh == null) {
            mesh = section.mesh = new SectionMesh();
        }
        if (shadow ? !mesh.built || !mesh.same(members, section.memberCount()) : !mesh.anchor(section, ox + matrix.m30(), oy + matrix.m31(), oz + matrix.m32(), members)) {
            return false;
        }
        boolean cpuFlags = !mesh.animated && section.shaders;
        if (cpuFlags) {
            try {
                mesh.moving(section, Cameras.position(), ox, oy, oz, gameTime, partialTick);
            } catch (RuntimeException e) {
                Voltum.LOGGER.warn("Could not keep baked banners on the GPU, they are copied each frame instead", e);
                broken = true;
                mesh.close();
                return false;
            }
        }
        int slot = shadow ? 3 : 0;
        Placement shift = mesh.placement(slot);
        shift.pose.set(matrix).translate((float) (mesh.anchorX - section.originX) + ox, (float) (mesh.anchorY - section.originY) + oy,
                (float) (mesh.anchorZ - section.originZ) + oz);
        shift.distance = matrix.transformPosition(CENTER.set(ox + 8.0F, oy + 8.0F, oz + 8.0F)).lengthSquared();
        Placement fixed = null;
        for (Part part : mesh.parts) {
            Batch batch = batch(part.type, 0, section.entity);
            batch.parts.add(part);
            if (part.fixed) {
                if (fixed == null) {
                    fixed = mesh.placement(slot + 1);
                    fixed.pose.set(matrix).translate(ox, oy, oz);
                    fixed.distance = shift.distance;
                }
                batch.shifts.add(fixed);
            } else {
                batch.shifts.add(shift);
            }
        }
        if (cpuFlags) {
            Vec3 camera = Cameras.position();
            Placement still = mesh.placement(slot + 2);
            Matrix4f moved = still.pose;
            if (shadow) {
                moved.set(matrix).translate((float) (camera.x - section.originX + ox), (float) (camera.y - section.originY + oy), (float) (camera.z - section.originZ + oz));
            } else {
                moved.identity();
            }
            moved.translate((float) (mesh.movingX - camera.x), (float) (mesh.movingY - camera.y), (float) (mesh.movingZ - camera.z));
            still.distance = shift.distance;
            for (Part part : mesh.movingParts) {
                Batch batch = batch(part.type);
                batch.parts.add(part);
                batch.shifts.add(still);
            }
            return true;
        }
        if (!mesh.animated) {
            for (BakedBlocks.Group group : section.groups) {
                if (section.shaders) {
                    IrisCompat.setBlockEntity(group.id);
                }
                for (Map.Entry<RenderType, BakedBlocks.MovingLayer> layer : group.moving.entrySet()) {
                    if (!layer.getValue().recorder.data.isEmpty()) {
                        layer.getValue().replay(batch(layer.getKey(), group.id).moving(), pose, ox, oy, oz, gameTime, partialTick, members);
                    }
                }
            }
            if (section.shaders) {
                IrisCompat.setBlockEntity(0);
            }
        }
        return true;
    }

    private static boolean moving(BakedBlocks.Section section) {
        for (BakedBlocks.Group group : section.groups) {
            if (!group.moving.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    String describe(BakedBlocks.Section section) {
        Vec3 camera = Cameras.position();
        StringBuilder out = new StringBuilder();
        out.append("GPU mesh built ").append(built).append(", broken ").append(broken).append(", camera layers ").append(this.camera)
                .append(String.format(Locale.ROOT, ", anchor - camera %.2f %.2f %.2f", anchorX - camera.x, anchorY - camera.y, anchorZ - camera.z))
                .append(", mask ").append(members == null ? "none" : Arrays.toString(Arrays.copyOf(members, section.memberCount())));
        for (Part part : parts) {
            out.append("\n  part ").append(part.type).append(", fixed ").append(part.fixed);
            //#if MC >= 1.21.6
            out.append(", pipeline ").append(part.pipeline == null ? "base" : part.pipeline.toString()).append(", ").append(part.indexCount).append(" indices, vertices ")
                    .append(part.vertices.size()).append(part.vertices.isClosed() ? " CLOSED" : "").append(" bytes, indices ")
                    .append(part.indices == null ? "sequential" : part.indices.size() + (part.indices.isClosed() ? " CLOSED" : "") + " bytes");
            //#elif MC >= 1.21.5
            out.append(", ").append(part.indexCount).append(" indices").append(part.vertices.isClosed() ? ", vertices CLOSED" : "")
                    .append(part.indices != null && part.indices.isClosed() ? ", indices CLOSED" : "");
            //#endif
        }
        return out.toString();
    }

    private boolean same(boolean[] mask, int count) {
        if (mask == null || members == null) {
            return mask == members;
        }
        for (int i = 0; i < count; i++) {
            if (mask[i] != members[i]) {
                return false;
            }
        }
        return true;
    }

    private void moving(BakedBlocks.Section section, Vec3 camera, float ox, float oy, float oz, long gameTime, float partialTick) {
        if (movingFrame == frame) {
            return;
        }
        movingFrame = frame;
        if (!movingParts.isEmpty() && fresh(section, camera, gameTime, partialTick)) {
            return;
        }
        movingX = camera.x;
        movingY = camera.y;
        movingZ = camera.z;
        moving0(section, (float) (section.originX - ox - camera.x), (float) (section.originY - oy - camera.y), (float) (section.originZ - oz - camera.z),
                ox, oy, oz, gameTime, partialTick);
        for (Map.Entry<BakedBlocks.Flag, float[]> shape : shapes.entrySet()) {
            angles.put(shape.getKey(), shape.getKey().angle(gameTime, partialTick));
        }
    }

    private boolean fresh(BakedBlocks.Section section, Vec3 camera, long gameTime, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.isScoping()) {
            return false;
        }
        double dx = movingX - camera.x;
        double dy = movingY - camera.y;
        double dz = movingZ - camera.z;
        double shift = FogRange.shift(far(section, (float) (section.originX - camera.x), (float) (section.originY - camera.y), (float) (section.originZ - camera.z)));
        if (dx * dx + dy * dy + dz * dz > shift * shift) {
            return false;
        }
        double nx = Math.max(0.0, Math.max(section.minX - FLAG_REACH - camera.x, camera.x - section.maxX - FLAG_REACH));
        double ny = Math.max(0.0, Math.max(section.minY - FLAG_REACH - camera.y, camera.y - section.maxY - FLAG_REACH));
        double nz = Math.max(0.0, Math.max(section.minZ - FLAG_REACH - camera.z, camera.z - section.maxZ - FLAG_REACH));
        double distance = Math.max(0.5, Math.sqrt(nx * nx + ny * ny + nz * nz));
        double tan = Math.tan(Math.toRadians(minecraft.options.fov().get() * 0.8) / 2.0);
        double pixels = minecraft.getWindow().getHeight() / (2.0 * distance * tan);
        float change = 0.0F;
        for (Map.Entry<BakedBlocks.Flag, float[]> shape : shapes.entrySet()) {
            change = Math.max(change, Math.abs(shape.getKey().angle(gameTime, partialTick) - angles.getFloat(shape.getKey())));
        }
        return change * FLAG_REACH * pixels < MAX_FLAG_PIXELS;
    }

    private void moving0(BakedBlocks.Section section, float tx, float ty, float tz, float ox, float oy, float oz, long gameTime, float partialTick) {
        for (Part part : movingParts) {
            retire(part);
        }
        movingParts.clear();
        if (templates.isEmpty()) {
            templates(section);
        }
        PoseStack stack = new PoseStack();
        stack.translate(tx, ty, tz);
        PoseStack.Pose base = stack.last();
        Vector3f vector = new Vector3f();
        movedShapes.clear();
        for (Template template : templates) {
            for (BakedBlocks.Flag flag : template.layer.flags) {
                moved(flag, shapes.get(flag), base, vector, ox, oy, oz, gameTime, partialTick);
            }
        }
        ByteBuffer[] data = new ByteBuffer[templates.size()];
        List<Callable<Void>> tasks = new ArrayList<>(data.length);
        try {
            for (int i = 0; i < data.length; i++) {
                Template template = templates.get(i);
                ByteBuffer target = data[i] = MemoryUtil.memAlloc(template.bytes.remaining());
                int parts = template.layer.flags.size();
                for (int from = 0; from < parts; from += FLAGS_PER_TASK) {
                    int first = from;
                    int last = Math.min(parts, from + FLAGS_PER_TASK);
                    tasks.add(() -> {
                        patch(template, target, first, last, base, new Vector3f(), ox, oy, oz, gameTime, partialTick);
                        return null;
                    });
                }
            }
            if (tasks.size() == 1) {
                tasks.get(0).call();
            } else {
                for (Future<Void> task : ForkJoinPool.commonPool().invokeAll(tasks)) {
                    task.get();
                }
            }
            for (int i = 0; i < data.length; i++) {
                Template template = templates.get(i);
                //#if MC >= 1.21.6
                GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "Voltum moving vertices", GpuBuffer.USAGE_VERTEX, data[i]);
                movingParts.add(new Part(template.type, null, vertices, null, template.indexType, template.indexCount, null, template.group, false, false));
                //#elif MC >= 1.21.5
                GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "Voltum moving vertices", BufferType.VERTICES, BufferUsage.DYNAMIC_WRITE, data[i]);
                movingParts.add(new Part(template.type, vertices, null, template.indexType, template.indexCount, template.group, false));
                //#else
                movingParts.add(new Part(template.type, upload(template, data[i]), template.group, false));
                //#endif
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            for (ByteBuffer buffer : data) {
                if (buffer != null) {
                    MemoryUtil.memFree(buffer);
                }
            }
        }
    }

    private void templates(BakedBlocks.Section section) {
        try {
            for (BakedBlocks.Group group : section.groups) {
                IrisCompat.setBlockEntity(group.id);
                for (Map.Entry<RenderType, BakedBlocks.MovingLayer> layer : group.moving.entrySet()) {
                    BakedBlocks.MovingLayer moving = layer.getValue();
                    if (moving.recorder.data.isEmpty()) {
                        continue;
                    }
                    RenderType type = layer.getKey();
                    BufferBuilder builder = builder(SCRATCH, type);
                    moving.recorder.replay(builder, 0.0F, 0.0F, 0.0F);
                    MeshData mesh = builder.build();
                    if (mesh == null) {
                        continue;
                    }
                    try (mesh) {
                        //#if MC >= 26.4
                        VertexFormat format = type.format();
                        //#else
                        VertexFormat format = mesh.drawState().format();
                        //#endif
                        if (mesh.drawState().vertexCount() * VertexRecorder.STRIDE != moving.recorder.data.size()) {
                            throw new IllegalStateException("moving layer changed its vertex count");
                        }
                        int tangent = offset(format, "at_tangent");
                        int size = moving.recorder.data.size();
                        float[] a = moving.recorder.data.elements();
                        for (int part = 0; part < moving.flags.size(); part++) {
                            if (shapes.containsKey(moving.flags.get(part))) {
                                continue;
                            }
                            int from = moving.starts.getInt(part);
                            int period = moving.recorder.period(from, part + 1 < moving.flags.size() ? moving.starts.getInt(part + 1) : size);
                            float[] shape = new float[period / VertexRecorder.STRIDE * 6];
                            for (int i = from, k = 0; k < shape.length; i += VertexRecorder.STRIDE, k += 6) {
                                shape[k] = a[i];
                                shape[k + 1] = a[i + 1];
                                shape[k + 2] = a[i + 2];
                                shape[k + 3] = a[i + 8];
                                shape[k + 4] = a[i + 9];
                                shape[k + 5] = a[i + 10];
                            }
                            shapes.put(moving.flags.get(part), shape);
                        }
                        ByteBuffer bytes = MemoryUtil.memAlloc(mesh.vertexBuffer().remaining());
                        MemoryUtil.memCopy(MemoryUtil.memAddress(mesh.vertexBuffer()), MemoryUtil.memAddress(bytes), bytes.remaining());
                        templates.add(new Template(type, group.id, moving, bytes, format.getVertexSize(), offset(format, "Position"), offset(format, "Normal"),
                                tangent, mesh.drawState().indexType(), mesh.drawState().indexCount(), mesh.drawState()));
                    }
                }
            }
        } finally {
            IrisCompat.setBlockEntity(0);
        }
    }

    private void patch(Template template, ByteBuffer data, int first, int last, PoseStack.Pose base, Vector3f vector, float ox, float oy, float oz, long gameTime,
                       float partialTick) {
        BakedBlocks.MovingLayer moving = template.layer;
        float[] a = moving.recorder.data.elements();
        int size = moving.recorder.data.size();
        long address = MemoryUtil.memAddress(data);
        int stride = template.stride;
        int start = moving.starts.getInt(first) / VertexRecorder.STRIDE * stride;
        int end = (last < moving.starts.size() ? moving.starts.getInt(last) : size) / VertexRecorder.STRIDE * stride;
        MemoryUtil.memCopy(MemoryUtil.memAddress(template.bytes) + start, address + start, end - start);
        for (int part = first; part < last; part++) {
            BakedBlocks.Flag flag = moving.flags.get(part);
            int from = moving.starts.getInt(part);
            int to = part + 1 < moving.starts.size() ? moving.starts.getInt(part + 1) : size;
            float[] shape = shapes.get(flag);
            float[] moved = moved(flag, shape, base, vector, ox, oy, oz, gameTime, partialTick);
            Matrix3f normal = flag.normal;
            int period = shape.length;
            for (int i = from, k = 0; i < to; i += VertexRecorder.STRIDE, k += 6) {
                if (k == period) {
                    k = 0;
                }
                long at = address + (long) (i / VertexRecorder.STRIDE) * stride;
                if (a[i] == shape[k] && a[i + 1] == shape[k + 1] && a[i + 2] == shape[k + 2] && a[i + 8] == shape[k + 3] && a[i + 9] == shape[k + 4]
                        && a[i + 10] == shape[k + 5]) {
                    MemoryUtil.memPutFloat(at + template.position, moved[k]);
                    MemoryUtil.memPutFloat(at + template.position + 4, moved[k + 1]);
                    MemoryUtil.memPutFloat(at + template.position + 8, moved[k + 2]);
                    MemoryUtil.memPutByte(at + template.normal, normalByte(moved[k + 3]));
                    MemoryUtil.memPutByte(at + template.normal + 1, normalByte(moved[k + 4]));
                    MemoryUtil.memPutByte(at + template.normal + 2, normalByte(moved[k + 5]));
                } else {
                    flag.pose.transformPosition(vector.set(a[i], a[i + 1], a[i + 2]));
                    MemoryUtil.memPutFloat(at + template.position, vector.x);
                    MemoryUtil.memPutFloat(at + template.position + 4, vector.y);
                    MemoryUtil.memPutFloat(at + template.position + 8, vector.z);
                    normal.transform(vector.set(a[i + 8], a[i + 9], a[i + 10])).normalize();
                    MemoryUtil.memPutByte(at + template.normal, normalByte(vector.x));
                    MemoryUtil.memPutByte(at + template.normal + 1, normalByte(vector.y));
                    MemoryUtil.memPutByte(at + template.normal + 2, normalByte(vector.z));
                }
                if (template.tangent >= 0) {
                    long t = at + template.tangent;
                    float x = MemoryUtil.memGetByte(t) / 127.0F;
                    float y = MemoryUtil.memGetByte(t + 1) / 127.0F;
                    float z = MemoryUtil.memGetByte(t + 2) / 127.0F;
                    MemoryUtil.memPutByte(t, tangentByte(normal.m00 * x + normal.m10 * y + normal.m20 * z));
                    MemoryUtil.memPutByte(t + 1, tangentByte(normal.m01 * x + normal.m11 * y + normal.m21 * z));
                    MemoryUtil.memPutByte(t + 2, tangentByte(normal.m02 * x + normal.m12 * y + normal.m22 * z));
                }
            }
        }
    }

    private float[] moved(BakedBlocks.Flag flag, float[] shape, PoseStack.Pose base, Vector3f vector, float ox, float oy, float oz, long gameTime,
                          float partialTick) {
        float[] moved = movedShapes.get(flag);
        if (moved == null) {
            flag.update(base, ox, oy, oz, gameTime, partialTick);
            moved = new float[shape.length];
            for (int k = 0; k < shape.length; k += 6) {
                flag.pose.transformPosition(vector.set(shape[k], shape[k + 1], shape[k + 2]));
                moved[k] = vector.x;
                moved[k + 1] = vector.y;
                moved[k + 2] = vector.z;
                flag.normal.transform(vector.set(shape[k + 3], shape[k + 4], shape[k + 5])).normalize();
                moved[k + 3] = vector.x;
                moved[k + 4] = vector.y;
                moved[k + 5] = vector.z;
            }
            movedShapes.put(flag, moved);
        }
        return moved;
    }

    private static byte tangentByte(float value) {
        return (byte) (int) (Math.clamp(value, -1.0F, 1.0F) * 127.0F);
    }

    private static void retire(Part part) {
        //#if MC >= 1.21.5
        RETIRED.add(part.vertices::close);
        //#else
        RETIRED.add(part.buffer::close);
        //#endif
    }

    //#if MC < 1.21.5
    private static VertexBuffer upload(Template template, ByteBuffer data) {
        int size = data.remaining();
        MemoryUtil.memCopy(MemoryUtil.memAddress(data), SCRATCH.reserve(size), size);
        VertexBuffer buffer = new VertexBuffer(BufferUsage.DYNAMIC_WRITE);
        buffer.bind();
        buffer.upload(new MeshData(SCRATCH.build(), template.drawState));
        VertexBuffer.unbind();
        return buffer;
    }
    //#endif

    private static int offset(VertexFormat format, String name) {
        //#if MC >= 26.2
        VertexFormatElement element = format.getElement(name);
        return element == null ? -1 : element.offset();
        //#else
        for (VertexFormatElement element : format.getElements()) {
            if (name.equals(format.getElementName(element))) {
                return format.getOffset(element);
            }
        }
        return -1;
        //#endif
    }

    private static byte normalByte(float value) {
        return (byte) ((int) (Math.clamp(value, -1.0F, 1.0F) * 127.0F) & 0xFF);
    }

    private boolean anchor(BakedBlocks.Section section, float x, float y, float z, boolean[] mask) {
        //#if MC < 1.21.6
        FogParameters fog = RenderSystem.getShaderFog();
        if (fog.shape() == FogShape.CYLINDER) {
            FogRange.set(1.0F, 0.0F, fog.start(), fog.end());
        } else {
            FogRange.set(fog.start(), fog.end(), Float.MAX_VALUE, Float.MAX_VALUE);
        }
        //#endif
        boolean all = !built;
        if (built && !same(mask, section.memberCount())) {
            if (outOfBudget()) {
                return false;
            }
            all = true;
        } else if (built) {
            if (!camera) {
                return true;
            }
            double sx = anchorX - section.originX + x;
            double sy = anchorY - section.originY + y;
            double sz = anchorZ - section.originZ + z;
            double shift = fogged ? FogRange.shift(far(section, x, y, z)) : Math.max(SORT_SHIFT, SORT_SHIFT_PER_BLOCK * near(section, x, y, z));
            if (sx * sx + sy * sy + sz * sz <= shift * shift || outOfBudget()) {
                return true;
            }
        }
        double ax = section.originX - (double) x;
        double ay = section.originY - (double) y;
        double az = section.originZ - (double) z;
        long start = System.nanoTime();
        try {
            members = mask == null ? null : Arrays.copyOf(mask, section.memberCount());
            build(section, ax, ay, az, all);
            anchorSpent += System.nanoTime() - start;
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not keep baked blocks on the GPU, they are copied each frame instead", e);
            broken = true;
            close();
            return false;
        }
        return true;
    }

    private static boolean outOfBudget() {
        return budget <= 0 || anchorSpent > ANCHOR_NANOS;
    }

    private static double far(BakedBlocks.Section section, float x, float y, float z) {
        double fx = Math.max(Math.abs(section.minX - section.originX + x), Math.abs(section.maxX - section.originX + x)) + 1.0;
        double fy = Math.max(Math.abs(section.minY - section.originY + y), Math.abs(section.maxY - section.originY + y)) + 1.0;
        double fz = Math.max(Math.abs(section.minZ - section.originZ + z), Math.abs(section.maxZ - section.originZ + z)) + 1.0;
        return Math.max(Math.sqrt(fx * fx + fz * fz), fy);
    }

    private static double near(BakedBlocks.Section section, float x, float y, float z) {
        double nx = Math.max(0.0, Math.max(section.minX - section.originX + x, section.originX - section.maxX - x));
        double ny = Math.max(0.0, Math.max(section.minY - section.originY + y, section.originY - section.maxY - y));
        double nz = Math.max(0.0, Math.max(section.minZ - section.originZ + z, section.originZ - section.maxZ - z));
        return Math.sqrt(nx * nx + ny * ny + nz * nz);
    }

    //#if MC >= 1.21.6
    private static RenderPipeline fog(BakedBlocks.Section section, RenderType type) {
        if (section.shaders) {
            return null;
        }
        RenderType target = target(type);
        return target == null ? null : FlagShader.fog(pipeline(target), false);
    }
    //#endif

    private void build(BakedBlocks.Section section, double ax, double ay, double az, boolean all) {
        builds++;
        if (all) {
            close();
        } else {
            closeCamera();
        }
        camera = false;
        fogged = false;
        anchorX = ax;
        anchorY = ay;
        anchorZ = az;
        float ox = (float) (section.originX - ax);
        float oy = (float) (section.originY - ay);
        float oz = (float) (section.originZ - az);
        try {
            for (BakedBlocks.Group group : section.groups) {
                if (section.shaders) {
                    IrisCompat.setIds(group.id);
                }
                for (Map.Entry<RenderType, VertexRecorder> layer : group.layers.entrySet()) {
                    VertexRecorder recorder = layer.getValue();
                    if (recorder.data.isEmpty()) {
                        continue;
                    }
                    RenderType type = layer.getKey();
                    //#if MC >= 1.21.6
                    RenderPipeline fog = fog(section, type);
                    boolean fixed = fog != null && !type.sortOnUpload();
                    //#else
                    boolean fixed = false;
                    //#endif
                    if (fixed && !all) {
                        continue;
                    }
                    if (!fixed) {
                        camera = true;
                        //#if MC >= 1.21.6
                        fogged |= fog == null;
                        //#else
                        fogged = true;
                        //#endif
                    }
                    BufferBuilder builder = builder(SCRATCH, type);
                    if (members != null) {
                        recorder.replay(builder, members, null, null, fixed ? 0.0F : ox, fixed ? 0.0F : oy, fixed ? 0.0F : oz);
                    } else if (fixed) {
                        recorder.replay(builder, 0.0F, 0.0F, 0.0F);
                    } else {
                        recorder.replay(builder, ox, oy, oz);
                    }
                    //#if MC >= 1.21.6
                    upload(type, fog, builder, null, group.id, fixed, fog != null);
                    //#else
                    upload(type, builder, group.id);
                    //#endif
                }
            }
        } finally {
            if (section.shaders) {
                IrisCompat.setBlockEntity(0);
                IrisCompat.resetIds(section.entity);
            }
        }
        animated = !section.shaders && animate(section, ox, oy, oz);
        built = true;
    }

    //#if MC >= 1.21.6
    private void upload(RenderType type, RenderPipeline pipeline, BufferBuilder builder, GpuBuffer flags, int group, boolean fixed, boolean fog) {
        MeshData mesh = builder.build();
        if (mesh == null) {
            return;
        }
        try (mesh) {
            budget -= mesh.drawState().vertexCount();
            uploads += mesh.drawState().vertexCount();
            //#if MC >= 26.4
            ByteBufferBuilder.Result sorted = type.sortOnUpload() ? sortQuads(mesh, type.format()) : null;
            java.nio.ByteBuffer indexData = sorted != null ? sorted.byteBuffer() : mesh.indexBuffer();
            //#else
            if (type.sortOnUpload()) {
                mesh.sortQuads(SCRATCH, RenderSystem.getProjectionType().vertexSorting());
            }
            java.nio.ByteBuffer indexData = mesh.indexBuffer();
            //#endif
            List<Runnable> owner = fixed ? fixedBuffers : buffers;
            GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "Voltum baked vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            owner.add(vertices::close);
            GpuBuffer indices = null;
            if (indexData != null) {
                indices = RenderSystem.getDevice().createBuffer(() -> "Voltum baked indices", GpuBuffer.USAGE_INDEX, indexData);
                owner.add(indices::close);
            }
            //#if MC >= 26.4
            if (sorted != null) {
                sorted.close();
            }
            //#endif
            parts.add(new Part(type, pipeline, vertices, indices, mesh.drawState().indexType(), mesh.drawState().indexCount(), flags, group, fixed, fog));
        }
    }
    //#elif MC >= 1.21.5
    private void upload(RenderType type, BufferBuilder builder, int group) {
        MeshData mesh = builder.build();
        if (mesh == null) {
            return;
        }
        try (mesh) {
            budget -= mesh.drawState().vertexCount();
            uploads += mesh.drawState().vertexCount();
            if (type.sortOnUpload()) {
                mesh.sortQuads(SCRATCH, RenderSystem.getProjectionType().vertexSorting());
            }
            GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "Voltum baked vertices", BufferType.VERTICES, BufferUsage.STATIC_WRITE, mesh.vertexBuffer());
            buffers.add(vertices::close);
            GpuBuffer indices = null;
            if (mesh.indexBuffer() != null) {
                indices = RenderSystem.getDevice().createBuffer(() -> "Voltum baked indices", BufferType.INDICES, BufferUsage.STATIC_WRITE, mesh.indexBuffer());
                buffers.add(indices::close);
            }
            parts.add(new Part(type, vertices, indices, mesh.drawState().indexType(), mesh.drawState().indexCount(), group, false));
        }
    }
    //#else
    private void upload(RenderType type, BufferBuilder builder, int group) {
        MeshData mesh = builder.build();
        if (mesh == null) {
            return;
        }
        budget -= mesh.drawState().vertexCount();
        uploads += mesh.drawState().vertexCount();
        if (type.sortOnUpload()) {
            mesh.sortQuads(SCRATCH, RenderSystem.getProjectionType().vertexSorting());
        }
        VertexBuffer buffer = new VertexBuffer(BufferUsage.STATIC_WRITE);
        buffers.add(buffer::close);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        parts.add(new Part(type, buffer, group, false));
    }
    //#endif

    //#if MC < 1.21.6
    private boolean animate(BakedBlocks.Section section, float ox, float oy, float oz) {
        return false;
    }
    //#else
    private boolean animate(BakedBlocks.Section section, float ox, float oy, float oz) {
        Reference2IntOpenHashMap<BakedBlocks.Flag> indices = new Reference2IntOpenHashMap<>();
        Reference2IntOpenHashMap<BakedBlocks.Flag> overlays = new Reference2IntOpenHashMap<>();
        Reference2ObjectOpenHashMap<RenderType, RenderPipeline> pipelines = new Reference2ObjectOpenHashMap<>();
        Set<RenderType> fogs = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BakedBlocks.Group group : section.groups) {
            for (Map.Entry<RenderType, BakedBlocks.MovingLayer> layer : group.moving.entrySet()) {
                BakedBlocks.MovingLayer moving = layer.getValue();
                if (moving.recorder.data.isEmpty()) {
                    continue;
                }
                RenderType type = layer.getKey();
                if (!flagInputs(type)) {
                    return false;
                }
                RenderPipeline base = pipeline(target(type));
                RenderPipeline pipeline = FlagShader.fog(base, true);
                if (pipeline == null) {
                    pipeline = FlagShader.pipeline(base);
                    fogged = true;
                } else {
                    fogs.add(type);
                }
                if (pipeline == null) {
                    return false;
                }
                pipelines.put(type, pipeline);
                for (int part = 0; part < moving.flags.size(); part++) {
                    BakedBlocks.Flag flag = moving.flags.get(part);
                    if (!indices.containsKey(flag)) {
                        indices.put(flag, indices.size());
                        overlays.put(flag, Float.floatToRawIntBits(moving.recorder.data.getFloat(moving.starts.getInt(part) + 6)));
                    }
                }
            }
        }
        if (pipelines.isEmpty()) {
            return true;
        }
        if (indices.size() > FlagShader.MAX_FLAGS) {
            return false;
        }
        ByteBuffer data = MemoryUtil.memCalloc(FlagShader.MAX_FLAGS * 32);
        try {
            for (Reference2IntOpenHashMap.Entry<BakedBlocks.Flag> entry : indices.reference2IntEntrySet()) {
                if (!describe(entry.getKey(), overlays.getInt(entry.getKey()), data, entry.getIntValue() * 32, ox, oy, oz)) {
                    return false;
                }
            }
            GpuBuffer flags = RenderSystem.getDevice().createBuffer(() -> "Voltum banner flags", GpuBuffer.USAGE_UNIFORM, data);
            buffers.add(flags::close);
            for (BakedBlocks.Group group : section.groups) {
                for (Map.Entry<RenderType, BakedBlocks.MovingLayer> layer : group.moving.entrySet()) {
                    BakedBlocks.MovingLayer moving = layer.getValue();
                    if (moving.recorder.data.isEmpty()) {
                        continue;
                    }
                    RenderType type = layer.getKey();
                    BufferBuilder builder = builder(SCRATCH, type);
                    still(moving, indices, members, builder, ox, oy, oz);
                    camera = true;
                    upload(type, pipelines.get(type), builder, flags, group.id, false, fogs.contains(type));
                }
            }
        } finally {
            MemoryUtil.memFree(data);
        }
        return true;
    }

    private static boolean describe(BakedBlocks.Flag flag, int overlay, ByteBuffer data, int offset, float ox, float oy, float oz) {
        Vector3f pivot = flag.pivot.getTranslation(new Vector3f());
        Vector3f axis = flag.pivot.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).normalize();
        Vector3f probe = new Vector3f(pivot).add(0.3F, 0.7F, -0.4F);
        Vector3f expected = new Matrix4f(flag.pivot).rotateX(0.2F).mul(new Matrix4f(flag.pivot).invert()).transformPosition(new Vector3f(probe));
        if (expected.distance(rotate(probe, pivot, axis, 0.2F)) > 1.0E-3F) {
            axis.negate();
            if (expected.distance(rotate(probe, pivot, axis, 0.2F)) > 1.0E-3F) {
                return false;
            }
        }
        data.putFloat(offset, pivot.x + ox);
        data.putFloat(offset + 4, pivot.y + oy);
        data.putFloat(offset + 8, pivot.z + oz);
        data.putFloat(offset + 12, (float) Math.floorMod(flag.seed, 100L));
        data.putFloat(offset + 16, axis.x);
        data.putFloat(offset + 20, axis.y);
        data.putFloat(offset + 24, axis.z);
        data.putFloat(offset + 28, (float) overlay);
        return true;
    }

    private static Vector3f rotate(Vector3f point, Vector3f pivot, Vector3f axis, float angle) {
        Vector3f v = new Vector3f(point).sub(pivot);
        float s = (float) Math.sin(angle);
        float c = (float) Math.cos(angle);
        Vector3f cross = new Vector3f(axis).cross(v).mul(s);
        Vector3f along = new Vector3f(axis).mul(axis.dot(v) * (1.0F - c));
        return v.mul(c).add(cross).add(along).add(pivot);
    }

    private static void still(BakedBlocks.MovingLayer moving, Reference2IntOpenHashMap<BakedBlocks.Flag> indices, boolean[] members, BufferBuilder builder,
                              float ox, float oy, float oz) {
        float[] a = moving.recorder.data.elements();
        int size = moving.recorder.data.size();
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        Matrix3f normals = new Matrix3f();
        for (int part = 0; part < moving.flags.size(); part++) {
            if (members != null && !members[moving.members.getInt(part)]) {
                continue;
            }
            BakedBlocks.Flag flag = moving.flags.get(part);
            Matrix4f still = new Matrix4f(flag.pivot).mul(flag.inverse);
            still.normal(normals);
            int index = indices.getInt(flag);
            int to = part + 1 < moving.starts.size() ? moving.starts.getInt(part + 1) : size;
            for (int i = moving.starts.getInt(part); i < to; i += VertexRecorder.STRIDE) {
                still.transformPosition(position.set(a[i], a[i + 1], a[i + 2]));
                normals.transform(normal.set(a[i + 8], a[i + 9], a[i + 10])).normalize();
                builder.addVertex(position.x + ox, position.y + oy, position.z + oz, Float.floatToRawIntBits(a[i + 3]), a[i + 4], a[i + 5], index,
                        Float.floatToRawIntBits(a[i + 7]), normal.x, normal.y, normal.z);
            }
        }
    }

    //#endif

    void close() {
        for (Part part : movingParts) {
            retire(part);
        }
        movingParts.clear();
        movingFrame = -1;
        for (Template template : templates) {
            MemoryUtil.memFree(template.bytes);
        }
        templates.clear();
        shapes.clear();
        angles.clear();
        RETIRED.addAll(buffers);
        buffers.clear();
        RETIRED.addAll(fixedBuffers);
        fixedBuffers.clear();
        parts.clear();
        built = false;
        animated = false;
        usableKey = -1;
    }

    private void closeCamera() {
        RETIRED.addAll(buffers);
        buffers.clear();
        parts.removeIf(part -> !part.fixed);
        animated = false;
    }

    private static void release() {
        for (Runnable buffer : RETIRED) {
            buffer.run();
        }
        RETIRED.clear();
    }

    private static Batch batch(RenderType type) {
        return batch(type, 0);
    }

    private static Batch batch(RenderType type, int group) {
        return batch(type, group, false);
    }

    private static Batch batch(RenderType type, int group, boolean entity) {
        boolean shadow = Shaders.shadowPass();
        Batch batch;
        if (entity) {
            batch = (shadow ? SHADOW_ENTITIES : MAIN_ENTITIES).computeIfAbsent(type, Batch::new);
            batch.entity = true;
        } else if (group == 0) {
            batch = (shadow ? SHADOW_BATCHES : MAIN_BATCHES).computeIfAbsent(type, Batch::new);
        } else {
            batch = (shadow ? SHADOW_GROUPS : MAIN_GROUPS).computeIfAbsent(new GroupKey(type, group), key -> new Batch(key.type));
            batch.group = group;
        }
        if (!batch.queued) {
            batch.queued = true;
            (shadow ? SHADOW : MAIN).add(batch);
        }
        return batch;
    }

    private record GroupKey(RenderType type, int group) {
    }

    //#if MC >= 1.21.6
    private static Vector3fc offset(Matrix4f pose) {
        return new Vector3f(pose.m30(), pose.m31(), pose.m32());
    }
    //#endif

    private static List<Batch> order() {
        return Shaders.shadowPass() ? SHADOW : MAIN;
    }

    private static RenderType target(RenderType type) {
        //#if MC >= 1.21.11 || MC < 1.21.6
        return type;
        //#else
        //#if MC < 1.21.9
        if (Shaders.active()) {
            type = IrisCompat.unwrap(type);
        }
        //#endif
        if (type instanceof UnsortedRenderType unsorted) {
            type = unsorted.base();
        }
        return type instanceof RenderType.CompositeRenderType ? type : null;
        //#endif
    }

    //#if MC >= 26.4
    private static ByteBufferBuilder.Result sortQuads(MeshData mesh, VertexFormat format) {
        int vertexCount = mesh.drawState().vertexCount();
        CompactVectorArray centroids = new CompactVectorArray(vertexCount / 4);
        MeshData.decodeQuadCentroids(mesh.vertexBuffer(), vertexCount, format, centroids, 0);
        return new MeshData.SortState(centroids, mesh.drawState().indexType()).buildSortedIndexBuffer(SCRATCH, RenderSystem.getProjectionType().vertexSorting());
    }
    //#endif

    //#if MC >= 1.21.6
    private static RenderPipeline pipeline(RenderType type) {
        //#if MC >= 26.4
        return type.state.pipelineProvider.apply(null);
        //#elif MC >= 1.21.11
        return type.pipeline();
        //#else
        return ((RenderType.CompositeRenderType) type).renderPipeline;
        //#endif
    }

    //#endif

    //#if MC < 26.3 && MC >= 1.21.6
    private static RenderTarget output(RenderType type) {
        //#if MC >= 26.2
        return type.outputTarget().getRenderTarget();
        //#elif MC >= 1.21.11
        return type.state.outputTarget.getRenderTarget();
        //#else
        return ((RenderType.CompositeRenderType) type).state.outputState.getRenderTarget();
        //#endif
    }

    private static DynamicUniforms.Transform transform(Matrix4f modelView, Matrix4f textures) {
        return transform(modelView, textures, NO_OFFSET);
    }

    private static DynamicUniforms.Transform transform(Matrix4f modelView, Matrix4f textures, Vector3fc offset) {
        //#if MC >= 1.21.11
        return new DynamicUniforms.Transform(modelView, WHITE, offset, textures);
        //#else
        return new DynamicUniforms.Transform(modelView, WHITE, offset, textures, RenderSystem.getShaderLineWidth());
        //#endif
    }
    //#endif

    static void beginFrame() {
        frame++;
        lastDraws = draws;
        draws = 0;
        budget = ANCHOR_BUDGET;
        anchorSpent = 0L;
        for (Batch batch : MAIN) {
            reset(batch);
        }
        for (Batch batch : SHADOW) {
            reset(batch);
        }
        MAIN.clear();
        SHADOW.clear();
        release();
    }

    //#if MC >= 26.3
    static void prepare() {
        if (order().isEmpty()) {
            return;
        }
        try {
            for (Batch batch : order()) {
                if (!broken) {
                    prepare(batch);
                }
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not draw baked blocks from the GPU, they are copied each frame instead", e);
            broken = true;
        }
    }

    private static void prepare(Batch batch) {
        MeshData moving = batch.moving == null ? null : batch.moving.build();
        batch.moving = null;
        int count = batch.parts.size() + (moving == null ? 0 : 1);
        if (count == 0) {
            return;
        }
        if (batch.type.sortOnUpload() && batch.parts.size() > 1) {
            sortBackToFront(batch);
        }
        RenderType type = batch.type;
        batch.prepared = type.prepare();
        Matrix4f modelView = RenderSystem.getModelViewMatrixCopy();
        Consumer<Matrix4f> layering = type.state.layeringTransform.getModifier();
        if (layering != null) {
            layering.accept(modelView);
        }
        Matrix4f textures = type.state.textureTransform.createMatrix();
        DynamicGpuData.Transform[] transforms = new DynamicGpuData.Transform[count];
        int sequential = 0;
        for (int i = 0; i < batch.parts.size(); i++) {
            Part part = batch.parts.get(i);
            Matrix4f pose = batch.shifts.get(i).pose();
            transforms[i] = new DynamicGpuData.Transform(new Matrix4f(modelView).mul(pose), WHITE, part.fog ? offset(pose) : NO_OFFSET, textures);
            if (part.indices == null) {
                sequential = Math.max(sequential, part.indexCount);
            }
        }
        if (moving != null) {
            try (moving) {
                transforms[count - 1] = new DynamicGpuData.Transform(new Matrix4f(modelView), WHITE, NO_OFFSET, textures);
                batch.movingVertices = RenderSystem.getDevice().createBuffer(() -> "Voltum moving vertices", GpuBuffer.USAGE_VERTEX, moving.vertexBuffer());
                RETIRED.add(batch.movingVertices::close);
                batch.movingCount = moving.drawState().indexCount();
                sequential = Math.max(sequential, batch.movingCount);
            }
        }
        if (sequential > 0) {
            RenderSystem.AutoStorageIndexBuffer indices = sequential(type);
            batch.sequentialBuffer = indices.getBuffer(sequential);
            batch.sequentialType = indices.type();
        }
        batch.slices = RenderSystem.getDynamicUniforms().writeTransforms(transforms);
    }

    static void draw(RenderPass pass, boolean sorted, OitStage stage, boolean last) {
        if (order().isEmpty()) {
            return;
        }
        try {
            for (Batch batch : order()) {
                if (!broken && batch.slices != null && translucent(batch.type) == sorted) {
                    draw(pass, batch, stage);
                }
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not draw baked blocks from the GPU, they are copied each frame instead", e);
            broken = true;
        } finally {
            if (last || broken) {
                order().removeIf(batch -> {
                    if (broken || translucent(batch.type) == sorted) {
                        reset(batch);
                        return true;
                    }
                    return false;
                });
                if (MAIN.isEmpty() && SHADOW.isEmpty()) {
                    release();
                }
            }
        }
    }

    private static void draw(RenderPass pass, Batch batch, OitStage stage) {
        PreparedRenderType prepared = batch.prepared;
        //#if MC >= 26.4
        RenderPipeline base = prepared.pipelineProvider().apply(stage);
        if (base == null) {
            return;
        }
        //#else
        RenderPipeline base = stage == null ? prepared.pipeline() : prepared.oitPipelineSet().getPipeline(stage);
        //#endif
        pass.pushDebugGroup(() -> "Voltum baked blocks");
        boolean iris = Shaders.active();
        if (iris) {
            IrisCompat.beginPhase(batch.entity);
        }
        try {
            drawParts(pass, batch, prepared, base, iris);
        } finally {
            if (iris) {
                IrisCompat.resetIds(batch.entity);
                IrisCompat.endPhase(batch.entity);
            }
            pass.popDebugGroup();
        }
    }

    private static void drawParts(RenderPass pass, Batch batch, PreparedRenderType prepared, RenderPipeline base, boolean iris) {
        RenderPipeline current = null;
        for (int i = 0; i < batch.parts.size(); i++) {
            Part part = batch.parts.get(i);
            RenderPipeline pipeline = part.fog ? FlagShader.fog(base, part.flags != null) : null;
            if (pipeline == null) {
                pipeline = part.flags != null ? FlagShader.pipeline(base) : base;
            }
            if (pipeline == null) {
                continue;
            }
            if (pipeline != current) {
                //#if MC >= 26.4
                if (!use(pass, prepared, pipeline)) {
                    if (pipeline == base) {
                        throw new IllegalStateException("Could not compile " + base.getLocation());
                    }
                    FlagShader.invalid(pipeline);
                    current = null;
                    continue;
                }
                //#else
                use(pass, prepared, pipeline);
                //#endif
                current = pipeline;
            }
            if (part.flags != null) {
                pass.setUniform(FlagShader.UNIFORM, part.flags);
            }
            if (iris) {
                IrisCompat.setIds(part.group);
            }
            pass.setUniform("DynamicTransforms", batch.slices[i]);
            if (part.indices != null) {
                draw(pass, part.vertices, part.indices, part.indexType, part.indexCount);
            } else {
                draw(pass, part.vertices, batch.sequentialBuffer, batch.sequentialType, part.indexCount);
            }
            draws++;
        }
        if (batch.movingVertices != null) {
            if (current != base) {
                //#if MC >= 26.4
                if (!use(pass, prepared, base)) {
                    throw new IllegalStateException("Could not compile " + base.getLocation());
                }
                //#else
                use(pass, prepared, base);
                //#endif
            }
            if (iris) {
                IrisCompat.setBlockEntity(batch.group);
            }
            pass.setUniform("DynamicTransforms", batch.slices[batch.slices.length - 1]);
            draw(pass, batch.movingVertices, batch.sequentialBuffer, batch.sequentialType, batch.movingCount);
        }
    }

    //#if MC >= 26.4
    private static boolean use(RenderPass pass, PreparedRenderType prepared, RenderPipeline pipeline) {
        CompiledRenderPipeline compiled = RenderSystem.getCompiledPipelineNullable(pipeline, pass.activeSubpass());
        if (compiled == null) {
            return false;
        }
        pass.setPipeline(compiled);
        RenderSystem.bindDefaultUniforms(pass);
        for (PreparedRenderType.Texture texture : prepared.textures()) {
            pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
        }
        return true;
    }
    //#else
    private static void use(RenderPass pass, PreparedRenderType prepared, RenderPipeline pipeline) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        if (prepared.scissorState().enabled()) {
            pass.enableScissor(prepared.scissorState().x(), prepared.scissorState().y(), prepared.scissorState().width(), prepared.scissorState().height());
        }
        RenderSystem.bindDefaultUniforms(pass);
        for (PreparedRenderType.Texture texture : prepared.textures()) {
            pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
        }
    }
    //#endif

    private static void draw(RenderPass pass, GpuBuffer vertices, GpuBuffer indices, IndexType indexType, int indexCount) {
        pass.setVertexBuffer(0, vertices.slice());
        pass.setIndexBuffer(indices, indexType);
        pass.drawIndexed(indexCount, 1, 0, 0, 0);
    }

    static void flush(boolean sorted) {
    }
    //#else
    static void flush(boolean sorted) {
        flush(sorted, false);
    }

    static void flushLate() {
        flush(true, true);
    }

    private static void flush(boolean sorted, boolean late) {
        if (order().isEmpty()) {
            return;
        }
        try {
            for (Batch batch : order()) {
                if (!broken && translucent(batch.type) == sorted && late(batch.type) == late) {
                    draw(batch);
                }
            }
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not draw baked blocks from the GPU, they are copied each frame instead", e);
            broken = true;
        } finally {
            order().removeIf(batch -> {
                if (broken || translucent(batch.type) == sorted && late(batch.type) == late) {
                    reset(batch);
                    return true;
                }
                return false;
            });
            if (MAIN.isEmpty() && SHADOW.isEmpty()) {
                release();
            }
        }
    }

    //#endif

    private static void reset(Batch batch) {
        //#if MC >= 26.3
        batch.prepared = null;
        batch.slices = null;
        batch.movingVertices = null;
        batch.sequentialBuffer = null;
        //#endif
        batch.queued = false;
        batch.parts.clear();
        batch.shifts.clear();
        if (batch.moving != null) {
            MeshData leftover = batch.moving.build();
            if (leftover != null) {
                leftover.close();
            }
            batch.moving = null;
        }
    }

    private static void sortBackToFront(Batch batch) {
        int size = batch.parts.size();
        int[] order = new int[size];
        float[] distances = new float[size];
        boolean sorted = true;
        for (int i = 0; i < size; i++) {
            order[i] = i;
            distances[i] = batch.shifts.get(i).distance();
            sorted &= i == 0 || distances[i] <= distances[i - 1];
        }
        if (sorted) {
            return;
        }
        IntArrays.mergeSort(order, (a, b) -> Float.compare(distances[b], distances[a]));
        Part[] parts = batch.parts.toArray(new Part[0]);
        Placement[] shifts = batch.shifts.toArray(new Placement[0]);
        for (int i = 0; i < size; i++) {
            batch.parts.set(i, parts[order[i]]);
            batch.shifts.set(i, shifts[order[i]]);
        }
    }

    //#if MC < 1.21.6
    private static void draw(Batch batch) {
        MeshData moving = batch.moving == null ? null : batch.moving.build();
        batch.moving = null;
        if (batch.type.sortOnUpload() && batch.parts.size() > 1) {
            sortBackToFront(batch);
        }
        RenderType type = batch.type;
        if (!batch.parts.isEmpty()) {
            boolean iris = Shaders.active();
            RenderType state = iris && !batch.entity ? IrisCompat.wrap(type) : type;
            if (iris && batch.entity && !insideEntities) {
                IrisCompat.beginPhase(true);
            }
            state.setupRenderState();
            try {
                //#if MC >= 1.21.5
                draw(type, batch, iris);
                //#else
                CompiledShaderProgram shader = RenderSystem.getShader();
                Matrix4f modelView = RenderSystem.getModelViewMatrix();
                for (int i = 0; i < batch.parts.size(); i++) {
                    Part part = batch.parts.get(i);
                    if (iris) {
                        IrisCompat.setIds(part.group);
                    }
                    part.buffer.bind();
                    part.buffer.drawWithShader(new Matrix4f(modelView).mul(batch.shifts.get(i).pose()), RenderSystem.getProjectionMatrix(), shader);
                    draws++;
                }
                VertexBuffer.unbind();
                //#endif
            } finally {
                state.clearRenderState();
                if (iris) {
                    IrisCompat.resetIds(batch.entity);
                    if (batch.entity && !insideEntities) {
                        IrisCompat.endPhase(true);
                    }
                }
            }
        }
        if (moving != null) {
            if (Shaders.active()) {
                IrisCompat.setBlockEntity(batch.group);
                IrisCompat.wrap(type).draw(moving);
                IrisCompat.setBlockEntity(0);
            } else {
                type.draw(moving);
            }
        }
    }

    //#if MC >= 1.21.5
    private static void draw(RenderType type, Batch batch, boolean iris) {
        int sequential = 0;
        for (Part part : batch.parts) {
            if (part.indices == null) {
                sequential = Math.max(sequential, part.indexCount);
            }
        }
        GpuBuffer sequentialBuffer = null;
        IndexType sequentialType = null;
        if (sequential > 0) {
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(type.mode());
            sequentialBuffer = indices.getBuffer(sequential);
            sequentialType = indices.type();
        }
        RenderTarget target = type.getRenderTarget();
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(target.getColorTexture(), OptionalInt.empty(), target.useDepth ? target.getDepthTexture() : null, OptionalDouble.empty())) {
            pass.setPipeline(type.getRenderPipeline());
            if (RenderSystem.SCISSOR_STATE.isEnabled()) {
                pass.enableScissor(RenderSystem.SCISSOR_STATE);
            }
            for (int i = 0; i < 12; i++) {
                GpuTexture texture = RenderSystem.getShaderTexture(i);
                if (texture != null) {
                    pass.bindSampler("Sampler" + i, texture);
                }
            }
            for (int i = 0; i < batch.parts.size(); i++) {
                Part part = batch.parts.get(i);
                if (iris) {
                    IrisCompat.setIds(part.group);
                }
                stack.pushMatrix();
                stack.mul(batch.shifts.get(i).pose());
                try {
                    pass.setVertexBuffer(0, part.vertices);
                    if (part.indices != null) {
                        pass.setIndexBuffer(part.indices, part.indexType);
                    } else {
                        pass.setIndexBuffer(sequentialBuffer, sequentialType);
                    }
                    pass.drawIndexed(0, part.indexCount);
                } finally {
                    stack.popMatrix();
                }
                draws++;
            }
        }
    }
    //#endif
    //#elif MC < 26.3
    private static void draw(Batch batch) {
        MeshData moving = batch.moving == null ? null : batch.moving.build();
        batch.moving = null;
        int count = batch.parts.size() + (moving == null ? 0 : 1);
        if (count == 0) {
            return;
        }
        if (batch.type.sortOnUpload() && batch.parts.size() > 1) {
            sortBackToFront(batch);
        }
        RenderType type = target(batch.type);
        RenderPipeline base = pipeline(type);
        //#if MC >= 1.21.11
        boolean iris = Shaders.active();
        if (iris) {
            IrisCompat.beginPhase(batch.entity);
        }
        //#endif
        //#if MC >= 26.2
        PreparedRenderType prepared = type.prepare();
        Matrix4f modelView = RenderSystem.getModelViewMatrixCopy();
        Consumer<Matrix4f> layering = type.state.layeringTransform.getModifier();
        if (layering != null) {
            layering.accept(modelView);
        }
        Matrix4f textures = type.state.textureTransform.createMatrix();
        //#elif MC >= 1.21.11
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        Consumer<Matrix4fStack> layering = type.state.layeringTransform.getModifier();
        if (layering != null) {
            stack.pushMatrix();
            layering.accept(stack);
        }
        Matrix4f textures = type.state.textureTransform.getMatrix();
        Matrix4f modelView = RenderSystem.getModelViewMatrix();
        //#else
        //#if MC < 1.21.11
        boolean iris = Shaders.active();
        RenderType state = iris && !batch.entity ? IrisCompat.wrap(batch.type) : type;
        if (iris && batch.entity && !insideEntities) {
            IrisCompat.beginPhase(true);
        }
        //#else
        RenderType state = type;
        //#endif
        state.setupRenderState();
        Matrix4f textures = RenderSystem.getTextureMatrix();
        Matrix4f modelView = RenderSystem.getModelViewMatrix();
        //#endif
        GpuBuffer movingVertices = null;
        try {
            DynamicUniforms.Transform[] transforms = new DynamicUniforms.Transform[count];
            int sequential = 0;
            for (int i = 0; i < batch.parts.size(); i++) {
                Part part = batch.parts.get(i);
                Matrix4f pose = batch.shifts.get(i).pose();
                transforms[i] = transform(new Matrix4f(modelView).mul(pose), textures, part.fog ? offset(pose) : NO_OFFSET);
                if (part.indices == null) {
                    sequential = Math.max(sequential, part.indexCount);
                }
            }
            if (moving != null) {
                transforms[count - 1] = transform(new Matrix4f(modelView), textures);
                movingVertices = RenderSystem.getDevice().createBuffer(() -> "Voltum moving vertices", GpuBuffer.USAGE_VERTEX, moving.vertexBuffer());
                sequential = Math.max(sequential, moving.drawState().indexCount());
            }
            GpuBufferSlice[] slices = RenderSystem.getDynamicUniforms().writeTransforms(transforms);
            GpuBuffer sequentialBuffer = null;
            IndexType sequentialType = null;
            if (sequential > 0) {
                RenderSystem.AutoStorageIndexBuffer indices = sequential(type);
                sequentialBuffer = indices.getBuffer(sequential);
                sequentialType = indices.type();
            }
            //#if MC >= 26.2
            RenderTarget target = prepared.outputTarget().getRenderTarget();
            ScissorState scissor = prepared.scissorState();
            //#else
            RenderTarget target = output(type);
            ScissorState scissor = RenderSystem.getScissorStateForRenderTypeDraws();
            //#endif
            //#if MC >= 1.21.11 && MC < 26.2
            Map<String, RenderSetup.TextureAndSampler> bound = type.state.getTextures();
            //#endif
            GpuTextureView color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
            GpuTextureView depth = target.useDepth
                    ? (RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView())
                    : null;
            try (RenderPass pass = open(color, depth)) {
                pass.setPipeline(base);
                if (scissor.enabled()) {
                    pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
                }
                RenderSystem.bindDefaultUniforms(pass);
                //#if MC >= 26.2
                for (PreparedRenderType.Texture texture : prepared.textures()) {
                    pass.bindTexture(texture.name(), texture.textureView(), texture.sampler());
                }
                //#elif MC >= 1.21.11
                for (Map.Entry<String, RenderSetup.TextureAndSampler> texture : bound.entrySet()) {
                    pass.bindTexture(texture.getKey(), texture.getValue().textureView(), texture.getValue().sampler());
                }
                //#else
                for (int i = 0; i < 12; i++) {
                    GpuTextureView texture = RenderSystem.getShaderTexture(i);
                    if (texture != null) {
                        pass.bindSampler("Sampler" + i, texture);
                    }
                }
                //#endif
                RenderPipeline current = base;
                for (int i = 0; i < batch.parts.size(); i++) {
                    Part part = batch.parts.get(i);
                    RenderPipeline pipeline = part.pipeline != null ? part.pipeline : base;
                    if (pipeline != current) {
                        pass.setPipeline(pipeline);
                        current = pipeline;
                    }
                    if (part.flags != null) {
                        pass.setUniform(FlagShader.UNIFORM, part.flags);
                    }
                    if (iris) {
                        IrisCompat.setIds(part.group);
                    }
                    pass.setUniform("DynamicTransforms", slices[i]);
                    if (part.indices != null) {
                        draw(pass, part.vertices, part.indices, part.indexType, part.indexCount);
                    } else {
                        draw(pass, part.vertices, sequentialBuffer, sequentialType, part.indexCount);
                    }
                    draws++;
                }
                if (moving != null) {
                    if (current != base) {
                        pass.setPipeline(base);
                    }
                    if (iris) {
                        IrisCompat.setBlockEntity(batch.group);
                    }
                    pass.setUniform("DynamicTransforms", slices[count - 1]);
                    draw(pass, movingVertices, sequentialBuffer, sequentialType, moving.drawState().indexCount());
                }
            }
        } finally {
            if (movingVertices != null) {
                RETIRED.add(movingVertices::close);
            }
            if (moving != null) {
                moving.close();
            }
            //#if MC >= 1.21.11 && MC < 26.2
            if (layering != null) {
                stack.popMatrix();
            }
            //#elif MC < 1.21.11
            state.clearRenderState();
            //#endif
            if (iris) {
                IrisCompat.resetIds(batch.entity);
                //#if MC >= 1.21.11
                IrisCompat.endPhase(batch.entity);
                //#else
                if (batch.entity && !insideEntities) {
                    IrisCompat.endPhase(true);
                }
                //#endif
            }
        }
    }

    private static RenderPass open(GpuTextureView color, GpuTextureView depth) {
        //#if MC >= 26.2
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Voltum baked blocks", color, Optional.empty(), depth, OptionalDouble.empty());
        //#else
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Voltum baked blocks", color, OptionalInt.empty(), depth, OptionalDouble.empty());
        //#endif
    }

    private static void draw(RenderPass pass, GpuBuffer vertices, GpuBuffer indices, IndexType indexType, int indexCount) {
        //#if MC >= 26.2
        pass.setVertexBuffer(0, vertices.slice());
        pass.setIndexBuffer(indices, indexType);
        pass.drawIndexed(indexCount, 1, 0, 0, 0);
        //#else
        pass.setVertexBuffer(0, vertices);
        pass.setIndexBuffer(indices, indexType);
        pass.drawIndexed(0, 0, indexCount, 1);
        //#endif
    }

    //#endif

    private static boolean shaders() {
        //#if MC < 1.21.9
        return IrisCompat.available() && IrisCompat.wrapping() && IrisShadows.install();
        //#elif MC >= 1.21.9 && MC < 1.21.11
        return IrisCompat.available() && IrisCompat.wrapping();
        //#else
        return IrisCompat.available() && IrisCompat.blockEntityPhase();
        //#endif
    }

    private static boolean late(RenderType type) {
        //#if MC >= 1.21.11 && MC < 26.1
        return type == Sheets.translucentBlockItemSheet() && !Shaders.shadowPass();
        //#else
        return false;
        //#endif
    }

    private static boolean translucent(RenderType type) {
        //#if MC >= 26.3
        return BakedBlocks.translucentPhase(type);
        //#else
        return type.sortOnUpload();
        //#endif
    }

    private static BufferBuilder builder(ByteBufferBuilder buffer, RenderType type) {
        //#if MC >= 26.2
        return new BufferBuilder(buffer, type.primitiveTopology(), type.format());
        //#else
        return new BufferBuilder(buffer, type.mode(), type.format());
        //#endif
    }

    private static RenderSystem.AutoStorageIndexBuffer sequential(RenderType type) {
        //#if MC >= 26.2
        return RenderSystem.getSequentialBuffer(type.primitiveTopology());
        //#else
        return RenderSystem.getSequentialBuffer(type.mode());
        //#endif
    }

    private static boolean flagInputs(RenderType type) {
        //#if MC >= 26.2
        return type.format().contains("UV1") && type.format().contains("Normal");
        //#else
        return type.format().contains(VertexFormatElement.UV1) && type.format().contains(VertexFormatElement.NORMAL);
        //#endif
    }
}
