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

    private static <T> UiMaterialRegistry.Key<T> key(String path, Class<T> type) {
        return new UiMaterialRegistry.Key<>(id(path), type);
    }

    @Test void builtinInstancePreservesPresetAndRecomputesInputs() {
        var registry = UiMaterialCatalog.registry();
        var key = key("solid/graphite", UiSurfaceMaterialSpec.class);
        var original = registry.instantiate(key, Map.of());
        var overrides = new HashMap<String, Object>();
        overrides.put("roughness", .25f);
        overrides.put("lighting", UiMaterialLightingSpec.CURRENT);
        overrides.put("microtextureEnabled", true);
        var changed = original.with(overrides);
        overrides.clear();
        assertSame(UiSurfaceMaterialSpec.GRAPHITE, original.value());
        assertEquals(.25f, changed.value().roughness());
        assertEquals(original.value().detailScale(), changed.value().detailScale());
        assertEquals(UiMaterialRegistry.Inputs.NONE, original.requiredInputs());
        assertEquals(new UiMaterialRegistry.Inputs(UiMaterialLightingSpec.Source.CURRENT_TARGET, false, true),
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
        var registry = UiMaterialCatalog.registry();
        var key = key("solid/graphite", UiSurfaceMaterialSpec.class);
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of("roughness", 1.01f)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of("roughness", Float.NaN)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of("roughness", .4d)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of("unknown", 1f)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key,
                Map.of("mode", UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(id("solid/unknown"), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key("solid/graphite", UiHoneycombMaterialSpec.class), Map.of()));
        assertSame(registry.find(key), registry.instantiate(id("solid/graphite"), Map.of()).definition());
    }

    @Test void iceDependenciesAndUnsupportedLightingAreExplicit() {
        var registry = UiMaterialCatalog.registry();
        var ice = registry.instantiate(key("solid/ice", UiSurfaceMaterialSpec.class),
                Map.of("detailScale", 3.5f, "roughness", .4f, "bevelStrength", .2f));
        assertEquals(3.5f, ice.value().ice().density());
        assertEquals(.4f, ice.value().ice().frost());
        assertEquals(.2f, ice.value().ice().cracks());
        assertEquals(ice.value().texture(), ice.value().ice().texture());
        assertTrue(ice.requiredInputs().materialTexture());
        assertThrows(IllegalArgumentException.class, () -> ice.with(Map.of("detailScale", 7f)));
        assertThrows(IllegalArgumentException.class, () -> ice.with(Map.of("microtextureEnabled", false)));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key("solid/phosphor-led", UiSurfaceMaterialSpec.class),
                Map.of("lighting", UiMaterialLightingSpec.CURRENT)));
    }

    @Test void honeycombAndOpticsShareTheSameConstructionContract() {
        var registry = UiMaterialCatalog.registry();
        var honeycomb = registry.instantiate(key("honeycomb/hex-path", UiHoneycombMaterialSpec.class),
                Map.of("gloss", 1.2f, "cellRadiusPx", 25f));
        assertEquals(1.2f, honeycomb.value().gloss());
        assertEquals(25f, honeycomb.value().cellRadiusPx());
        assertEquals(UiHoneycombMaterialSpec.HEX_PATH.lineOpacity(), honeycomb.value().lineOpacity());
        var optics = registry.instantiate(key("glass/soft-lens", UiGlassOpticsSpec.class),
                Map.of("filmThicknessNm", 600f, "specular", false));
        assertEquals(600f, optics.value().filmThicknessNm());
        assertFalse(optics.value().specular());
        assertEquals(UiMaterialRegistry.Inputs.BACKDROP, optics.requiredInputs());
    }

    private record Custom(float intensity, boolean backdrop) implements UiMaterialSpec.Content {}

    @Test void customFactoryRunsOnlyAfterValidationAndInstancesRetainDefinition() {
        var registry = new UiMaterialRegistry();
        var owner = new Object();
        var count = new AtomicInteger();
        var key = key("custom", Custom.class);
        var definition = new UiMaterialRegistry.Definition<>(key, new Custom(.1f, false), List.of(
                UiMaterialRegistry.Parameter.writableFloating("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, Custom::intensity),
                UiMaterialRegistry.Parameter.writableValue("backdrop", Boolean.class, UiMaterialRegistry.Unit.VALUE, Custom::backdrop)),
                v -> v.backdrop() ? UiMaterialRegistry.Inputs.BACKDROP : UiMaterialRegistry.Inputs.NONE,
                (base, v) -> { count.incrementAndGet(); return new Custom(v.floating("intensity"), v.get("backdrop", Boolean.class)); });
        registry.register(owner, definition, id("custom-alias"));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of("intensity", .2f, "unknown", true)));
        assertEquals(0, count.get());
        var instance = registry.instantiate(key, Map.of("intensity", .6f));
        assertEquals(1, count.get());
        assertSame(definition, registry.find(id("custom-alias")));
        assertSame(definition, registry.instantiate(id("custom-alias"), Map.of()).definition());
        assertEquals(1, registry.unregisterOwner(owner));
        assertThrows(IllegalArgumentException.class, () -> registry.instantiate(key, Map.of()));
        var derived = instance.with(Map.of("backdrop", true));
        assertEquals(.6f, derived.value().intensity());
        assertFalse(instance.value().backdrop());
        assertEquals(UiMaterialRegistry.Inputs.BACKDROP, derived.requiredInputs());
        assertThrows(IllegalArgumentException.class, () -> UiMaterialComponent.material(UiShape.rect(0, 0, 10, 10),
                UiPaint.solid(-1), derived));
    }

    @Test void factoryMustPreserveRequestedValueAndValidateCandidate() {
        var parameter = UiMaterialRegistry.Parameter.writableFloating("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, Custom::intensity);
        var key = key("custom", Custom.class);
        var defaults = new Custom(.1f, false);
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialRegistry.Definition<>(key, defaults,
                List.of(parameter), v -> UiMaterialRegistry.Inputs.NONE));
        var ignored = new UiMaterialRegistry.Definition<>(key, defaults, List.of(parameter),
                v -> UiMaterialRegistry.Inputs.NONE, (base, v) -> base);
        assertThrows(IllegalArgumentException.class, () -> ignored.instantiate(Map.of("intensity", .7f)));
        var invalid = new UiMaterialRegistry.Definition<>(key, defaults, List.of(parameter),
                v -> UiMaterialRegistry.Inputs.NONE, (base, v) -> new Custom(Float.NaN, false));
        assertThrows(IllegalArgumentException.class, () -> invalid.instantiate(Map.of("intensity", .7f)));
        var unrelatedChange = new UiMaterialRegistry.Definition<>(key, defaults, List.of(parameter,
                UiMaterialRegistry.Parameter.writableValue("backdrop", Boolean.class, UiMaterialRegistry.Unit.VALUE, Custom::backdrop)),
                v -> UiMaterialRegistry.Inputs.NONE, (base, v) -> new Custom(v.floating("intensity"), true));
        assertThrows(IllegalArgumentException.class, () -> unrelatedChange.instantiate(Map.of("intensity", .7f)));
    }
}
