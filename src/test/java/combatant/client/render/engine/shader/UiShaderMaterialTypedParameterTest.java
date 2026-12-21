/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.shader;

import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static combatant.client.render.engine.shader.UiShaderMaterialContract.Kind;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.Slot;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.signature;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.variant;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.variantId;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.wrap;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class UiShaderMaterialTypedParameterTest {
    private static final Identifier RESOURCE = Identifier.fromNamespaceAndPath("test", "shaders/custom/typed_parameters.glsl");
    private static final String SOURCE = """
            // @ui-material-parameters int mode, float gain, vec2 offset, vec3 axis, vec4 bounds
            vec4 uiMaterialShade(vec3 baseColor, vec2 local, vec2 size) {
                vec2 shifted = local + uiParam_offset();
                float mixWeight = clamp(uiParam_bounds().x + shifted.x * 0.0001, 0.0, 1.0);
                vec3 lit = baseColor * uiParam_gain() + uiParam_axis() * 0.0;
                return vec4(mix(baseColor, lit, mixWeight), float(uiParam_mode()) / 7.0);
            }
            """;

    private static final List<Slot> LAYOUT = List.of(
            new Slot("mode", Kind.INT), new Slot("gain", Kind.FLOAT),
            new Slot("offset", Kind.VEC2), new Slot("axis", Kind.VEC3), new Slot("bounds", Kind.VEC4));

    @Test void wrappedAccessorsAdvanceByPackedWordCounts() {
        var variant = variant(variantId(RESOURCE, signature(LAYOUT), 0, false));
        String wrapped = wrap(variant, SOURCE);
        assertTrue(wrapped.contains("COMBATANT_MATERIAL_PARAMETER_COUNT 11"));
        assertTrue(wrapped.contains("int uiParam_mode() { return uiMaterialInt(0); }"));
        assertTrue(wrapped.contains("float uiParam_gain() { return uiMaterialFloat(1); }"));
        assertTrue(wrapped.contains("vec2 uiParam_offset() { return uiMaterialVec2(2); }"));
        assertTrue(wrapped.contains("vec3 uiParam_axis() { return uiMaterialVec3(4); }"));
        assertTrue(wrapped.contains("vec4 uiParam_bounds() { return uiMaterialVec4(7); }"));
        assertThrows(IllegalArgumentException.class, () -> Kind.parse("ivec2"));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant,
                SOURCE.replace("vec3 axis", "ivec3 axis")));
    }

    @Test void generatedTypedReadersCompileForOpenGlAndVulkan() {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(
                ResourceManager.class.getClassLoader(), new Class<?>[]{ResourceManager.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new UnsupportedOperationException(method.getName());
                    Identifier id = (Identifier) args[0];
                    if (id.getNamespace().equals("test") && id.getPath().equals("shaders/custom/typed_parameters.glsl"))
                        return Optional.of(new Resource(null, () -> new ByteArrayInputStream(
                                SOURCE.getBytes(StandardCharsets.UTF_8))));
                    Path path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
                    return Files.isRegularFile(path)
                            ? Optional.of(new Resource(null, () -> Files.newInputStream(path))) : Optional.empty();
                });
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
                for (int clip = 0; clip < 3; clip++) for (boolean storage : new boolean[]{false, true}) {
                    Identifier id = variantId(RESOURCE, signature(LAYOUT), clip, storage);
                    String source = CombatantShaderSources.load(resources, id);
                    assertFalse(source.contains("#include"), id.toString());
                    if (vulkan) {
                        source = source.replaceFirst("#version (420|430) core", "#version 450 core");
                        source = CombatantShaderSources.ensureVulkanMacro(source);
                    }
                    long result = ShadercTestCompiler.compile(compiler, source, shaderc_fragment_shader,
                            id.toString(), "main", options);
                    assertNotEquals(0L, result);
                    try {
                        assertEquals(shaderc_compilation_status_success,
                                shaderc_result_get_compilation_status(result),
                                id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
                    } finally {
                        shaderc_result_release(result);
                    }
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    @Test void definitionSchemaExposesIntegerVectorsWithRanges() {
        var definition = UiShaderMaterialSpec.definition(
                Identifier.fromNamespaceAndPath("combatant", "material/shader/typed-test"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/typed_parameters.glsl"),
                List.of(
                        new UiShaderMaterialSpec.Int("mode", UiMaterialContract.Unit.VALUE, 0, 7, 3),
                        new UiShaderMaterialSpec.Scalar("gain", UiMaterialContract.Unit.FRACTION, 0f, 2f, 1f),
                        new UiShaderMaterialSpec.Vector2("offset", UiMaterialContract.Unit.LOGICAL_PX,
                                -32f, 32f, new UiMaterialContract.Vector2(2f, -3f)),
                        new UiShaderMaterialSpec.Vector3("axis", UiMaterialContract.Unit.SCALAR,
                                -1f, 1f, new UiMaterialContract.Vector3(0f, 0f, 1f)),
                        new UiShaderMaterialSpec.Vector4("bounds", UiMaterialContract.Unit.SCALAR,
                                0f, 1f, new UiMaterialContract.Vector4(0f, 0f, 1f, 1f))));
        var instance = definition.instantiate(java.util.Map.of(
                "mode", 5, "gain", 1.5f,
                "offset", new UiMaterialContract.Vector2(-4f, 8f),
                "axis", new UiMaterialContract.Vector3(1f, 0f, -1f),
                "bounds", new UiMaterialContract.Vector4(.25f, .5f, .75f, 1f)));
        assertEquals(11, instance.value().wordCount());
        assertEquals(5, instance.value().word(0));
        assertEquals(new UiMaterialContract.Vector4(.25f, .5f, .75f, 1f),
                definition.parameters().get(4).value(instance.value()));
        assertEquals(UiMaterialContract.Inputs.NONE, instance.requiredInputs());
        assertThrows(IllegalArgumentException.class, () -> instance.with(java.util.Map.of("mode", -1)));
        assertThrows(IllegalArgumentException.class, () -> instance.with(java.util.Map.of("axis",
                new UiMaterialContract.Vector3(0f, 2f, 0f))));
    }
}
