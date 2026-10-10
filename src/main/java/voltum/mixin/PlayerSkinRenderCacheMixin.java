package voltum.mixin;

//#if MC >= 1.21.9
import voltum.render.HeadRendering;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerSkinRenderCache.class)
public class PlayerSkinRenderCacheMixin {

    @Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
    private void fh$cachedSkin(ResolvableProfile profile, CallbackInfoReturnable<PlayerSkinRenderCache.RenderInfo> cir) {
        if (HeadRendering.cacheSkins()) {
            PlayerSkinRenderCache.RenderInfo info = HeadRendering.renderInfo(profile);
            if (info != null) {
                cir.setReturnValue(info);
            }
        }
    }
}
//#endif
