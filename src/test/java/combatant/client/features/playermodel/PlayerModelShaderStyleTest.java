/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.playermodel;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.features.playeranimator.render.PlayerRigCpuRenderer;
import combatant.client.render.engine.pipeline.entity.RigRenderPipelines;
import combatant.client.render.engine.rig.shader.PlayerRigLightingUniforms;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

class PlayerModelShaderStyleTest {
    private static final Path RIG_SHADERS = Path.of("src/main/resources/assets/combatant/shaders/entity/rig");

    @Test
    void optionsAreStableAndCoverAllShaderStyles() {
        assertEquals(List.of("Vanilla", "Neon Rim", "Hologram", "Frost", "Ember", "Prism"),
                PlayerModelShaderStyle.options());
        assertEquals("Vanilla", PlayerModelShaderStyle.VANILLA.option());
        assertEquals(0, PlayerModelShaderStyle.VANILLA.shaderId());
        Set<Integer> ids = new HashSet<>();
        for (PlayerModelShaderStyle style : PlayerModelShaderStyle.values()) {
            assertTrue(ids.add(style.shaderId()), "duplicate shader id for " + style);
            assertSame(style, PlayerModelShaderStyle.fromShaderId(style.shaderId()));
            assertEquals(style, PlayerModelShaderStyle.fromOption(style.option()));
        }
        assertEquals(PlayerModelShaderStyle.values().length, ids.size());
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromShaderId(99));
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromShaderId(-1));
    }

    @Test
    void lenientParsingKeepsLegacyAndUnknownValuesSafe() {
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromOption(null));
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromOption(""));
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromOption("vanilla"));
        assertSame(PlayerModelShaderStyle.VANILLA, PlayerModelShaderStyle.fromOption("unknown-style"));
        assertSame(PlayerModelShaderStyle.NEON_RIM, PlayerModelShaderStyle.fromOption(" Neon Rim "));
        assertSame(PlayerModelShaderStyle.NEON_RIM, PlayerModelShaderStyle.fromOption("neon_rim"));
        assertSame(PlayerModelShaderStyle.NEON_RIM, PlayerModelShaderStyle.fromOption("NeonRim"));
        assertSame(PlayerModelShaderStyle.HOLOGRAM, PlayerModelShaderStyle.fromOption("holo"));
        assertSame(PlayerModelShaderStyle.HOLOGRAM, PlayerModelShaderStyle.fromOption("Hologram / Scan"));
        assertSame(PlayerModelShaderStyle.FROST, PlayerModelShaderStyle.fromOption("ice"));
        assertSame(PlayerModelShaderStyle.EMBER, PlayerModelShaderStyle.fromOption("Inferno"));
        assertSame(PlayerModelShaderStyle.PRISM, PlayerModelShaderStyle.fromOption("chromatic"));
    }

    @Test
    void lightingUniformWritesCompleteStd140Block() {
        assertEquals(48, PlayerRigLightingUniforms.STD140_SIZE);
        assertEquals(0, PlayerRigLightingUniforms.STD140_SIZE % 16);
        ByteBuffer buffer = ByteBuffer.allocate(PlayerRigLightingUniforms.STD140_SIZE);
        int packedLight = (0x8C << 16) | 0x34;
        int tint = 0x336699;
        PlayerRigLightingUniforms.write(buffer, packedLight, 0.75f, 0.5f, tint,
                PlayerModelShaderStyle.PRISM.shaderId(), 12.5f, 0.25f);
        assertEquals(0, buffer.remaining(), "writer must fill exactly the declared 48-byte block");
        float[] values = readFloats(buffer);

        assertEquals((0x34 / 256.0f) + (0.5f / 16.0f), values[0], 1.0e-7f);
        assertEquals((0x8C / 256.0f) + (0.5f / 16.0f), values[1], 1.0e-7f);
        assertEquals(0.75f, values[2]);
        assertEquals(0.5f, values[3]);
        assertEquals(0x33 / 255.0f, values[4], 1.0e-7f);
        assertEquals(0x66 / 255.0f, values[5], 1.0e-7f);
        assertEquals(0x99 / 255.0f, values[6], 1.0e-7f);
        assertEquals(0.0f, values[7]);
        assertEquals(PlayerModelShaderStyle.PRISM.shaderId(), values[8]);
        assertEquals(12.5f, values[9]);
        assertEquals(0.25f, values[10]);
        assertEquals(1.0f, values[11]);
    }

    @Test
    void lightingUniformSanitizesStyleParameters() {
        ByteBuffer buffer = ByteBuffer.allocate(PlayerRigLightingUniforms.STD140_SIZE);
        PlayerRigLightingUniforms.write(buffer, 0, 1.0f, 0.0f, -1, -5, Float.NaN, 4.0f);
        float[] values = readFloats(buffer);
        assertEquals(1.0f, values[4]);
        assertEquals(1.0f, values[5]);
        assertEquals(1.0f, values[6]);
        assertEquals(0.0f, values[7]);
        assertEquals(PlayerRigLightingUniforms.VANILLA_STYLE_ID, values[8]);
        assertEquals(0.0f, values[9]);
        assertEquals(1.0f, values[10]);
        assertThrows(IllegalArgumentException.class, () -> PlayerRigLightingUniforms.write(
                ByteBuffer.allocate(PlayerRigLightingUniforms.STD140_SIZE - 1),
                0, 1.0f, 0.0f, -1, 0, 0.0f, 0.0f));
    }

    @Test
    void snapshotConstructorsStayCompatibleAndCarryStyle() {
        PlayerModels.Ready ready = new PlayerModels.Ready(List.of(),
                Identifier.fromNamespaceAndPath("combatant", "player_models/test"));
        var rig = PlayerModels.freezePose(new combatant.client.features.playeranimator.PlayerRigInstance());
        var skin = new PlayerRigCpuRenderer.ReplacementSkinCache();

        var legacy = new PlayerModels.Snapshot(ready, rig, new Matrix4f(), skin);
        assertEquals(PlayerModelShaderStyle.VANILLA, legacy.shaderStyle());
        assertEquals(0.0f, legacy.shaderTime());
        assertEquals(0.0f, legacy.shaderVariant());
        assertEquals(1.0f, legacy.opacity());

        var legacyFade = new PlayerModels.Snapshot(ready, rig, new Matrix4f(), skin, 0.4f, 0.2f);
        assertEquals(0.4f, legacyFade.opacity());
        assertEquals(0.2f, legacyFade.hit());
        assertEquals(PlayerModelShaderStyle.VANILLA, legacyFade.shaderStyle());

        var styled = new PlayerModels.Snapshot(ready, rig, new Matrix4f(), skin,
                1.0f, 0.0f, PlayerModelShaderStyle.EMBER, 3.5f, 2.0f);
        assertEquals(PlayerModelShaderStyle.EMBER, styled.shaderStyle());
        assertEquals(3.5f, styled.shaderTime());
        assertEquals(1.0f, styled.shaderVariant());

        var sanitized = new PlayerModels.Snapshot(ready, rig, new Matrix4f(), skin,
                1.0f, 0.0f, null, Float.NaN, Float.NaN);
        assertEquals(PlayerModelShaderStyle.VANILLA, sanitized.shaderStyle());
        assertEquals(0.0f, sanitized.shaderTime());
        assertEquals(0.0f, sanitized.shaderVariant());
    }

    @Test
    void animationClockAndVariantAreDeterministic() {
        assertEquals(0.0f, PlayerModels.animationTimeSeconds(0, 0.0f));
        assertEquals(1.025f, PlayerModels.animationTimeSeconds(20, 0.5f), 1.0e-6f);
        assertEquals(1.05f, PlayerModels.animationTimeSeconds(20, 5.0f), 1.0e-6f);
        assertEquals(1.0f, PlayerModels.animationTimeSeconds(20, -3.0f), 1.0e-6f);
        assertEquals(0.0f, PlayerModels.animationTimeSeconds(72_000, 0.0f), 1.0e-6f);
        assertEquals(3599.0f, PlayerModels.animationTimeSeconds(-20, 0.0f), 1.0e-4f);

        UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID second = UUID.fromString("12345678-1234-5678-9abc-def012345678");
        float a = PlayerModels.variantFor(first);
        float b = PlayerModels.variantFor(second);
        assertEquals(a, PlayerModels.variantFor(first));
        assertTrue(a >= 0.0f && a < 1.0f);
        assertTrue(b >= 0.0f && b < 1.0f);
        assertNotEquals(a, b);
        assertEquals(0.0f, PlayerModels.variantFor((UUID) null));
    }

    @Test
    void shaderSourcesDeclareExtendedLightingBlockAndAllStyles() throws Exception {
        String style = Files.readString(RIG_SHADERS.resolve("player_style.glsl"));
        assertTrue(style.contains("if (style < 0.5) return shaded;"), "Vanilla must bypass style math");
        for (String label : List.of("Neon Rim", "Hologram", "Frost", "Ember", "Prism")) {
            assertTrue(style.contains(label), "missing style branch: " + label);
        }
        for (String file : List.of("rig_player_lit_cutout.frag", "rig_player_lit_translucent.frag")) {
            String source = Files.readString(RIG_SHADERS.resolve(file));
            assertTrue(source.contains("<combatant:shaders/entity/rig/player_style.glsl>"), file);
            assertTrue(source.contains("combatantApplyPlayerStyle("), file);
            assertLightingBlock(source, file);
        }
        String mask = Files.readString(RIG_SHADERS.resolve("rig_player_shader_esp_mask.frag"));
        assertLightingBlock(mask, "rig_player_shader_esp_mask.frag");
    }

    @Test
    void playerPipelinesRemainCompatibleWithAllColorFormats() {
        assertSame(RigRenderPipelines.PLAYER_RIG_FAST_CUTOUT,
                RigRenderPipelines.playerPipeline(false, GpuFormat.RGBA8_UNORM));
        assertSame(RigRenderPipelines.PLAYER_RIG_FAST_TRANSLUCENT,
                RigRenderPipelines.playerPipeline(true, GpuFormat.RGBA8_UNORM));
        assertSame(RigRenderPipelines.PLAYER_RIG_FAST_CUTOUT_HDR,
                RigRenderPipelines.playerPipeline(false, GpuFormat.RGBA16_FLOAT));
        assertSame(RigRenderPipelines.PLAYER_RIG_FAST_TRANSLUCENT_HDR,
                RigRenderPipelines.playerPipeline(true, GpuFormat.RGBA16_FLOAT));
        assertNull(RigRenderPipelines.playerPipeline(false, GpuFormat.R8_UNORM));
        for (var pipeline : List.of(RigRenderPipelines.PLAYER_RIG_FAST_CUTOUT,
                RigRenderPipelines.PLAYER_RIG_FAST_TRANSLUCENT,
                RigRenderPipelines.PLAYER_RIG_FAST_CUTOUT_HDR,
                RigRenderPipelines.PLAYER_RIG_FAST_TRANSLUCENT_HDR,
                RigRenderPipelines.PLAYER_RIG_SHADER_ESP_MASK)) {
            assertTrue(RigRenderPipelines.isPlayerGpuPipeline(pipeline));
        }
        assertTrue(RigRenderPipelines.PLAYER_RIG_FAST_CUTOUT.getShaders().values().stream()
                .anyMatch(id -> id.getPath().endsWith("rig_player_lit_cutout.frag")));
        assertTrue(RigRenderPipelines.PLAYER_RIG_FAST_TRANSLUCENT.getShaders().values().stream()
                .anyMatch(id -> id.getPath().endsWith("rig_player_lit_translucent.frag")));
    }

    @Test
    void playerRigShadersCompileForOpenGlAndVulkanInSdrAndLinear() throws Exception {
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        assertNotEquals(0L, compiler);
        assertNotEquals(0L, options);
        try {
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (String name : List.of("rig_player_lit_cutout.frag", "rig_player_lit_translucent.frag")) {
                    String source = expand("assets/combatant/shaders/entity/rig/" + name, new HashSet<>());
                    compile(compiler, options, name + " SDR", source, "");
                    compile(compiler, options, name + " LINEAR", source,
                            "#define COMBATANT_RIG_SCENE_LINEAR\n");
                }
                String mask = expand("assets/combatant/shaders/entity/rig/rig_player_shader_esp_mask.frag",
                        new HashSet<>());
                compile(compiler, options, "rig_player_shader_esp_mask.frag", mask, "");
                String vertex = expand("assets/combatant/shaders/entity/rig/rig_player_fast.vert", new HashSet<>());
                compileVertex(compiler, options, "rig_player_fast.vert", vertex,
                        "#define COMBATANT_WORLD_FOG\n");
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    private static void assertLightingBlock(String source, String file) {
        Matcher matcher = Pattern.compile(
                "layout\\(std140\\) uniform RigPlayerLighting \\{([^}]*)\\}", Pattern.DOTALL).matcher(source);
        assertTrue(matcher.find(), file + " must declare RigPlayerLighting");
        String body = matcher.group(1);
        assertTrue(body.contains("u_LightCoord"), file);
        assertTrue(body.contains("u_EntityTint"), file);
        assertTrue(body.contains("u_StyleParams"), file);
        assertEquals(3, body.split("vec4").length - 1, file + " must declare exactly three vec4 members");
    }

    private static float[] readFloats(ByteBuffer written) {
        ByteBuffer view = written.duplicate().order(ByteOrder.nativeOrder());
        view.flip();
        float[] values = new float[written.capacity() / 4];
        for (int i = 0; i < values.length; i++) {
            assertTrue(view.remaining() >= 4, "missing float " + i);
            values[i] = view.getFloat();
        }
        assertEquals(0, view.remaining());
        return values;
    }

    private static void compile(long compiler, long options, String name, String source, String defines) {
        source = source.replaceFirst("#version [^\\n]+", "#version 460 core\n" + defines);
        long result = shaderc_compile_into_spv(compiler, source, shaderc_fragment_shader, name, "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    name + ": " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }

    private static void compileVertex(long compiler, long options, String name, String source, String defines) {
        source = source.replaceFirst("#version [^\\n]+", "#version 460 core\n" + defines);
        long result = shaderc_compile_into_spv(compiler, source, shaderc_vertex_shader, name, "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    name + ": " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }

    private static String expand(String path, Set<String> included) throws Exception {
        String source = resource(path);
        Matcher matcher = Pattern.compile("(?m)^\\s*#include\\s+([<\"])([^>\"]+)[>\"]").matcher(source);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(2);
            String include;
            if (matcher.group(1).equals("\"")) {
                include = Path.of(path).getParent().resolve(name).normalize().toString().replace('\\', '/');
            } else {
                String[] parts = name.split(":", 2);
                include = "assets/" + parts[0] + "/"
                        + (parts[1].startsWith("shaders/") ? parts[1] : "shaders/include/" + parts[1]);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(
                    included.add(include) ? expand(include, included) : ""));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String resource(String path) throws Exception {
        Path local = Path.of("src/main/resources", path);
        if (Files.isRegularFile(local)) return Files.readString(local);
        try (var stream = PlayerModelShaderStyleTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
