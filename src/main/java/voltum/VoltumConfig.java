package voltum;

import eu.midnightdust.lib.config.MidnightConfig;
import voltum.atlas.HeadAtlas;

public class VoltumConfig extends MidnightConfig {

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

    public static boolean headCullingActive() {
        return headsEnabled && headDistanceCulling;
    }

    public static boolean headOcclusionActive() {
        return headsEnabled && headOcclusion;
    }

    @Override
    public void writeChanges(String modid) {
        super.writeChanges(modid);
        onChanged();
    }

    public static void onChanged() {
        HeadAtlas.INSTANCE.onConfigChanged();
    }

}
