package voltum.mixin;

//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import voltum.render.EntityBatching;

@Mixin(MultiBufferSource.BufferSource.class)
public class BufferSourceMixin {

    @Inject(method = "getBuffer", at = @At("HEAD"), cancellable = true)
    private void voltum$batch(RenderType type, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer buffer = EntityBatching.buffer((MultiBufferSource.BufferSource) (Object) this, type);
        if (buffer != null) {
            cir.setReturnValue(buffer);
        }
    }
}
//#elif MC >= 1.21.11 && MC < 26.1
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;

@Mixin(MultiBufferSource.BufferSource.class)
public class BufferSourceMixin {

    @Inject(method = "endBatch()V", at = @At("HEAD"))
    private void voltum$flushLate(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().renderBuffers().bufferSource()) {
            BakedBlocks.INSTANCE.flushLate();
        }
    }
}
//#endif
