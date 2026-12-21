package voltum.atlas;

import com.mojang.blaze3d.platform.NativeImage;
//#if MC >= 1.21.5
import com.mojang.blaze3d.systems.RenderSystem;
//#endif
//#if MC >= 26.4
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.TextureHandle;
//#else
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif

//#if MC >= 26.4
final class HeadPage implements TextureHandle, AutoCloseable {

    private final GpuTexture texture;
    private final GpuTextureView view;

    HeadPage(String label, int size) {
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, size, size, 1, 1);
        view = device.createTextureView(texture);
        try (NativeImage empty = new NativeImage(size, size, true)) {
            write(empty, 0, 0);
        }
    }

    void write(NativeImage image, int x, int y) {
        image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture, 0, 0, x, y);
    }

    @Override
    public GpuTextureView textureView() {
        return view;
    }

    @Override
    public GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    @Override
    public void close() {
        view.close();
        texture.close();
    }

}
//#else
final class HeadPage extends DynamicTexture {

    HeadPage(String label, int size) {
        //#if MC >= 1.21.5
        super(label, size, size, true);
        //#else
        super(size, size, true);
        //#endif
        setPixels(new NativeImage(1, 1, false));
    }

    void write(NativeImage image, int x, int y) {
        //#if MC >= 26.2
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(getTexture(), image, 0, 0, x, y);
        //#elif MC >= 1.21.6
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(getTexture(), image, 0, 0, x, y, image.getWidth(), image.getHeight(), 0, 0);
        //#elif MC >= 1.21.5
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(getTexture(), image, 0, x, y, image.getWidth(), image.getHeight(), 0, 0);
        //#else
        bind();
        image.upload(0, x, y, 0, 0, image.getWidth(), image.getHeight(), false);
        //#endif
    }

}
//#endif
