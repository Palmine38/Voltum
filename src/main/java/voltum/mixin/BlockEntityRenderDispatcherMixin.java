package voltum.mixin;

import voltum.bake.BakedBlocks;
import voltum.render.BlockCulling;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//#if MC >= 1.21.9
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.CameraRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.CameraRenderState;
//#endif

@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDispatcherMixin {

    //#if MC >= 26.2
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity, S extends BlockEntityRenderState> void voltum$baked(E blockEntity, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling,
                                                                                         boolean global, CallbackInfoReturnable<S> cir) {
        fh$extract(blockEntity, partialTick, crumbling, cir);
    }
    //#elif MC >= 1.21.9
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity, S extends BlockEntityRenderState> void voltum$baked(E blockEntity, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling,
                                                                                         CallbackInfoReturnable<S> cir) {
        fh$extract(blockEntity, partialTick, crumbling, cir);
    }
    //#else
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity> void voltum$baked(E blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffers, CallbackInfo ci) {
        if (BakedBlocks.INSTANCE.replayed(blockEntity, buffers) || blockEntity.isRemoved() || BlockCulling.cull(blockEntity)
                || BakedBlocks.INSTANCE.render(blockEntity, partialTick, poseStack, buffers)) {
            ci.cancel();
        }
    }
    //#endif

    //#if MC >= 1.21.9
    @SuppressWarnings("unchecked")
    private static <S extends BlockEntityRenderState> void fh$extract(BlockEntity blockEntity, float partialTick, Object crumbling, CallbackInfoReturnable<S> cir) {
        if (crumbling == null && BakedBlocks.INSTANCE.replayed(blockEntity) || blockEntity.isRemoved() || BlockCulling.cull(blockEntity)) {
            cir.setReturnValue(null);
            return;
        }
        BlockEntityRenderState state = BakedBlocks.INSTANCE.extract(blockEntity, partialTick, crumbling);
        if (state != null) {
            cir.setReturnValue(state == BakedBlocks.HIDDEN ? null : (S) state);
        }
    }

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private <S extends BlockEntityRenderState> void fh$submitBaked(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        if (state instanceof BakedBlocks.BakedState baked) {
            BakedBlocks.INSTANCE.submit(baked, poseStack, collector);
            ci.cancel();
        }
    }
    //#endif
}
