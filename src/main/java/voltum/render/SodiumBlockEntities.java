package voltum.render;

import net.minecraft.world.level.block.entity.BlockEntity;
import voltum.bake.Bakeable;
import voltum.bake.BakedBlocks;

import java.util.Arrays;

public final class SodiumBlockEntities {

    public static boolean enabled = true;

    private static Object[] seen = new Object[8];
    private static int skipped;
    private static int epoch;

    private static final class Filtered {

        private final BlockEntity[] source;
        private final Object[] sections;
        private final BlockEntity[] kept;
        private final int epoch;
        private int version;

        private Filtered(BlockEntity[] source, Object[] sections, BlockEntity[] kept, int version, int epoch) {
            this.source = source;
            this.sections = sections;
            this.kept = kept;
            this.version = version;
            this.epoch = epoch;
        }

        private boolean unchanged(BakedBlocks baked) {
            for (int i = 0; i < source.length; i++) {
                if (baked.bakedSection(source[i]) != sections[i]) {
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
        BakedBlocks baked = BakedBlocks.INSTANCE;
        int version = baked.bakeVersion();
        Bakeable first = (Bakeable) blockEntities[0];
        Filtered filtered = first.voltum$sodiumCache() instanceof Filtered cached && cached.source == blockEntities && cached.epoch == epoch ? cached : null;
        if (filtered != null && filtered.version != version && filtered.unchanged(baked)) {
            filtered.version = version;
        }
        if (filtered == null || filtered.version != version) {
            filtered = build(baked, blockEntities, version);
            first.voltum$setSodiumCache(filtered);
        }
        skipped += blockEntities.length - filtered.kept.length;
        return filtered.kept;
    }

    private static Filtered build(BakedBlocks baked, BlockEntity[] blockEntities, int version) {
        int length = blockEntities.length;
        Object[] sections = new Object[length];
        BlockEntity[] kept = new BlockEntity[length];
        int count = 0;
        int distinct = 0;
        for (int i = 0; i < length; i++) {
            BlockEntity blockEntity = blockEntities[i];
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
        return new Filtered(blockEntities, sections, count == length ? blockEntities : Arrays.copyOf(kept, count), version, epoch);
    }

    public static int skipped() {
        return skipped;
    }

    public static void clear() {
        epoch++;
    }

}
