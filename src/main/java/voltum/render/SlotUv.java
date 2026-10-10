package voltum.render;

import voltum.atlas.HeadAtlas;
//#if MC >= 26.3
import net.minecraft.client.renderer.texture.UvMapping;
//#else
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;
//#endif
//#if MC < 1.21.9
import net.minecraft.server.packs.resources.ResourceMetadata;
//#endif

//#if MC >= 26.3
public final class SlotUv implements UvMapping {

    private final HeadAtlas.Slot slot;

    public SlotUv(HeadAtlas.Slot slot) {
        this.slot = slot;
    }

    @Override
    public float getU(float offset) {
        return slot.u0 + offset * HeadAtlas.SCALE;
    }

    @Override
    public float getV(float offset) {
        return slot.v0 + offset * HeadAtlas.SCALE;
    }
}
//#else
public final class SlotUv extends TextureAtlasSprite {

    private static SpriteContents contents;

    public SlotUv(HeadAtlas.Slot slot, Identifier page) {
        //#if MC >= 1.21.11
        super(page, contents(page), HeadAtlas.PAGE_SIZE, HeadAtlas.PAGE_SIZE, slot.x + 1, slot.y + 1, 0);
        //#else
        super(page, contents(page), HeadAtlas.PAGE_SIZE, HeadAtlas.PAGE_SIZE, slot.x + 1, slot.y + 1);
        //#endif
    }

    private static SpriteContents contents(Identifier page) {
        if (contents == null) {
            //#if MC >= 1.21.9
            contents = new SpriteContents(page, new FrameSize(64, 64), new NativeImage(1, 1, false));
            //#else
            contents = new SpriteContents(page, new FrameSize(64, 64), new NativeImage(1, 1, false), ResourceMetadata.EMPTY);
            //#endif
        }
        return contents;
    }
}
//#endif
