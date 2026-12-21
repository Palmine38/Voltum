package voltum.render;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
//#if MC >= 1.21.11
import voltum.mixin.RenderTypeInvoker;
//#if MC >= 26.4
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
//#else
import net.minecraft.client.renderer.RenderPipelines;
//#endif
import net.minecraft.client.renderer.rendertype.RenderSetup;
//#else
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import java.util.Optional;
//#endif
//#if MC >= 1.21.5 && MC < 1.21.11
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#endif
//#if MC >= 1.21.5 && MC < 1.21.6
import com.mojang.blaze3d.pipeline.RenderTarget;
//#endif

//#if MC >= 1.21.11
public final class UnsortedRenderType {

    private UnsortedRenderType() {
    }

    public static RenderType of(RenderType sorted, Identifier texture) {
        //#if MC >= 26.4
        RenderSetup setup = RenderSetup.builder(stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.TRANSLUCENT, stage)))
        //#else
        RenderSetup setup = RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT)
        //#endif
                //#if MC >= 26.3 && MC < 26.4
                .setOitPipelines(RenderPipelines.OIT_ENTITY)
                //#endif
                .withTexture("Sampler0", texture)
                .useLightmap()
                .useOverlay()
                .affectsCrumbling()
                .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                .createRenderSetup();
        return RenderTypeInvoker.fh$create("entity_translucent", setup);
    }
}
//#else
public final class UnsortedRenderType extends RenderType {

    private final RenderType base;

    private UnsortedRenderType(RenderType base) {
        //#if MC >= 1.21.5
        super(base + "_unsorted", base.bufferSize(), base.affectsCrumbling(), false, base::setupRenderState, base::clearRenderState);
        //#else
        super(base + "_unsorted", base.format(), base.mode(), base.bufferSize(), base.affectsCrumbling(), false, base::setupRenderState, base::clearRenderState);
        //#endif
        this.base = base;
    }

    public static RenderType of(RenderType sorted, Identifier texture) {
        return new UnsortedRenderType(sorted);
    }

    public RenderType base() {
        return base;
    }

    @Override
    public void draw(MeshData meshData) {
        base.draw(meshData);
    }

    @Override
    public VertexFormat format() {
        return base.format();
    }

    @Override
    public VertexFormat.Mode mode() {
        return base.mode();
    }

    //#if MC >= 1.21.5 && MC < 1.21.6
    @Override
    public RenderTarget getRenderTarget() {
        return base.getRenderTarget();
    }

    @Override
    public RenderPipeline getRenderPipeline() {
        return base.getRenderPipeline();
    }
    //#endif

    //#if MC >= 1.21.9
    @Override
    public RenderPipeline pipeline() {
        return base.pipeline();
    }
    //#endif

    @Override
    public Optional<RenderType> outline() {
        return base.outline();
    }

    @Override
    public boolean isOutline() {
        return base.isOutline();
    }

    @Override
    public String toString() {
        return base + "_unsorted";
    }
}
//#endif
