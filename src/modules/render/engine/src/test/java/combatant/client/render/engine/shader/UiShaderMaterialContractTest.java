/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static combatant.client.render.engine.shader.UiShaderMaterialContract.*;

final class UiShaderMaterialContractTest {
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("test", "shaders/custom/tint.glsl");
    private static final List<Slot> LAYOUT = List.of(new Slot("intensity", Kind.FLOAT),
            new Slot("tint", Kind.ARGB), new Slot("enabled", Kind.BOOL));
    private static final String SOURCE = "// @ui-material-parameters float intensity, argb tint, bool enabled\n"
            + "vec4 uiMaterialShade(vec3 base, vec2 local, vec2 size) { return uiParam_tint(); }\n";

    @Test void layoutAndResourceIdentityDeterminePermutationNotParameterValues() {
        for (int clip = 0; clip < 3; clip++) for (boolean storage : new boolean[]{false, true}) {
            var variant = variant(variantId(SHADER, signature(LAYOUT), clip, storage));
            assertEquals(SHADER, variant.resource());
            assertEquals(clip, variant.clipMode());
            assertEquals(storage, variant.storage());
            String wrapped = wrap(variant, SOURCE);
            assertTrue(wrapped.startsWith(storage || clip == 1 ? "#version 430 core" : "#version 420 core"));
            assertTrue(wrapped.contains("float uiParam_intensity() { return uiMaterialFloat(0); }"));
            assertTrue(wrapped.contains("vec4 uiParam_tint() { return uiMaterialColor(1); }"));
            assertTrue(wrapped.contains("bool uiParam_enabled() { return uiMaterialBool(2); }"));
            assertTrue(wrapped.contains("COMBATANT_SHADER_MATERIAL"));
        }
    }

    @Test void composedVariantPreservesBothIndependentTransports() {
        var ids = new java.util.HashSet<Identifier>();
        for (int clip = 0; clip < 3; clip++) for (int gradient = -1; gradient <= 1; gradient++) {
            for (boolean storage : new boolean[]{false, true}) {
                var id = variantId(SHADER, signature(LAYOUT), clip, storage, gradient);
                assertTrue(ids.add(id));
                var v = variant(id);
                assertEquals(gradient, v.gradientMode());
                assertEquals(storage, v.storage());
                assertEquals(clip, v.clipMode());
                assertEquals(SHADER, v.resource());
                var wrapped = wrap(v, SOURCE);
                assertEquals(gradient >= 0, wrapped.contains("#define COMBATANT_MATERIAL_COMBINED 1"));
                assertEquals(gradient == 1, wrapped.contains("#define COMBATANT_GRADIENT_STORAGE 1"));
                assertEquals(storage, wrapped.contains("#define COMBATANT_MATERIAL_STORAGE 1"));
                assertTrue(wrapped.startsWith(storage || clip == 1 || gradient == 1
                        ? "#version 430 core" : "#version 420 core"));
            }
        }
        assertEquals(18, ids.size());
    }

    @Test void staleLayoutAndUnsupportedDeclarationsFailBeforeCompilation() {
        var variant = variant(variantId(SHADER, signature(LAYOUT), 0, false));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, SOURCE.replace("float intensity", "argb intensity")));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, SOURCE.replace("float intensity, argb tint", "argb tint, float intensity")));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, SOURCE + "uniform sampler2D other;"));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, SOURCE + "\n#define OTHER 1"));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, SOURCE + "\n// @ui-material-parameters"));
        assertThrows(IllegalArgumentException.class, () -> wrap(variant, "vec4 uiMaterialShade(vec3 b, vec2 l, vec2 s) { return vec4(b,1); }"));
    }

    @Test void sceneAndAssetAccessorsHaveSeparateSlotsAndCoordinateContracts() {
        var layout = List.of(new Slot("strength", Kind.FLOAT), new Slot("pattern", Kind.TEXTURE),
                new Slot("backdrop", Kind.SCENE));
        var v = variant(variantId(SHADER, signature(layout), 2, false, 1));
        String source = "// @ui-material-parameters float strength, texture pattern, scene backdrop\n"
                + "vec4 uiMaterialShade(vec3 b, vec2 l, vec2 s) { return uiSample_backdrop(vec2(0)); }";
        String wrapped = wrap(v, source);
        assertTrue(wrapped.contains("COMBATANT_MATERIAL_PARAMETER_COUNT 1"));
        assertTrue(wrapped.contains("layout(binding = 10) uniform sampler2D uiMaterialTexture0;"));
        assertTrue(wrapped.contains("layout(binding = 11) uniform sampler2D uiMaterialTexture1;"));
        assertTrue(wrapped.contains("uiSample_pattern(vec2 uv)"));
        assertTrue(wrapped.contains("uiSample_backdrop(vec2 offsetPx)"));
        assertTrue(wrapped.contains("gl_FragCoord.xy + offsetPx"));
        assertThrows(IllegalArgumentException.class, () -> wrap(v, source.replace("scene backdrop", "texture backdrop")));
    }

    @Test void namedTextureAccessorsDoNotConsumeParameterWords() {
        var layout = List.of(new Slot("strength", Kind.FLOAT), new Slot("pattern", Kind.TEXTURE),
                new Slot("enabled", Kind.BOOL), new Slot("detail", Kind.TEXTURE));
        var shader = variant(variantId(SHADER, signature(layout), 2, false, 1));
        String source = "// @ui-material-parameters float strength, texture pattern, bool enabled, texture detail\n"
                + "vec4 uiMaterialShade(vec3 b, vec2 l, vec2 s) { return uiSample_pattern(l/s); }";
        String wrapped = wrap(shader, source);
        assertTrue(wrapped.contains("COMBATANT_MATERIAL_PARAMETER_COUNT 2"));
        assertTrue(wrapped.contains("uiMaterialBool(1)"));
        assertTrue(wrapped.contains("layout(binding = 10) uniform sampler2D uiMaterialTexture0;"));
        assertTrue(wrapped.contains("layout(binding = 11) uniform sampler2D uiMaterialTexture1;"));
        assertTrue(wrapped.contains("vec4 uiSample_pattern(vec2 uv)"));
        assertThrows(IllegalArgumentException.class, () -> wrap(shader, source.replace("texture detail", "argb detail")));
        assertThrows(IllegalArgumentException.class, () -> wrap(shader, source + "\nuniform sampler2D rogue;"));
    }

}
