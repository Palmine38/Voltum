package voltum.mixin;

//#if MC < 26.4
import net.minecraft.client.renderer.texture.AbstractTexture;
//#endif
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(TextureManager.class)
public interface TextureManagerAccessor {

    @Accessor("byPath")
    //#if MC >= 26.4
    Map<Identifier, ?> fh$byPath();
    //#else
    Map<Identifier, AbstractTexture> fh$byPath();
    //#endif
}
