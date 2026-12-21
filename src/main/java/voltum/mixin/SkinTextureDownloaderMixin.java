//#if MC >= 26.4
package voltum.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import voltum.atlas.HeadAtlas;

import java.util.concurrent.CompletableFuture;

@Mixin(SkinTextureDownloader.class)
public class SkinTextureDownloaderMixin {

    @Inject(method = "registerTextureInManager", at = @At("HEAD"))
    private void voltum$keepSkin(ClientAsset.Texture texture, NativeImage contents, CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
        HeadAtlas.keepSkin(texture.texturePath(), contents);
    }
}
//#endif
