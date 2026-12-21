package voltum.atlas;

import com.mojang.blaze3d.platform.NativeImage;
import voltum.Voltum;
import voltum.VoltumConfig;
import voltum.mixin.TextureManagerAccessor;
import voltum.render.FhLayers;
import voltum.render.Shaders;
import voltum.render.UnsortedRenderType;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//#if MC >= 26.4
import net.minecraft.client.renderer.texture.ExternalTextureProvider;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
//#else
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import voltum.render.SlotUv;
//#if MC < 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
//#endif

public final class HeadAtlas {

    public static final HeadAtlas INSTANCE = new HeadAtlas();

    public static final int PAGE_SIZE = 2048;
    //#if MC >= 26.4
    private static final Map<Identifier, NativeImage> SKINS = new ConcurrentHashMap<>();

    public static void keepSkin(Identifier id, NativeImage contents) {
        if (contents.getWidth() != 64 || contents.getHeight() != 64) {
            return;
        }
        NativeImage copy = new NativeImage(64, 64, false);
        copy.copyFrom(contents);
        NativeImage old = SKINS.put(id, copy);
        if (old != null) {
            old.close();
        }
    }
    //#endif
    static final int SLOT_W = 66;
    static final int SLOT_H = 18;
    static final int COLUMNS = PAGE_SIZE / SLOT_W;
    static final int ROWS = PAGE_SIZE / SLOT_H;
    public static final float SCALE = 64.0F / PAGE_SIZE;
    private static final int COPIES_PER_FRAME = 128;

    private static final Slot NONE = new Slot(null, null, null, null, 0, 0);

    private final Reference2ObjectOpenHashMap<RenderType, Identifier> skins = new Reference2ObjectOpenHashMap<>();
    private final Reference2ObjectOpenHashMap<RenderType, Slot> slots = new Reference2ObjectOpenHashMap<>();
    private final List<Page> pages = new ArrayList<>();
    private int generation;
    private int budget = COPIES_PER_FRAME;
    private boolean broken;

    private HeadAtlas() {
    }

    public static final class Slot {
        public final RenderType type;
        private final RenderType page;
        private final RenderType sortedPage;
        public final int x;
        public final int y;
        public final float u0;
        public final float v0;
        final Identifier pageId;
        private SlotUv uv;

        Slot(RenderType type, RenderType page, RenderType sortedPage, Identifier pageId, int x, int y) {
            this.type = type;
            this.page = page;
            this.sortedPage = sortedPage;
            this.pageId = pageId;
            this.x = x;
            this.y = y;
            this.u0 = (x + 1) / (float) PAGE_SIZE;
            this.v0 = (y + 1) / (float) PAGE_SIZE;
        }

        public RenderType page() {
            return Shaders.active() ? sortedPage : page;
        }

        public SlotUv uv() {
            if (uv == null && !INSTANCE.broken) {
                try {
                    //#if MC >= 26.3
                    uv = new SlotUv(this);
                    //#else
                    uv = new SlotUv(this, pageId);
                    //#endif
                } catch (RuntimeException | LinkageError e) {
                    INSTANCE.broken = true;
                    Voltum.LOGGER.warn("Head atlas turned off, its texture coordinates could not be set up", e);
                }
            }
            return uv;
        }
    }

    private static final class Page {
        final HeadPage texture;
        final Identifier id;
        final RenderType sorted;
        final RenderType unsorted;
        int used;

