package voltum;

//#if MC >= 26.4
import voltum.config.OwnConfig;
//#else
import eu.midnightdust.lib.config.MidnightConfig;
//#endif
import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
//#if MC < 1.21.9
import voltum.render.EntityBatching;
//#endif

//#if MC >= 26.4
public class VoltumConfig extends OwnConfig {
//#else
public class VoltumConfig extends MidnightConfig {
//#endif

    @Entry
    public static boolean headsEnabled = true;

    @Entry
    public static boolean headAtlas = true;

    @Entry
    public static boolean headBatching = true;

    @Entry
    public static boolean headSkinCache = true;

    @Entry
    public static boolean headBake = true;

    @Entry
    public static boolean headDistanceCulling = false;

    @Entry(min = 8, max = 128)
    public static int headDistance = 32;

    @Entry
    public static boolean headOcclusion = true;

    @Entry
    public static boolean signsEnabled = true;

    @Entry
    public static boolean signBake = true;

    @Entry
    public static boolean signDistanceCulling = false;

    @Entry(min = 8, max = 128)
    public static int signDistance = 32;

    @Entry
    public static boolean signOcclusion = true;

    @Entry
    public static boolean bannersEnabled = true;

    @Entry
    public static boolean bannerBake = true;

    @Entry
    public static boolean bannerWave = true;

    @Entry
    public static boolean bannerDistanceCulling = false;

    @Entry(min = 8, max = 128)
    public static int bannerDistance = 32;

    @Entry
    public static boolean bannerOcclusion = true;

    @Entry
    public static boolean entitiesEnabled = true;

    @Entry
    public static boolean entityBatching = true;

    @Entry
    public static boolean standBake = true;

    @Entry
    public static boolean cushionBake = true;

    @Entry
    public static boolean blockDisplayBake = true;

    @Entry
    public static boolean textDisplayBake = true;

    @Entry
    public static boolean entityOcclusion = true;

    @Entry
    public static boolean particleOcclusion = true;

    public static boolean headCullingActive() {
        return headsEnabled && headDistanceCulling;
    }

    public static boolean headOcclusionActive() {
        return headsEnabled && headOcclusion;
    }

    public static boolean particleOcclusionActive() {
        return entitiesEnabled && particleOcclusion;
    }

    public static boolean entityOcclusionActive() {
        return entitiesEnabled && entityOcclusion;
    }

    public static boolean occlusionActive() {
        return headOcclusionActive() || signsEnabled && signOcclusion || bannersEnabled && bannerOcclusion || particleOcclusionActive() || entityOcclusionActive();
    }

    @Override
    public void writeChanges(String modid) {
        super.writeChanges(modid);
        onChanged();
    }

    public static void onChanged() {
        HeadAtlas.INSTANCE.onConfigChanged();
        BakedBlocks.INSTANCE.clear();
        BakedEntities.INSTANCE.clear();
        //#if MC < 1.21.9
        EntityBatching.clear();
        //#endif
    }

}
