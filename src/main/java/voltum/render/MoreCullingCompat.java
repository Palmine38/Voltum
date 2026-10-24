package voltum.render;

import java.lang.reflect.Field;

public final class MoreCullingCompat {

    private static boolean looked;
    private static Field config;
    private static Field signTextCulling;

    private MoreCullingCompat() {
    }

    private static boolean find() {
        if (!looked) {
            looked = true;
            try {
                Field field = Class.forName("ca.fxco.moreculling.MoreCulling").getField("CONFIG");
                signTextCulling = field.getType().getField("signTextCulling");
                config = field;
            } catch (ReflectiveOperationException | LinkageError e) {
                config = null;
            }
        }
        return config != null;
    }

    public static boolean pauseSignTextCulling() {
        if (!find()) {
            return false;
        }
        try {
            Object value = config.get(null);
            if (value == null || !signTextCulling.getBoolean(value)) {
                return false;
            }
            signTextCulling.setBoolean(value, false);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            config = null;
            return false;
        }
    }

    public static void resumeSignTextCulling() {
        try {
            Object value = config.get(null);
            if (value != null) {
                signTextCulling.setBoolean(value, true);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            config = null;
        }
    }
}
