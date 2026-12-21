package voltum.render;

//#if MC >= 1.21.6
//#if MC >= 26.3
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;

import java.util.HashMap;
import java.util.Set;
import java.util.Collections;
//#else
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
//#if MC >= 26.2
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.ColorTargetState;
//#endif
//#endif
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.Identifier;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
//#endif

public final class FlagShader {

    public static final int MAX_FLAGS = 512;

    //#if MC >= 1.21.6
    public static final String UNIFORM = "VoltumFlags";
    private static final String NAMESPACE = "voltum";
    private static final String PREFIX = "flag/";
    private static final String FOG_PREFIX = "fog/";
    private static final String FLAG_FOG_PREFIX = "flagfog/";
    private static final Pattern FOG = Pattern.compile("\\b(fog_spherical_distance|fog_cylindrical_distance)\\s*\\(\\s*(voltum_Position|Position)\\s*\\)");
    private static final Pattern PROJECTED = Pattern.compile("ProjMat\\s*\\*\\s*ModelViewMat\\s*\\*\\s*vec4\\s*\\(\\s*(voltum_Position|Position)\\s*,\\s*1\\.0\\s*\\)");
    private static final Pattern POSITION = Pattern.compile("\\b(voltum_Position|Position)\\b");
    private static final Pattern MAIN = Pattern.compile("void\\s+main\\s*\\(\\s*\\)\\s*\\{");
    private static final Pattern INPUTS = Pattern.compile("\\b(Position|Normal|UV1)\\b");
    private static final String[] DECLARATIONS = {"in vec3 Position;", "in vec3 Normal;", "in ivec2 UV1;"};
    //#if MC >= 26.3
    private static final String GLOBALS = "#include <minecraft:globals.glsl>\n";
    //#elif MC >= 1.21.11
    private static final String GLOBALS = """
            layout(std140) uniform Globals {
                ivec3 CameraBlockPos;
                vec3 CameraOffset;
                vec2 ScreenSize;
                float GlintAlpha;
                float GameTime;
                int MenuBlurRadius;
                int UseRgss;
            };
            """;
    //#else
    private static final String GLOBALS = """
            layout(std140) uniform Globals {
                vec2 ScreenSize;
                float GlintAlpha;
                float GameTime;
                int MenuBlurRadius;
            };
            """;
    //#endif
    private static final String FLAGS = """
            layout(std140) uniform VoltumFlags {
                vec4 voltum_Flags[1024];
            };
            vec3 voltum_Position;
            vec3 voltum_Normal;
            ivec2 voltum_UV1;
            vec3 voltum_rotate(vec3 v, vec3 axis, float s, float c) {
                return v * c + cross(axis, v) * s + axis * dot(axis, v) * (1.0 - c);
            }
            void voltum_flag() {
                vec4 pivot = voltum_Flags[UV1.x * 2];
                vec4 axis = voltum_Flags[UV1.x * 2 + 1];
                float phase = mod(pivot.w + GameTime * 24000.0, 100.0) / 100.0;
                float angle = (-0.0125 + 0.01 * cos(6.2831855 * phase)) * 3.1415927;
                float s = sin(angle);
                float c = cos(angle);
                voltum_Position = pivot.xyz + voltum_rotate(Position - pivot.xyz, axis.xyz, s, c);
                voltum_Normal = voltum_rotate(Normal, axis.xyz, s, c);
                int overlay = int(axis.w);
                voltum_UV1 = ivec2(overlay & 65535, overlay >> 16);
            }
            """;

    private static final Map<RenderPipeline, RenderPipeline> PIPELINES = new IdentityHashMap<>();
    private static final Map<RenderPipeline, RenderPipeline> FOG_PIPELINES = new IdentityHashMap<>();
    private static final Map<RenderPipeline, RenderPipeline> FLAG_FOG_PIPELINES = new IdentityHashMap<>();

    private FlagShader() {
    }

    //#if MC >= 26.3
    private static final Set<RenderPipeline> INVALID = Collections.newSetFromMap(new IdentityHashMap<>());

    private static RenderPipeline pipeline(RenderPipeline base, Map<RenderPipeline, RenderPipeline> cache, String prefix) {
        RenderPipeline pipeline = cache.computeIfAbsent(base, b -> derive(b, prefix));
        if (INVALID.contains(pipeline)) {
            return null;
        }
        //#if MC < 26.4
        if (RenderSystem.getCompiledPipelineNullable(pipeline) == null) {
            INVALID.add(pipeline);
            return null;
        }
        //#endif
        return pipeline;
    }

