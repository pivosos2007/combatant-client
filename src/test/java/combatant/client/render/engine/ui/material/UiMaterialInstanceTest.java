/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiMaterialOperations;
import combatant.client.render.engine.ui.geometry.UiShape;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialInstanceTest {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "material/" + path);
    }

    private static <T> UiMaterialContract.Key<T> key(String path, Class<T> type) {
        return new UiMaterialContract.Key<>(id(path), type);
    }

    @Test void builtinInstancePreservesPresetAndRecomputesInputs() {
        var original = UiSurfaceMaterials.GRAPHITE.instantiate(Map.of());
        var overrides = new HashMap<String, Object>();
        overrides.put("roughness", .25f);
        overrides.put("lighting", UiMaterialLightingSpec.CURRENT);
        overrides.put("microtextureEnabled", true);
        var changed = original.with(overrides);
        overrides.clear();
        assertSame(UiSurfaceMaterialSpec.GRAPHITE, original.value());
        assertEquals(.25f, changed.value().roughness());
        assertEquals(original.value().detailScale(), changed.value().detailScale());
        assertEquals(UiMaterialContract.Inputs.NONE, original.requiredInputs());
        assertEquals(new UiMaterialContract.Inputs(UiMaterialLightingSpec.Source.CURRENT_TARGET, false, true),
                changed.requiredInputs());
        assertSame(original.definition(), changed.definition());
        assertSame(changed, changed.with(Map.of()));
        var geometry = UiShape.roundedRect(0, 0, 100, 50, 4);
        var paint = UiPaint.solid(0xffffffff);
        var operation = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                UiMaterialComponent.material(geometry, paint, changed));
        assertSame(changed.value(), operation.material());
        assertNull(UiMaterialEncoder.rejection(geometry, paint, operation.material()));
    }

    @Test void strictTypeRangeUnknownAndReadonlyRejection() {
        var definition = UiSurfaceMaterials.GRAPHITE;
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(Map.of("roughness", 1.01f)));
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(Map.of("roughness", Float.NaN)));
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(Map.of("roughness", .4d)));
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(Map.of("unknown", 1f)));
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(
                Map.of("mode", UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER)));
        assertNull(UiSurfaceMaterials.find("unknown"));
        assertNull(UiHoneycombMaterials.find("combatant:material/solid/graphite"));
        assertSame(definition, UiSurfaceMaterials.find("combatant:material/solid/graphite"));
        assertSame(definition, definition.instantiate(Map.of()).definition());
    }

    @Test void iceDependenciesAndUnsupportedLightingAreExplicit() {
        var ice = UiSurfaceMaterials.ICE.instantiate(
                Map.of("detailScale", 3.5f, "roughness", .4f, "bevelStrength", .2f));
        assertEquals(3.5f, ice.value().ice().density());
        assertEquals(.4f, ice.value().ice().frost());
        assertEquals(.2f, ice.value().ice().cracks());
        assertEquals(ice.value().texture(), ice.value().ice().texture());
        assertTrue(ice.requiredInputs().materialTexture());
        assertThrows(IllegalArgumentException.class, () -> ice.with(Map.of("detailScale", 7f)));
        assertThrows(IllegalArgumentException.class, () -> ice.with(Map.of("microtextureEnabled", false)));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceMaterials.PHOSPHOR_LED.instantiate(
                Map.of("lighting", UiMaterialLightingSpec.CURRENT)));
    }

    @Test void honeycombAndOpticsShareTheSameConstructionContract() {
        var honeycomb = UiHoneycombMaterials.HEX_PATH.instantiate(
                Map.of("gloss", 1.2f, "cellRadiusPx", 25f));
        assertEquals(1.2f, honeycomb.value().gloss());
        assertEquals(25f, honeycomb.value().cellRadiusPx());
        assertEquals(UiHoneycombMaterialSpec.HEX_PATH.lineOpacity(), honeycomb.value().lineOpacity());
        var optics = UiGlassMaterials.SOFT_LENS.instantiate(
                Map.of("filmThicknessNm", 600f, "specular", false));
        assertEquals(600f, optics.value().filmThicknessNm());
        assertFalse(optics.value().specular());
        assertEquals(UiMaterialContract.Inputs.BACKDROP, optics.requiredInputs());
    }

    private record Custom(float intensity, boolean backdrop) implements UiMaterialSpec.Content {}

    @Test void customFactoryRunsOnlyAfterValidationAndInstancesRetainDefinition() {
        var count = new AtomicInteger();
        var key = key("custom", Custom.class);
        var definition = new UiMaterialContract.Definition<>(key, new Custom(.1f, false), List.of(
                UiMaterialContract.Parameter.writableFloating("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, Custom::intensity),
                UiMaterialContract.Parameter.writableValue("backdrop", Boolean.class, UiMaterialContract.Unit.VALUE, Custom::backdrop)),
                v -> v.backdrop() ? UiMaterialContract.Inputs.BACKDROP : UiMaterialContract.Inputs.NONE,
                (base, v) -> { count.incrementAndGet(); return new Custom(v.floating("intensity"), v.get("backdrop", Boolean.class)); });
        assertThrows(IllegalArgumentException.class, () -> definition.instantiate(Map.of("intensity", .2f, "unknown", true)));
        assertEquals(0, count.get());
        var instance = definition.instantiate(Map.of("intensity", .6f));
        assertEquals(1, count.get());
        assertSame(definition, instance.definition());
        assertSame(definition, definition.instantiate(Map.of()).definition());
        var derived = instance.with(Map.of("backdrop", true));
        assertEquals(.6f, derived.value().intensity());
        assertFalse(instance.value().backdrop());
        assertEquals(UiMaterialContract.Inputs.BACKDROP, derived.requiredInputs());
        assertThrows(IllegalArgumentException.class, () -> UiMaterialComponent.material(UiShape.rect(0, 0, 10, 10),
                UiPaint.solid(-1), derived));
    }

    @Test void factoryMustPreserveRequestedValueAndValidateCandidate() {
        var parameter = UiMaterialContract.Parameter.writableFloating("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, Custom::intensity);
        var key = key("custom", Custom.class);
        var defaults = new Custom(.1f, false);
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialContract.Definition<>(key, defaults,
                List.of(parameter), v -> UiMaterialContract.Inputs.NONE));
        var ignored = new UiMaterialContract.Definition<>(key, defaults, List.of(parameter),
                v -> UiMaterialContract.Inputs.NONE, (base, v) -> base);
        assertThrows(IllegalArgumentException.class, () -> ignored.instantiate(Map.of("intensity", .7f)));
        var invalid = new UiMaterialContract.Definition<>(key, defaults, List.of(parameter),
                v -> UiMaterialContract.Inputs.NONE, (base, v) -> new Custom(Float.NaN, false));
        assertThrows(IllegalArgumentException.class, () -> invalid.instantiate(Map.of("intensity", .7f)));
        var unrelatedChange = new UiMaterialContract.Definition<>(key, defaults, List.of(parameter,
                UiMaterialContract.Parameter.writableValue("backdrop", Boolean.class, UiMaterialContract.Unit.VALUE, Custom::backdrop)),
                v -> UiMaterialContract.Inputs.NONE, (base, v) -> new Custom(v.floating("intensity"), true));
        assertThrows(IllegalArgumentException.class, () -> unrelatedChange.instantiate(Map.of("intensity", .7f)));
    }
}
