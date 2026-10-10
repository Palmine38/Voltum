package voltum.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import voltum.atlas.HeadAtlas;
import com.llamalad7.mixinextras.sugar.Local;
import voltum.render.HeadCulling;
import voltum.render.HeadRendering;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.vertex.PoseStack;
//#if MC < 26.1
import net.minecraft.core.Direction;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.SkullBlock;
//#else
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC >= 1.21.11
import net.minecraft.client.model.object.skull.SkullModelBase;
//#else
import net.minecraft.client.model.SkullModelBase;
//#endif
//#if MC >= 1.21.9 && MC < 26.3
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
//#endif

@Mixin(SkullBlockRenderer.class)
public class SkullBlockRendererMixin {

    //#if MC < 1.21.6
    @Inject(method = "getRenderType(Lnet/minecraft/world/level/block/SkullBlock$Type;Lnet/minecraft/world/item/component/ResolvableProfile;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void fh$cachedSkin(SkullBlock.Type type, ResolvableProfile profile, Identifier texture, CallbackInfoReturnable<RenderType> cir) {
        if (texture == null && type == SkullBlock.Types.PLAYER && profile != null && HeadRendering.cacheSkins()) {
            RenderType cached = HeadRendering.playerRenderType(profile);
            if (cached != null) {
                cir.setReturnValue(cached);
            }
        }
    }

    @WrapOperation(method = "getRenderType(Lnet/minecraft/world/level/block/SkullBlock$Type;Lnet/minecraft/world/item/component/ResolvableProfile;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/RenderType;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;entityTranslucent(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/RenderType;"))
    private static RenderType fh$noteSkin(Identifier texture, Operation<RenderType> original) {
        RenderType type = original.call(texture);
        HeadAtlas.INSTANCE.noteSkin(type, texture);
        return type;
    }
    //#else
    //#if MC < 1.21.9
    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private static void fh$cachedSkin(SkullBlock.Type type, ResolvableProfile profile, CallbackInfoReturnable<RenderType> cir) {
        if (type == SkullBlock.Types.PLAYER && profile != null && HeadRendering.cacheSkins()) {
            RenderType cached = HeadRendering.playerRenderType(profile);
            if (cached != null) {
                cir.setReturnValue(cached);
            }
        }
    }
    //#endif

    @Inject(method = "getPlayerSkinRenderType", at = @At("RETURN"))
    private static void fh$noteSkin(Identifier texture, CallbackInfoReturnable<RenderType> cir) {
        HeadAtlas.INSTANCE.noteSkin(cir.getReturnValue(), texture);
    }
    //#endif

    //#if MC < 1.21.9
    @Inject(method = "renderSkull", at = @At("HEAD"), cancellable = true)
    private static void fh$cull(CallbackInfo ci, @Local(argsOnly = true) PoseStack poseStack, @Local(argsOnly = true) Direction direction,
                                @Local(argsOnly = true) SkullModelBase model) {
        if (HeadCulling.cull(poseStack, direction, model)) {
            ci.cancel();
        }
    }
    //#elif MC >= 26.1
    @Inject(method = "submitSkull", at = @At("HEAD"), cancellable = true)
    private static void fh$cull(CallbackInfo ci, @Local(argsOnly = true) PoseStack poseStack, @Local(argsOnly = true) SkullModelBase model) {
        if (HeadCulling.cull(poseStack, model)) {
            ci.cancel();
        }
    }
    //#else
    @Inject(method = "submitSkull", at = @At("HEAD"), cancellable = true)
    private static void fh$cull(CallbackInfo ci, @Local(argsOnly = true) PoseStack poseStack, @Local(argsOnly = true) Direction direction,
                                @Local(argsOnly = true) SkullModelBase model) {
        if (HeadCulling.cull(poseStack, direction, model)) {
            ci.cancel();
        }
    }
    //#endif

    //#if MC < 1.21.9
    @WrapOperation(method = "renderSkull", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private static VertexConsumer fh$atlas(MultiBufferSource source, RenderType type, Operation<VertexConsumer> original) {
        HeadAtlas.Slot slot = HeadRendering.slot(type);
        return slot == null || slot.uv() == null ? original.call(source, type) : slot.uv().wrap(original.call(source, slot.page()));
    }
    //#elif MC >= 26.3
    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(method = "submitSkull", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;III)V"))
    private static void fh$atlas(SubmitNodeCollector collector, Model model, Object state, PoseStack poseStack, RenderType type, int light, int overlay, int outline, Operation<Void> original) {
        HeadAtlas.Slot slot = HeadRendering.slot(type);
        if (slot == null || slot.uv() == null) {
            original.call(collector, model, state, poseStack, type, light, overlay, outline);
        } else {
            collector.submitModel(model, state, poseStack, slot.page(), light, overlay, -1, slot.uv(), outline);
        }
    }
    //#else
    @SuppressWarnings({"rawtypes", "unchecked"})
    //#if MC >= 1.21.11
    @WrapOperation(method = "submitSkull", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
    //#else
    @WrapOperation(method = "submitSkull", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderType;IIILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
    //#endif
    private static void fh$atlas(SubmitNodeCollector collector, Model model, Object state, PoseStack poseStack, RenderType type, int light, int overlay, int outline,
                                 ModelFeatureRenderer.CrumblingOverlay crumbling, Operation<Void> original) {
        HeadAtlas.Slot slot = HeadRendering.slot(type);
        if (slot == null || slot.uv() == null) {
            original.call(collector, model, state, poseStack, type, light, overlay, outline, crumbling);
        } else {
            collector.submitModel(model, state, poseStack, slot.page(), light, overlay, -1, slot.uv(), outline, crumbling);
        }
    }
    //#endif
}