        Page(int index) {
            id = Identifier.fromNamespaceAndPath(Voltum.MOD_ID, "heads/page_" + index);
            texture = new HeadPage(id.toString(), PAGE_SIZE);
            //#if MC >= 26.4
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture, (identifier, directory) -> {
            }));
            //#else
            Minecraft.getInstance().getTextureManager().register(id, texture);
            //#endif
            sorted = RenderTypes.entityTranslucent(id);
            unsorted = UnsortedRenderType.of(sorted, id);
            updateBatching();
        }

        void updateBatching() {
            if (VoltumConfig.headsEnabled && FhLayers.batching()) {
                FhLayers.registerBatched(sorted, 1 << 18);
                FhLayers.registerBatched(unsorted, 1 << 18);
            } else {
                FhLayers.unregisterBatched(sorted);
                FhLayers.unregisterBatched(unsorted);
            }
        }
    }

    public boolean active() {
        return VoltumConfig.headsEnabled && VoltumConfig.headAtlas && !broken;
    }

    public void onConfigChanged() {
        for (Page page : pages) {
            page.updateBatching();
        }
    }

    public int getGeneration() {
        return generation;
    }

    public void noteSkin(RenderType type, Identifier texture) {
        if (!skins.containsKey(type)) {
            skins.put(type, texture);
        }
    }

    public boolean ready(RenderType type) {
        return !active() || slots.containsKey(type);
    }

    public void beginFrame() {
        budget = COPIES_PER_FRAME;
    }

    public Slot slot(RenderType type) {
        Slot slot = slots.get(type);
        if (slot == null) {
            if (budget <= 0) {
                return null;
            }
            budget--;
            slot = create(type);
            slots.put(type, slot);
        }
        return slot == NONE ? null : slot;
    }

    //#if MC < 1.21.9
    public void flush(MultiBufferSource.BufferSource source) {
        for (Page page : pages) {
            source.endBatch(page.unsorted);
            source.endBatch(page.sorted);
        }
    }
    //#endif

    public int size() {
        int count = 0;
        for (Page page : pages) {
            count += page.used;
        }
        return count;
    }

    public int pageCount() {
        return pages.size();
    }

    public void clear() {
        slots.clear();
        for (Page page : pages) {
            FhLayers.unregisterBatched(page.sorted);
            FhLayers.unregisterBatched(page.unsorted);
            Minecraft.getInstance().getTextureManager().release(page.id);
            //#if MC >= 26.4
            page.texture.close();
            //#endif
        }
        pages.clear();
        generation++;
    }

    private Slot create(RenderType type) {
        Identifier id = skins.get(type);
        if (id == null || type != RenderTypes.entityTranslucent(id)) {
            return NONE;
        }
        //#if MC >= 26.4
        NativeImage pixels = SKINS.get(id);
        //#else
        AbstractTexture texture = ((TextureManagerAccessor) Minecraft.getInstance().getTextureManager()).fh$byPath().get(id);
        if (!(texture instanceof DynamicTexture dynamic)) {
            return NONE;
        }
        NativeImage pixels = dynamic.getPixels();
        //#endif
        if (pixels == null || pixels.getWidth() != 64 || pixels.getHeight() != 64) {
            return NONE;
        }
        Page page = pages.isEmpty() ? null : pages.get(pages.size() - 1);
        if (page == null || page.used >= COLUMNS * ROWS) {
            page = new Page(pages.size());
            pages.add(page);
        }
        int index = page.used;
        int x = index % COLUMNS * SLOT_W;
        int y = index / COLUMNS * SLOT_H;
        boolean translucent = false;
        try (NativeImage region = new NativeImage(SLOT_W, SLOT_H, false)) {
            for (int dy = 0; dy < SLOT_H; dy++) {
                int sy = Math.clamp(dy - 1, 0, 63);
                for (int dx = 0; dx < SLOT_W; dx++) {
                    int color = pixels.getPixel(Math.clamp(dx - 1, 0, 63), sy);
                    region.setPixel(dx, dy, color);
                    int alpha = color >>> 24;
                    if (dy >= 1 && dy <= 16 && dx >= 1 && dx <= 64 && alpha != 0 && alpha != 255) {
                        translucent = true;
                    }
                }
            }
            page.texture.write(region, x, y);
        } catch (RuntimeException e) {
            Voltum.LOGGER.warn("Could not copy skin {} to the head atlas", id, e);
            return NONE;
        }
        page.used++;
        return new Slot(type, translucent ? page.sorted : page.unsorted, page.sorted, page.id, x, y);
    }
}
