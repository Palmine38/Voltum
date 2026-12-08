package voltum;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
//#if MC >= 26.1
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
//#else
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
//#endif
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import voltum.bake.BakedBlocks;
import voltum.render.Occlusion;
import java.util.Locale;

public final class Diagnostics {

    private static final int DUMP = 0;
    private static final int REUPLOAD = 1;
    private static final int REBAKE = 2;

    private static long[] occlusionStats;
    private static long occlusionTime;

    private Diagnostics() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) -> {
            LiteralArgumentBuilder<FabricClientCommandSource> debug = literal("debug")
                    .executes(context -> dump(context.getSource(), DUMP))
                    .then(literal("reupload").executes(context -> dump(context.getSource(), REUPLOAD)))
                    .then(literal("rebake").executes(context -> dump(context.getSource(), REBAKE)))
                    .then(literal("occlusion").executes(context -> occlusion(context.getSource())))
                    .then(literal("gpu")
                            .then(literal("on").executes(context -> gpu(context.getSource(), true)))
                            .then(literal("off").executes(context -> gpu(context.getSource(), false))));
            dispatcher.register(literal("voltum").then(debug));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        //#if MC >= 26.1
        return ClientCommands.literal(name);
        //#else
        return ClientCommandManager.literal(name);
        //#endif
    }

    private static int occlusion(FabricClientCommandSource source) {
        long[] now = Occlusion.stats();
        long time = System.nanoTime();
        if (occlusionStats == null) {
            occlusionStats = now;
            occlusionTime = time;
            source.sendFeedback(Component.translatable("voltum.debug.occlusion.start"));
            return 1;
        }
        long frames = Math.max(1, now[0] - occlusionStats[0]);
        double seconds = (time - occlusionTime) / 1e9;
        source.sendFeedback(Component.translatable("voltum.debug.occlusion",
                String.format(Locale.ROOT, "%.1f", seconds),
                String.format(Locale.ROOT, "%.0f", frames / seconds),
                String.format(Locale.ROOT, "%.1f", (double) (now[1] - occlusionStats[1]) / frames),
                String.format(Locale.ROOT, "%.0f", (now[2] - occlusionStats[2]) / 1000.0 / frames),
                String.format(Locale.ROOT, "%.0f", 100.0 * (now[3] - occlusionStats[3]) / frames),
                String.format(Locale.ROOT, "%.1f", (now[4] - occlusionStats[4]) / seconds)));
        occlusionStats = now;
        occlusionTime = time;
        return 1;
    }

    private static int gpu(FabricClientCommandSource source, boolean on) {
        BakedBlocks.gpu(on);
        source.sendFeedback(Component.translatable("voltum.debug.gpu", on ? "on" : "off"));
        return 1;
    }

    private static int dump(FabricClientCommandSource source, int action) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockEntity blockEntity = null;
        if (minecraft.level != null && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            blockEntity = minecraft.level.getBlockEntity(hit.getBlockPos());
        }
        if (blockEntity == null) {
            source.sendError(Component.translatable("voltum.debug.look"));
            return 0;
        }
        Voltum.LOGGER.info("[Voltum debug] {}", BakedBlocks.INSTANCE.describe(blockEntity));
        if (action == REUPLOAD) {
            BakedBlocks.INSTANCE.reupload(blockEntity);
        } else if (action == REBAKE) {
            BakedBlocks.INSTANCE.rebake(blockEntity);
        }
        source.sendFeedback(Component.translatable(action == REUPLOAD ? "voltum.debug.reupload" : action == REBAKE ? "voltum.debug.rebake" : "voltum.debug.written"));
        return 1;
    }
}
