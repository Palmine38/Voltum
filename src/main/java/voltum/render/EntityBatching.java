package voltum.render;

//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import voltum.VoltumConfig;
import voltum.bake.BakedEntities;
import voltum.mixin.BufferSourceAccessor;

import java.util.Set;
//#endif

public final class EntityBatching {

    //#if MC < 1.21.9
    private static final Set<String> BATCHED = Set.of("entity_solid", "entity_solid_z_offset_forward", "entity_cutout", "entity_cutout_no_cull",
            "entity_cutout_no_cull_z_offset", "entity_smooth_cutout", "armor_cutout_no_cull");
    private static final int MAX_TYPES = 256;

    private static final Reference2BooleanOpenHashMap<RenderType> ELIGIBLE = new Reference2BooleanOpenHashMap<>();
    private static final Reference2ObjectOpenHashMap<RenderType, ByteBufferBuilder> BUFFERS = new Reference2ObjectOpenHashMap<>();
    private static final Reference2ObjectLinkedOpenHashMap<RenderType, BufferBuilder> STARTED = new Reference2ObjectLinkedOpenHashMap<>();
    private static MultiBufferSource.BufferSource source;
    private static boolean batch;
    //#endif

    private EntityBatching() {
    }

    //#if MC < 1.21.9
    public static void begin(MultiBufferSource.BufferSource buffers) {
        source = VoltumConfig.entitiesEnabled && buffers.getClass() == MultiBufferSource.BufferSource.class
                && buffers == Minecraft.getInstance().renderBuffers().bufferSource() ? buffers : null;
        batch = VoltumConfig.entityBatching;
    }

    public static void end() {
        flush();
        source = null;
    }

    public static VertexConsumer buffer(MultiBufferSource.BufferSource buffers, RenderType type) {
        if (buffers != source || ((BufferSourceAccessor) buffers).fh$getFixedBuffers().containsKey(type)) {
            return null;
        }
        if (!eligible(type)) {
            flush();
            BakedEntities.flushSolid();
            return null;
        }
        if (!batch) {
            return null;
        }
        BufferBuilder builder = STARTED.get(type);
        if (builder != null) {
            return builder;
        }
        ByteBufferBuilder bytes = BUFFERS.get(type);
        if (bytes == null) {
            if (BUFFERS.size() >= MAX_TYPES) {
                flush();
                for (ByteBufferBuilder old : BUFFERS.values()) {
                    old.close();
                }
                BUFFERS.clear();
            }
            bytes = new ByteBufferBuilder(1 << 16);
            BUFFERS.put(type, bytes);
        }
        buffers.endLastBatch();
        builder = new BufferBuilder(bytes, type.mode(), type.format());
        STARTED.put(type, builder);
        return builder;
    }

    public static void flush() {
        if (STARTED.isEmpty()) {
            return;
        }
        for (var entry : STARTED.reference2ObjectEntrySet()) {
            MeshData mesh = entry.getValue().build();
            if (mesh != null) {
                entry.getKey().draw(mesh);
            }
        }
        STARTED.clear();
    }

    public static void clear() {
        flush();
        for (ByteBufferBuilder bytes : BUFFERS.values()) {
            bytes.close();
        }
        BUFFERS.clear();
        ELIGIBLE.clear();
    }

    private static boolean eligible(RenderType type) {
        if (ELIGIBLE.containsKey(type)) {
            return ELIGIBLE.getBoolean(type);
        }
        String name = type.toString();
        int start = name.indexOf('[');
        int end = name.indexOf(':', start + 1);
        if (start >= 0 && end > start) {
            name = name.substring(start + 1, end);
        }
        boolean eligible = !type.sortOnUpload() && BATCHED.contains(name);
        ELIGIBLE.put(type, eligible);
        return eligible;
    }
    //#endif
}
