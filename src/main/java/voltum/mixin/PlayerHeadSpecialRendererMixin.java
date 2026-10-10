package voltum.mixin;

//#if MC >= 1.21.6 && MC < 1.21.9
import voltum.render.HeadRendering;
import net.minecraft.client.renderer.special.PlayerHeadSpecialRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerHeadSpecialRenderer.class)
public class PlayerHeadSpecialRendererMixin {

    @Inject(method = "extractArgument(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/client/renderer/special/PlayerHeadSpecialRenderer$PlayerHeadRenderInfo;", at = @At("HEAD"), cancellable = true)
    private void fh$cachedSkin(ItemStack stack, CallbackInfoReturnable<PlayerHeadSpecialRenderer.PlayerHeadRenderInfo> cir) {
        if (HeadRendering.cacheSkins()) {
            ResolvableProfile profile = stack.get(DataComponents.PROFILE);
            if (profile != null && HeadRendering.ITEM_SKINS.get(profile) instanceof PlayerHeadSpecialRenderer.PlayerHeadRenderInfo info) {
                cir.setReturnValue(info);
            }
        }
    }

    @Inject(method = "extractArgument(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/client/renderer/special/PlayerHeadSpecialRenderer$PlayerHeadRenderInfo;", at = @At("RETURN"))
    private void fh$storeSkin(ItemStack stack, CallbackInfoReturnable<PlayerHeadSpecialRenderer.PlayerHeadRenderInfo> cir) {
        if (cir.getReturnValue() != null && HeadRendering.cacheSkins()) {
            ResolvableProfile profile = stack.get(DataComponents.PROFILE);
            if (profile != null) {
                HeadRendering.ITEM_SKINS.put(profile, cir.getReturnValue());
            }
        }
    }
}
//#endif
