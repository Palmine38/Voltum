package voltum.bake;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import voltum.VoltumConfig;
import voltum.render.Occlusion;
//#if MC >= 26.3
import net.minecraft.world.level.block.entity.SignTextSlot;
//#endif

import java.util.Optional;

public enum Kind {
    HEAD,
    SIGN,
    BANNER;

    public static final Kind[] ALL = values();

    private static final Optional<Boolean> FOUND = Optional.of(Boolean.TRUE);

    public static Kind of(BlockEntity blockEntity) {
        if (blockEntity instanceof SkullBlockEntity) {
            return HEAD;
        }
        if (blockEntity instanceof SignBlockEntity) {
            return SIGN;
        }
        if (blockEntity instanceof BannerBlockEntity) {
            return BANNER;
        }
        return null;
    }

    public boolean enabled() {
        return switch (this) {
            case HEAD -> VoltumConfig.headsEnabled;
            case SIGN -> VoltumConfig.signsEnabled;
            case BANNER -> VoltumConfig.bannersEnabled;
        };
    }

    public boolean bake() {
        return enabled() && switch (this) {
            case HEAD -> VoltumConfig.headBake;
            case SIGN -> VoltumConfig.signBake;
            case BANNER -> VoltumConfig.bannerBake;
        };
    }

    public boolean distanceCulling() {
        return enabled() && switch (this) {
            case HEAD -> VoltumConfig.headDistanceCulling;
            case SIGN -> VoltumConfig.signDistanceCulling;
            case BANNER -> VoltumConfig.bannerDistanceCulling;
        };
    }

    public int distance() {
        return switch (this) {
            case HEAD -> VoltumConfig.headDistance;
            case SIGN -> VoltumConfig.signDistance;
            case BANNER -> VoltumConfig.bannerDistance;
        };
    }

    public boolean occlusion() {
        return enabled() && switch (this) {
            case HEAD -> VoltumConfig.headOcclusion;
            case SIGN -> VoltumConfig.signOcclusion;
            case BANNER -> VoltumConfig.bannerOcclusion;
        };
    }

    public double limit(double vanilla) {
        return distanceCulling() ? Math.min(vanilla, distance()) : vanilla;
    }

    public boolean occluded(BlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        BlockState state = blockEntity.getBlockState();
        return switch (this) {
            case HEAD -> {
                if (state.getBlock() instanceof AbstractSkullBlock skull) {
                    SkullBlock.Type type = skull.getType();
                    double margin = type == SkullBlock.Types.DRAGON ? 1.0 : type == SkullBlock.Types.PIGLIN ? 0.5 : 0.0;
                    yield Occlusion.blockHidden(pos, margin);
                }
                yield false;
            }
            case SIGN -> Occlusion.blockHidden(pos, 0.0, 0.0, 0.0, 1.0, state.getBlock() instanceof StandingSignBlock ? 1.1 : 1.0, 1.0);
            case BANNER -> state.getBlock() instanceof BannerBlock
                    ? Occlusion.blockHidden(pos, 0.0, 0.0, 0.0, 1.0, 2.0, 1.0)
                    : Occlusion.blockHidden(pos, 0.0, -1.0, 0.0, 1.0, 1.0, 1.0);
        };
    }

    boolean valid(BlockEntity blockEntity, BlockState state) {
        if (!blockEntity.getType().isValid(state)) {
            return false;
        }
        return switch (this) {
            case HEAD -> state.getBlock() instanceof AbstractSkullBlock;
            case SIGN -> state.getBlock() instanceof SignBlock && blockEntity instanceof SignBlockEntity sign
                    && !obfuscated(front(sign)) && !obfuscated(back(sign));
            case BANNER -> state.getBlock() instanceof AbstractBannerBlock;
        };
    }

    Object first(BlockEntity blockEntity) {
        return switch (this) {
            case HEAD -> ((SkullBlockEntity) blockEntity).getOwnerProfile();
            case SIGN -> front((SignBlockEntity) blockEntity);
            case BANNER -> ((BannerBlockEntity) blockEntity).getPatterns();
        };
    }

    Object second(BlockEntity blockEntity) {
        return this == SIGN ? back((SignBlockEntity) blockEntity) : null;
    }

    static boolean outlineDependsOnCamera(SignBlockEntity sign) {
        return cameraOutline(front(sign)) || cameraOutline(back(sign));
    }

    private static boolean cameraOutline(SignText text) {
        return text != null && text.hasGlowingText() && text.getColor().getTextColor() != DyeColor.BLACK.getTextColor();
    }

    static boolean outlineVisible(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != null && minecraft.options.getCameraType().isFirstPerson() && player.isScoping()) {
            return true;
        }
        Entity camera = minecraft.getCameraEntity();
        return camera != null && camera.distanceToSqr(Vec3.atCenterOf(pos)) < 256.0;
    }

    private static SignText front(SignBlockEntity sign) {
        //#if MC >= 26.3
        return sign.getText(SignTextSlot.FRONT);
        //#else
        return sign.getFrontText();
        //#endif
    }

    private static SignText back(SignBlockEntity sign) {
        //#if MC >= 26.3
        return sign.getText(SignTextSlot.BACK);
        //#else
        return sign.getBackText();
        //#endif
    }

    private static boolean obfuscated(SignText text) {
        if (text == null) {
            return false;
        }
        var lines = text.getMessages(Minecraft.getInstance().isTextFilteringEnabled());
        for (Component line : lines) {
            if (line.<Boolean>visit((style, string) -> style.isObfuscated() ? FOUND : Optional.empty(), Style.EMPTY).isPresent()) {
                return true;
            }
        }
        return false;
    }
}
