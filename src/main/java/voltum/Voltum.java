package voltum;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
//#if MC >= 26.4
import voltum.config.OwnConfig;
//#else
import eu.midnightdust.lib.config.MidnightConfig;
//#endif
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
import voltum.config.ConfigValues;
import voltum.render.HeadRendering;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public class Voltum implements ClientModInitializer {

    public static final String MOD_ID = "voltum";
    public static final Logger LOGGER = LoggerFactory.getLogger("Voltum");

    private static final Map<String, String> HEAD_SETTINGS = Map.of(
            "enabled", "headsEnabled",
            "atlas", "headAtlas",
            "batchEntities", "headBatching",
            "skinCache", "headSkinCache",
            "bake", "headBake",
            "distanceCulling", "headDistanceCulling",
            "headDistance", "headDistance",
            "occlusionCulling", "headOcclusion");

    @Override
    public void onInitializeClient() {
        migrate();
        ConfigValues.captureDefaults();
        //#if MC >= 26.4
        OwnConfig.init(MOD_ID, VoltumConfig.class);
        //#else
        MidnightConfig.init(MOD_ID, VoltumConfig.class);
        //#endif
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            HeadRendering.tick();
            BakedBlocks.INSTANCE.tick();
            BakedEntities.INSTANCE.tick();
        });
        Diagnostics.register();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> onRenderThread(client, () -> {
            BakedBlocks.INSTANCE.clear();
            BakedEntities.INSTANCE.clear();
            HeadRendering.clear();
        }));
    }

    private static void migrate() {
        FabricLoader loader = FabricLoader.getInstance();
        Path config = loader.getConfigDir().resolve(MOD_ID + ".json");
        Path framesConfig = loader.getConfigDir().resolve("fastimageframes.json");
        JsonObject current = read(config);
        if (current != null && !Files.exists(framesConfig)) {
            JsonObject frames = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : current.entrySet()) {
                if (!HEAD_SETTINGS.containsValue(entry.getKey())) {
                    frames.add(entry.getKey().equals("framesEnabled") ? "enabled" : entry.getKey(), entry.getValue());
                }
            }
            if (frames.size() > 0) {
                try {
                    Files.writeString(framesConfig, frames.toString(), StandardCharsets.UTF_8);
                    LOGGER.info("Item frame settings of Voltum copied to {} for Fast ImageFrames", framesConfig.getFileName());
                } catch (IOException e) {
                    LOGGER.warn("Could not copy the item frame settings of Voltum", e);
                }
            }
        }
        if (current == null) {
            JsonObject heads = read(loader.getConfigDir().resolve("fastheads.json"));
            JsonObject merged = new JsonObject();
            if (heads != null) {
                for (Map.Entry<String, JsonElement> entry : heads.entrySet()) {
                    String name = HEAD_SETTINGS.get(entry.getKey());
                    if (name != null) {
                        merged.add(name, entry.getValue());
                    }
                }
            }
            if (merged.size() > 0) {
                try {
                    Files.writeString(config, merged.toString(), StandardCharsets.UTF_8);
                    LOGGER.info("Settings of Fast Heads copied to {}", config.getFileName());
                } catch (IOException e) {
                    LOGGER.warn("Could not copy the settings of Fast Heads", e);
                }
            }
        }
    }

    private static JsonObject read(Path path) {
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            JsonElement json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            return json.isJsonObject() ? json.getAsJsonObject() : null;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", path.getFileName(), e);
            return null;
        }
    }

    private static void onRenderThread(Minecraft client, Runnable runnable) {
        if (client.isSameThread()) {
            runnable.run();
        } else {
            client.execute(runnable);
        }
    }

}
