package voltum.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import voltum.render.ParticleCulling;
//#if MC >= 1.21.9
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
//#else
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
//#endif

//#if MC >= 1.21.9
@Mixin(QuadParticleGroup.class)
//#else
@Mixin(ParticleEngine.class)
//#endif
public class ParticleCullingMixin {

    //#if MC >= 1.21.9
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
    private boolean voltum$hideOccluded(Frustum frustum, double x, double y, double z, Operation<Boolean> original, @Local SingleQuadParticle particle) {
        return original.call(frustum, x, y, z) && !ParticleCulling.hidden(particle, x, y, z);
    }
    //#else
    @WrapWithCondition(method = "renderParticleType", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private static boolean voltum$hideOccluded(Particle particle, VertexConsumer consumer, Camera camera, float partialTick) {
        return !ParticleCulling.hidden(particle);
    }
    //#endif

}
