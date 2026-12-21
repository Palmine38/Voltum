package voltum.render;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

public final class BetterBlockEntities {

    private static final MethodHandle MASTER;
    private static final MethodHandle SIGNS;
    private static final MethodHandle BANNERS;

    static {
        MethodHandle master = null;
        MethodHandle signs = null;
        MethodHandle banners = null;
        if (FabricLoader.getInstance().isModLoaded("betterblockentities")) {
            try {
                Class<?> config = Class.forName("betterblockentities.client.gui.config.ConfigCache");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                master = lookup.findStaticGetter(config, "masterOptimize", boolean.class);
                signs = lookup.findStaticGetter(config, "optimizeSigns", boolean.class);
                banners = lookup.findStaticGetter(config, "optimizeBanners", boolean.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                master = null;
            }
        }
        MASTER = master;
        SIGNS = master == null ? null : signs;
        BANNERS = master == null ? null : banners;
    }

    private BetterBlockEntities() {
    }

    public static boolean present() {
        return MASTER != null;
    }

    public static boolean signs() {
        return SIGNS != null && read(MASTER) && read(SIGNS);
    }

    public static boolean banners() {
        return BANNERS != null && read(MASTER) && read(BANNERS);
    }

    private static boolean read(MethodHandle handle) {
        try {
            return (boolean) handle.invokeExact();
        } catch (Throwable e) {
            return false;
        }
    }
}
