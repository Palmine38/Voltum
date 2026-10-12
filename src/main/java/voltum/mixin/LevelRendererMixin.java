package voltum.mixin;

import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.render.HeadCulling;
import voltum.render.Occlusion;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
//#endif

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    //#if MC < 26.2
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void fh$beginFrame(CallbackInfo ci) {
        HeadAtlas.INSTANCE.beginFrame();
        BakedBlocks.INSTANCE.beginFrame();
        Occlusion.beginFrame();
        HeadCulling.beginLevel();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void fh$endFrame(CallbackInfo ci) {
        HeadCulling.endLevel();
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void fh$sectionDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        BakedBlocks.INSTANCE.sectionDirty(x, y, z);
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void fh$allChanged(CallbackInfo ci) {
        BakedBlocks.INSTANCE.clear();
    }
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    private void fh$beginLevel(CallbackInfo ci) {
        HeadCulling.beginLevel();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void fh$endLevel(CallbackInfo ci) {
        HeadCulling.endLevel();
    }
    //#endif

    //#if MC < 1.21.9
    @Inject(method = "renderBlockEntities", at = @At("TAIL"))
    private void fh$flushHeads(PoseStack poseStack, MultiBufferSource.BufferSource buffers, MultiBufferSource.BufferSource crumbling, Camera camera, float partialTick, CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(false);
        HeadAtlas.INSTANCE.flush(buffers);
    }

    //#endif

    //#if MC >= 1.21.9
    @Inject(method = "submitBlockEntities", at = @At("HEAD"))
    private void voltum$beginSubmit(CallbackInfo ci) {
        BakedBlocks.INSTANCE.beginSubmit();
    }

    @Inject(method = "submitBlockEntities", at = @At("TAIL"))
    private void voltum$endSubmit(CallbackInfo ci) {
        BakedBlocks.INSTANCE.endSubmit();
    }
    //#endif

    //#if MC >= 26.3
    @Inject(method = "prepareTranslucents", at = @At("HEAD"))
    private void voltum$prepareGpu(CallbackInfo ci) {
        BakedBlocks.INSTANCE.prepareGpu();
    }
    //#endif

    //#if MC < 26.1
    @Inject(method = "renderBlockDestroyAnimation", at = @At("HEAD"))
    private void voltum$flushSorted(CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(true);
    }
    //#endif
}
