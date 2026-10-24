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
//#endif
