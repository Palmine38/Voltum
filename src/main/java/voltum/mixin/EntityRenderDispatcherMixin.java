package voltum.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import voltum.bake.BakedEntities;
//#if MC >= 1.21.9
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.CameraRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.CameraRenderState;
//#endif

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    //#if MC >= 26.3
    private <E extends Entity> void voltum$skipBaked(E entity, Frustum frustum, double x, double y, double z, float partialTick, CallbackInfoReturnable<Boolean> cir) {
    //#else
    private <E extends Entity> void voltum$skipBaked(E entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
    //#endif
        int cull = BakedEntities.INSTANCE.cull(entity, frustum);
        if (cull != 0) {
            cir.setReturnValue(cull == 2);
        }
    }

    //#if MC >= 1.21.9
    @Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void voltum$shadowTrigger(E entity, float partialTick, CallbackInfoReturnable<EntityRenderState> cir) {
        EntityRenderState state = BakedEntities.INSTANCE.extract(entity);
        if (state != null) {
            cir.setReturnValue(state);
        }
    }

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private <S extends EntityRenderState> void voltum$submitShadow(S state, CameraRenderState camera, double x, double y, double z, PoseStack poseStack,
                                                                  SubmitNodeCollector out, CallbackInfo ci) {
        if (BakedEntities.INSTANCE.submit(state, x, y, z, poseStack, out)) {
            ci.cancel();
        }
    }
    //#else
    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void voltum$renderShadow(E entity, double x, double y, double z, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                                                       int light, CallbackInfo ci) {
        if (BakedEntities.INSTANCE.renderShadow(entity, x, y, z, poseStack, buffers)) {
            ci.cancel();
        }
    }
    //#endif
}
