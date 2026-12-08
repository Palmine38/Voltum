package voltum.bake;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import voltum.render.IrisCompat;
import voltum.render.VertexRecorder;

final class IdRouter implements VertexConsumer {

    private final BakedBlocks.Section section;
    private final RenderType type;
    private VertexConsumer target;

    IdRouter(BakedBlocks.Section section, RenderType type) {
        this.section = section;
        this.type = type;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        VertexRecorder recorder = section.group(IrisCompat.entityCode()).layers.computeIfAbsent(type, t -> new VertexRecorder());
        recorder.mark(section.memberCount());
        target = recorder;
        target.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        target.setColor(red, green, blue, alpha);
        return this;
    }

    //#if MC >= 1.21.11
    @Override
    public VertexConsumer setColor(int color) {
        target.setColor(color);
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        target.setLineWidth(width);
        return this;
    }
    //#endif

    @Override
    public VertexConsumer setUv(float u, float v) {
        target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        target.setUv2(u, v);
        return this;
    }

    //#if MC >= 26.3
    @Override
    public VertexConsumer setUv3(float u, float v) {
        target.setUv3(u, v);
        return this;
    }
    //#endif

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        target.setNormal(x, y, z);
        return this;
    }
}
