package voltum.render;

import net.minecraft.world.level.block.entity.BlockEntity;
import voltum.bake.Bakeable;
import voltum.bake.BakedBlocks;

import java.util.Arrays;
import java.util.List;

public final class SodiumBlockEntities {

    public static boolean enabled = true;

    private static Object[] seen = new Object[8];
    private static int skipped;
    private static int epoch;

    private static final class Filtered {

        private final Object source;
        private final Object[] sections;
        private final Object kept;
        private final int length;
        private final int keptLength;
        private final int epoch;
        private int version;

        private Filtered(Object source, Object[] sections, Object kept, int length, int keptLength, int version, int epoch) {
            this.source = source;
            this.sections = sections;
            this.kept = kept;
            this.length = length;
            this.keptLength = keptLength;
            this.version = version;
            this.epoch = epoch;
        }

        private boolean unchanged(BakedBlocks baked) {
            for (int i = 0; i < length; i++) {
                if (baked.bakedSection(get(source, i)) != sections[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private SodiumBlockEntities() {
    }

    public static BlockEntity[] filter(BlockEntity[] blockEntities) {
        if (!enabled || blockEntities == null || blockEntities.length < 2 || BakedBlocks.INSTANCE.breakingBlocks()) {
            return blockEntities;
        }
        return (BlockEntity[]) filtered(blockEntities, blockEntities[0], blockEntities.length);
    }

    @SuppressWarnings("unchecked")
    public static List<BlockEntity> filter(List<BlockEntity> blockEntities) {
        if (!enabled || blockEntities == null || blockEntities.size() < 2 || BakedBlocks.INSTANCE.breakingBlocks()) {
            return blockEntities;
        }
        return (List<BlockEntity>) filtered(blockEntities, blockEntities.get(0), blockEntities.size());
    }

    private static Object filtered(Object source, BlockEntity head, int length) {
        BakedBlocks baked = BakedBlocks.INSTANCE;
        int version = baked.bakeVersion();
        Bakeable first = (Bakeable) head;
        Filtered filtered = first.voltum$sodiumCache() instanceof Filtered cached && cached.source == source && cached.length == length
                && cached.epoch == epoch ? cached : null;
        if (filtered != null && filtered.version != version && filtered.unchanged(baked)) {
            filtered.version = version;
        }
        if (filtered == null || filtered.version != version) {
            filtered = build(baked, source, length, version);
            first.voltum$setSodiumCache(filtered);
        }
        skipped += length - filtered.keptLength;
        return filtered.kept;
    }

    @SuppressWarnings("unchecked")
    private static BlockEntity get(Object source, int index) {
        return source instanceof BlockEntity[] array ? array[index] : ((List<BlockEntity>) source).get(index);
    }

    private static Filtered build(BakedBlocks baked, Object source, int length, int version) {
        Object[] sections = new Object[length];
        BlockEntity[] kept = new BlockEntity[length];
        int count = 0;
        int distinct = 0;
        for (int i = 0; i < length; i++) {
            BlockEntity blockEntity = get(source, i);
            Object section = baked.bakedSection(blockEntity);
            sections[i] = section;
            if (section == null) {
                kept[count++] = blockEntity;
                continue;
            }
            boolean known = false;
            for (int j = 0; j < distinct; j++) {
                if (seen[j] == section) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                if (distinct == seen.length) {
                    seen = Arrays.copyOf(seen, distinct * 2);
                }
                seen[distinct++] = section;
                kept[count++] = blockEntity;
            }
        }
        Arrays.fill(seen, 0, distinct, null);
        Object result;
        if (count == length) {
            result = source;
        } else if (source instanceof BlockEntity[]) {
            result = Arrays.copyOf(kept, count);
        } else {
            result = List.of(Arrays.copyOf(kept, count));
        }
        return new Filtered(source, sections, result, length, count, version, epoch);
    }

    public static int skipped() {
        return skipped;
    }

    public static void clear() {
        epoch++;
    }

}
