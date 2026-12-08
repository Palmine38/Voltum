package voltum.render;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class SignTextCulling {

    private static boolean looked;
    private static Field moreCullingConfig;
    private static Field moreCullingFlag;
    private static Field obeOption;
    private static Method obeGet;
    private static Method obeSet;

    private SignTextCulling() {
    }

    private static void find() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            Field field = Class.forName("ca.fxco.moreculling.MoreCulling").getField("CONFIG");
            moreCullingFlag = field.getType().getField("signTextCulling");
            moreCullingConfig = field;
        } catch (ReflectiveOperationException | LinkageError e) {
            moreCullingConfig = null;
        }
        try {
            Field field = Class.forName("fr.madu59.obe.client.config.SettingsManager").getField("SIGN_TEXT_CULLING");
            Class<?> option = Class.forName("fr.madu59.obe.client.config.Option");
            obeGet = option.getMethod("getValue");
            obeSet = option.getMethod("setValue", Object.class);
            obeOption = field;
        } catch (ReflectiveOperationException | LinkageError e) {
            obeOption = null;
        }
    }

    public static int pause() {
        find();
        int paused = 0;
        if (moreCullingConfig != null) {
            try {
                Object value = moreCullingConfig.get(null);
                if (value != null && moreCullingFlag.getBoolean(value)) {
                    moreCullingFlag.setBoolean(value, false);
                    paused |= 1;
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                moreCullingConfig = null;
            }
        }
        if (obeOption != null) {
            try {
                Object option = obeOption.get(null);
                if (option != null && Boolean.TRUE.equals(obeGet.invoke(option))) {
                    obeSet.invoke(option, Boolean.FALSE);
                    paused |= 2;
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                obeOption = null;
            }
        }
        return paused;
    }

    public static void resume(int paused) {
        if ((paused & 1) != 0 && moreCullingConfig != null) {
            try {
                Object value = moreCullingConfig.get(null);
                if (value != null) {
                    moreCullingFlag.setBoolean(value, true);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                moreCullingConfig = null;
            }
        }
        if ((paused & 2) != 0 && obeOption != null) {
            try {
                Object option = obeOption.get(null);
                if (option != null) {
                    obeSet.invoke(option, Boolean.TRUE);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                obeOption = null;
            }
        }
    }
}
