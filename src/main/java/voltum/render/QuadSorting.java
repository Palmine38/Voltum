package voltum.render;

import org.joml.Vector3f;
//#if MC >= 1.21.10
import com.mojang.blaze3d.vertex.CompactVectorArray;
//#endif

import java.util.Arrays;

public final class QuadSorting {

    private static final int MIN_QUADS = 256;
    private static final int BITS = 11;
    private static final int BUCKETS = 1 << BITS;
    private static final Vector3f ORIGIN = new Vector3f();

    private QuadSorting() {
    }

    //#if MC >= 1.21.10
    public static int[] byDistanceToOrigin(CompactVectorArray points) {
        int n = points.size();
        if (n < MIN_QUADS) {
            return null;
        }
        Vector3f scratch = new Vector3f();
        int[] keys = new int[n];
        for (int i = 0; i < n; i++) {
            int bits = Float.floatToIntBits(ORIGIN.distanceSquared(points.get(i, scratch)));
            if (bits < 0) {
                return null;
            }
            keys[i] = Integer.MAX_VALUE - bits;
        }
        return sort(keys);
    }
    //#else
    public static int[] byDistanceToOrigin(Vector3f[] points) {
        int n = points.length;
        if (n < MIN_QUADS) {
            return null;
        }
        int[] keys = new int[n];
        for (int i = 0; i < n; i++) {
            int bits = Float.floatToIntBits(ORIGIN.distanceSquared(points[i]));
            if (bits < 0) {
                return null;
            }
            keys[i] = Integer.MAX_VALUE - bits;
        }
        return sort(keys);
    }
    //#endif

    private static int[] sort(int[] keys) {
        int n = keys.length;
        int[] src = new int[n];
        for (int i = 0; i < n; i++) {
            src[i] = i;
        }
        int[] dst = new int[n];
        int[] count = new int[BUCKETS];
        for (int shift = 0; shift < 31; shift += BITS) {
            Arrays.fill(count, 0);
            for (int i = 0; i < n; i++) {
                count[(keys[i] >>> shift) & (BUCKETS - 1)]++;
            }
            if (count[(keys[0] >>> shift) & (BUCKETS - 1)] == n) {
                continue;
            }
            int sum = 0;
            for (int b = 0; b < BUCKETS; b++) {
                int c = count[b];
                count[b] = sum;
                sum += c;
            }
            for (int i = 0; i < n; i++) {
                int index = src[i];
                dst[count[(keys[index] >>> shift) & (BUCKETS - 1)]++] = index;
            }
            int[] t = src;
            src = dst;
            dst = t;
        }
        return src;
    }
}
