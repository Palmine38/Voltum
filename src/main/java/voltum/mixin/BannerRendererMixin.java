package voltum.mixin;

//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;

@Mixin(BannerRenderer.class)
public class BannerRendererMixin {

    @Inject(method = "renderPatterns(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/resources/model/Material;ZLnet/minecraft/world/item/DyeColor;Lnet/minecraft/world/level/block/entity/BannerPatternLayers;ZZ)V", at = @At("HEAD"))
    private static void voltum$beginFlag(PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, ModelPart flag, Material material, boolean banner,
                                         DyeColor color, BannerPatternLayers patterns, boolean glint, boolean noEntity, CallbackInfo ci) {
        if (banner && BakedBlocks.INSTANCE.isRecording()) {
            BakedBlocks.INSTANCE.beginFlag(poseStack.last(), flag);
        }
    }

    @Inject(method = "renderPatterns(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/resources/model/Material;ZLnet/minecraft/world/item/DyeColor;Lnet/minecraft/world/level/block/entity/BannerPatternLayers;ZZ)V", at = @At("RETURN"))
    private static void voltum$endFlag(CallbackInfo ci) {
        if (BakedBlocks.INSTANCE.isRecording()) {
            BakedBlocks.INSTANCE.endFlag();
        }
    }
}
//#endif
