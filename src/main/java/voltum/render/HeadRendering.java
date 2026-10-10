package voltum.render;

import voltum.render.Shaders;
import voltum.VoltumConfig;
import voltum.atlas.HeadAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.Optional;
//#if MC >= 1.21.9
import net.minecraft.client.renderer.PlayerSkinRenderCache;
//#else
import net.minecraft.client.resources.PlayerSkin;
//#endif
//#if MC >= 1.21.6 && MC < 1.21.9
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
//#elif MC < 1.21.6
import net.minecraft.client.renderer.rendertype.RenderTypes;
//#endif

public final class HeadRendering {

    public static final SkinCache<ResolvableProfile, RenderType> BLOCK_SKINS = new SkinCache<>();
    public static final SkinCache<ResolvableProfile, Object> ITEM_SKINS = new SkinCache<>();

    private HeadRendering() {
    }

    public static boolean cacheSkins() {
        return VoltumConfig.headsEnabled && VoltumConfig.headSkinCache;
    }

    public static RenderType playerRenderType(ResolvableProfile profile) {
        RenderType cached = BLOCK_SKINS.get(profile);
        if (cached != null) {
            return cached;
        }
        //#if MC >= 1.21.9
        PlayerSkinRenderCache.RenderInfo info = renderInfo(profile);
        if (info == null) {
            return null;
        }
        RenderType type = info.renderType();
        //#else
        PlayerSkin skin = Minecraft.getInstance().getSkinManager().getOrLoad(profile.gameProfile()).getNow(Optional.empty()).orElse(null);
        if (skin == null) {
            return null;
        }
        //#if MC >= 1.21.6
        RenderType type = SkullBlockRenderer.getPlayerSkinRenderType(skin.texture());
        //#else
        RenderType type = RenderTypes.entityTranslucent(skin.texture());
        HeadAtlas.INSTANCE.noteSkin(type, skin.texture());
        //#endif
        //#endif
        BLOCK_SKINS.put(profile, type);
        return type;
    }

    //#if MC >= 1.21.9
    public static PlayerSkinRenderCache.RenderInfo renderInfo(ResolvableProfile profile) {
        if (ITEM_SKINS.get(profile) instanceof PlayerSkinRenderCache.RenderInfo info) {
            return info;
        }
        PlayerSkinRenderCache.RenderInfo info = Minecraft.getInstance().playerSkinRenderCache().lookup(profile).getNow(Optional.empty()).orElse(null);
        if (info != null) {
            ITEM_SKINS.put(profile, info);
        }
        return info;
    }
    //#endif

    public static HeadAtlas.Slot slot(RenderType type) {
        HeadAtlas atlas = HeadAtlas.INSTANCE;
        return atlas.active() ? atlas.slot(type) : null;
    }

    public static void tick() {
        Shaders.tick();
        BLOCK_SKINS.tick();
        ITEM_SKINS.tick();
    }

    public static void clear() {
        BLOCK_SKINS.clear();
        ITEM_SKINS.clear();
        HeadAtlas.INSTANCE.clear();
    }
}