    //#if MC >= 26.4
    public static void invalid(RenderPipeline pipeline) {
        INVALID.add(pipeline);
    }
    //#endif
    //#else
    private static RenderPipeline pipeline(RenderPipeline base, Map<RenderPipeline, RenderPipeline> cache, String prefix) {
        RenderPipeline pipeline = cache.computeIfAbsent(base, b -> derive(b, prefix));
        return RenderSystem.getDevice().precompilePipeline(pipeline).isValid() ? pipeline : null;
    }
    //#endif

    public static RenderPipeline pipeline(RenderPipeline base) {
        return pipeline(base, PIPELINES, PREFIX);
    }

    public static RenderPipeline fog(RenderPipeline base, boolean flag) {
        return flag ? pipeline(base, FLAG_FOG_PIPELINES, FLAG_FOG_PREFIX) : pipeline(base, FOG_PIPELINES, FOG_PREFIX);
    }

    private static RenderPipeline derive(RenderPipeline base, String prefix) {
        boolean flag = !prefix.equals(FOG_PREFIX);
        //#if MC >= 26.3
        Identifier vertex = base.getShaders().get(ShaderType.VERTEX);
        //#else
        Identifier vertex = base.getVertexShader();
        //#endif
        boolean globals = false;
        //#if MC >= 26.2
        for (BindGroupLayout.UniformDescription uniform : BindGroupLayout.flattenUniforms(base.getBindGroupLayouts())) {
        //#else
        for (RenderPipeline.UniformDescription uniform : base.getUniforms()) {
        //#endif
            globals |= uniform.name().equals("Globals");
        }
        Identifier shader = Identifier.fromNamespaceAndPath(NAMESPACE, prefix + vertex.getNamespace() + "/" + vertex.getPath());
        Identifier location = Identifier.fromNamespaceAndPath(NAMESPACE, "pipeline/" + prefix + base.getLocation().getNamespace() + "/" + base.getLocation().getPath());
        //#if MC >= 26.3
        ColorTargetState[] targets = base.getColorTargetStates().toArray(new ColorTargetState[0]);
        int active = targets.length;
        BindGroupLayout.Builder flags = BindGroupLayout.builder().withUniform(UNIFORM, UniformType.UNIFORM_BUFFER);
        if (!globals) {
            flags.withUniform("Globals", UniformType.UNIFORM_BUFFER);
        }
        Map<ShaderType, Identifier> shaders = new HashMap<>(base.getShaders());
        shaders.put(ShaderType.VERTEX, shader);
        RenderPipeline.Builder builder = RenderPipeline.builder(new RenderPipeline.Snippet(shaders, Optional.of(base.getShaderDefines()),
                        Optional.of(base.getBindGroupLayouts()), targets, active, Optional.ofNullable(base.getDepthStencilState()), Optional.of(base.getPolygonMode()),
                        Optional.of(base.isCull()), base.getVertexFormatBindings().toArray(new VertexFormat[0]), Optional.of(base.getPrimitiveTopology()),
                        base.pushConstantSize()))
                .withLocation(location)
                .withDepthStencilState(Optional.ofNullable(base.getDepthStencilState()));
        if (flag) {
            builder.withBindGroupLayout(flags.build());
        }
        //#elif MC >= 26.2
        ColorTargetState[] targets = base.getColorTargetStates().clone();
        int active = 0;
        for (int i = 0; i < targets.length; i++) {
            if (targets[i] != null) {
                active = i + 1;
            }
        }
        BindGroupLayout.Builder flags = BindGroupLayout.builder().withUniform(UNIFORM, UniformType.UNIFORM_BUFFER);
        if (!globals) {
            flags.withUniform("Globals", UniformType.UNIFORM_BUFFER);
        }
        RenderPipeline.Builder builder = RenderPipeline.builder(new RenderPipeline.Snippet(Optional.of(shader), Optional.of(base.getFragmentShader()),
                        Optional.of(base.getShaderDefines()), Optional.of(base.getBindGroupLayouts()), targets, active,
                        Optional.ofNullable(base.getDepthStencilState()), Optional.of(base.getPolygonMode()), Optional.of(base.isCull()),
                        base.getVertexFormatBindings().clone(), Optional.of(base.getPrimitiveTopology())))
                .withLocation(location)
                .withDepthStencilState(Optional.ofNullable(base.getDepthStencilState()));
        if (flag) {
            builder.withBindGroupLayout(flags.build());
        }
        //#elif MC >= 26.1
        RenderPipeline.Builder builder = RenderPipeline.builder(new RenderPipeline.Snippet(Optional.of(shader), Optional.of(base.getFragmentShader()),
                        Optional.of(base.getShaderDefines()), Optional.of(base.getSamplers()), Optional.of(base.getUniforms()), Optional.of(base.getColorTargetState()),
                        Optional.ofNullable(base.getDepthStencilState()), Optional.of(base.getPolygonMode()), Optional.of(base.isCull()),
                        Optional.of(base.getVertexFormat()), Optional.of(base.getVertexFormatMode())))
                .withLocation(location)
                .withDepthStencilState(Optional.ofNullable(base.getDepthStencilState()));
        if (flag) {
            builder.withUniform(UNIFORM, UniformType.UNIFORM_BUFFER);
            if (!globals) {
                builder.withUniform("Globals", UniformType.UNIFORM_BUFFER);
            }
        }
        //#else
        RenderPipeline.Builder builder = RenderPipeline.builder(new RenderPipeline.Snippet(Optional.of(shader), Optional.of(base.getFragmentShader()),
                        Optional.of(base.getShaderDefines()), Optional.of(base.getSamplers()), Optional.of(base.getUniforms()), base.getBlendFunction(),
                        Optional.of(base.getDepthTestFunction()), Optional.empty(), Optional.of(base.isCull()), Optional.of(base.isWriteColor()),
                        Optional.of(base.isWriteAlpha()), Optional.of(base.isWriteDepth()), Optional.of(base.getColorLogic()), Optional.of(base.getVertexFormat()),
                        Optional.of(base.getVertexFormatMode())))
                .withLocation(location)
                .withPolygonMode(base.getPolygonMode())
                .withDepthBias(base.getDepthBiasScaleFactor(), base.getDepthBiasConstant());
        if (flag) {
            builder.withUniform(UNIFORM, UniformType.UNIFORM_BUFFER);
            if (!globals) {
                builder.withUniform("Globals", UniformType.UNIFORM_BUFFER);
            }
        }
        //#endif
        return builder.build();
    }

    private static String prefix(Identifier id) {
        if (!id.getNamespace().equals(NAMESPACE)) {
            return null;
        }
        for (String prefix : new String[] {PREFIX, FOG_PREFIX, FLAG_FOG_PREFIX}) {
            if (id.getPath().startsWith(prefix)) {
                return prefix;
            }
        }
        return null;
    }

    public static Identifier original(Identifier id) {
        String prefix = prefix(id);
        if (prefix == null) {
            return null;
        }
        String rest = id.getPath().substring(prefix.length());
        int slash = rest.indexOf('/');
        return slash < 0 ? null : Identifier.fromNamespaceAndPath(rest.substring(0, slash), rest.substring(slash + 1));
    }

    public static String patch(Identifier id, String source) {
        String prefix = prefix(id);
        if (FOG_PREFIX.equals(prefix)) {
            return fog(source);
        }
        return FLAG_FOG_PREFIX.equals(prefix) ? fog(flag(source)) : flag(source);
    }

    private static String fog(String source) {
        if (source == null || !source.contains("ModelOffset") && !source.contains("dynamictransforms")) {
            return null;
        }
        Matcher main = MAIN.matcher(source);
        if (!main.find()) {
            return null;
        }
        String body = source.substring(main.end());
        if (POSITION.matcher(FOG.matcher(PROJECTED.matcher(body).replaceAll("")).replaceAll("")).find()) {
            return null;
        }
        return source.substring(0, main.end()) + FOG.matcher(body).replaceAll("$1($2 + ModelOffset)");
    }

    private static String flag(String source) {
        if (source == null) {
            return null;
        }
        for (String declaration : DECLARATIONS) {
            if (!source.contains(declaration)) {
                return null;
            }
        }
        Matcher main = MAIN.matcher(source);
        if (!main.find()) {
            return null;
        }
        String head = source.substring(0, main.start());
        String rest = head;
        for (String declaration : DECLARATIONS) {
            rest = rest.replace(declaration, "");
        }
        if (INPUTS.matcher(rest).find()) {
            return null;
        }
        String body = source.substring(main.end()).replaceAll("\\bPosition\\b", "voltum_Position").replaceAll("\\bNormal\\b", "voltum_Normal")
                .replaceAll("\\bUV1\\b", "voltum_UV1");
        return head + (source.contains("uniform Globals") ? "" : GLOBALS) + FLAGS + source.substring(main.start(), main.end()) + "\n    voltum_flag();" + body;
    }
    //#endif
}
