package voltum.bake;

public interface BakeableHead {

    BakedHeads.Section fh$section();

    void fh$setSection(BakedHeads.Section section);

    int fh$retryTick();

    void fh$setRetryTick(int tick);
}
