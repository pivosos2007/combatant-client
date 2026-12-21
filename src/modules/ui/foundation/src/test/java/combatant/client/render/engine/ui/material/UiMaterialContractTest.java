/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialContractTest {
    private record Custom(float intensity) implements UiMaterialSpec.Content {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("test", path);
    }

    private static UiMaterialContract.Definition<Custom> definition(String path, float intensity) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(id(path), Custom.class),
                new Custom(intensity), List.of(UiMaterialContract.Parameter.floating("intensity",
                        UiMaterialContract.Unit.FRACTION, 0f, 1f, Custom::intensity)),
                material -> UiMaterialContract.Inputs.NONE);
    }

    @Test
    void independentlyOwnedDefinitionsDoNotShareMutableState() {
        var first = definition("material", .5f);
        var second = definition("material", .2f);
        assertEquals(first.key(), second.key());
        var firstInstance = first.instantiate(java.util.Map.of());
        var secondInstance = second.instantiate(java.util.Map.of());
        assertSame(first, firstInstance.definition());
        assertSame(second, secondInstance.definition());
        assertEquals(.5f, firstInstance.value().intensity());
        assertEquals(.2f, secondInstance.value().intensity());
        assertThrows(UnsupportedOperationException.class, () -> first.parameters().clear());
    }

    @Test
    void admissionChecksExactDefinitionRatherThanDiagnosticKey() {
        var first = definition("material", .5f);
        var second = definition("material", .5f);
        var current = new AtomicReference<>(first);
        var admission = new UiMaterialContract.Admission<>(first, current::get, inputs -> true);
        assertSame(first, admission.requireCurrent());
        var instance = admission.instantiate(Map.of());
        assertSame(first, instance.definition());
        assertEquals(first.key(), second.key());
        assertThrows(IllegalArgumentException.class,
                () -> admission.requireInstance(second.instantiate(Map.of())));
        current.set(second);
        assertThrows(IllegalArgumentException.class, admission::requireCurrent);
        assertThrows(IllegalArgumentException.class, () -> admission.instantiate(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> admission.requireInstance(instance));
        current.set(null);
        assertThrows(IllegalArgumentException.class, admission::requireCurrent);
    }

    @Test
    void admissionChecksActualInputsAndRechecksAfterPolicyCallback() {
        var glass = UiGlassMaterials.LIQUID;
        var current = new AtomicReference<>(glass);
        var allowed = new AtomicBoolean(false);
        var admission = new UiMaterialContract.Admission<>(glass, current::get,
                inputs -> allowed.get() && inputs.explicitBackdrop());
        assertThrows(IllegalArgumentException.class, () -> admission.instantiate(Map.of()));
        allowed.set(true);
        var instance = admission.instantiate(Map.of());
        assertTrue(instance.requiredInputs().explicitBackdrop());
        admission.requireInstance(instance);
        allowed.set(false);
        assertThrows(IllegalArgumentException.class, () -> admission.requireInstance(instance));
        var revoking = new UiMaterialContract.Admission<>(glass, current::get, inputs -> {
            current.set(null);
            return true;
        });
        assertThrows(IllegalArgumentException.class, () -> revoking.instantiate(Map.of()));
    }

    @Test
    void admissionRejectsRevocationDuringFactoryBeforeInputPolicy() {
        var current = new AtomicReference<UiMaterialContract.Definition<Custom>>();
        var definition = new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(id("material"), Custom.class),
                new Custom(.5f), List.of(UiMaterialContract.Parameter.writableFloating("intensity",
                        UiMaterialContract.Unit.FRACTION, 0f, 1f, Custom::intensity)),
                value -> UiMaterialContract.Inputs.NONE, (base, values) -> {
                    current.set(null);
                    return new Custom(values.floating("intensity"));
                });
        current.set(definition);
        var admission = new UiMaterialContract.Admission<>(definition, current::get, inputs -> {
            fail("Revoked definition must not reach input policy");
            return true;
        });
        assertThrows(IllegalArgumentException.class, () -> admission.instantiate(Map.of("intensity", .2f)));
    }

    @Test
    void admissionUsesResolvedFamilyValueInputs() {
        var graphite = UiSurfaceMaterials.GRAPHITE;
        var admission = new UiMaterialContract.Admission<>(graphite, () -> graphite,
                inputs -> inputs.equals(UiMaterialContract.Inputs.NONE));
        assertEquals(.25f, admission.instantiate(Map.of("roughness", .25f)).value().roughness());
        assertThrows(IllegalArgumentException.class,
                () -> admission.instantiate(Map.of("lighting", UiMaterialLightingSpec.CURRENT)));
    }

    @Test
    void rejectsInvalidSchemaDefaultsAndDuplicateParameters() {
        assertThrows(IllegalArgumentException.class, () -> definition("bad", Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> definition("bad", 1.01f));
        var parameter = UiMaterialContract.Parameter.floating("intensity",
                UiMaterialContract.Unit.FRACTION, 0f, 1f, Custom::intensity);
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialContract.Definition<>(
                new UiMaterialContract.Key<>(id("bad"), Custom.class), new Custom(.5f),
                List.of(parameter, parameter), material -> UiMaterialContract.Inputs.NONE));
    }

    @Test
    void builtinAliasesAndUnknownFallbacksPreserveExistingCatalogSemantics() {
        assertSame(UiSurfaceMaterialSpec.ICE, UiMaterialCatalog.solid("light_ice"));
        assertSame(UiSurfaceMaterialSpec.SATIN_TITANIUM, UiMaterialCatalog.solid("satin-metal"));
        assertSame(UiMaterialCatalog.glass("smoked_glass"), UiMaterialCatalog.glass("reactive-smoked"));
        assertSame(UiHoneycombMaterialSpec.EMISSIVE, UiMaterialCatalog.honeycomb("bright"));
        assertNull(UiMaterialCatalog.solid("unknown"));
        assertSame(UiGlassOpticsSpec.LIQUID, UiMaterialCatalog.glass("unknown"));
        assertSame(UiHoneycombMaterialSpec.HEX_PATH, UiMaterialCatalog.honeycomb(null));
        assertSame(UiSurfaceMaterials.ICE, UiSurfaceMaterials.find("light_ice"));
        assertSame(UiGlassMaterials.REACTIVE_SMOKED, UiGlassMaterials.find("combatant:material/glass/smoked-glass"));
        assertSame(UiHoneycombMaterials.EMISSIVE, UiHoneycombMaterials.find("bright"));
    }

    @Test
    void materialInputsFollowActualLightingAndTextureCapabilities() {
        var def = UiSurfaceMaterials.GRAPHITE;
        assertEquals(UiMaterialContract.Inputs.NONE, def.requiredInputs(def.defaults()));
        var lit = def.defaults().withLighting(UiMaterialLightingSpec.CURRENT).withMicrotexture(true);
        assertEquals(new UiMaterialContract.Inputs(UiMaterialLightingSpec.Source.CURRENT_TARGET, false, true),
                def.requiredInputs(lit));
        var optics = UiGlassMaterials.LIQUID;
        assertTrue(optics.requiredInputs(optics.defaults()).explicitBackdrop());
    }

    @Test
    void familyDefinitionsResolveOnlyTheirOwnNames() {
        assertNull(UiSurfaceMaterials.find("combatant:material/glass/liquid"));
        assertNull(UiGlassMaterials.find("combatant:material/solid/ice"));
        assertNull(UiSurfaceMaterials.find("test:material/solid/ice"));
        assertSame(UiSurfaceMaterials.ICE, UiSurfaceMaterials.find("combatant:material/solid/light-ice"));
        assertSame(UiSurfaceMaterialSpec.ICE, UiMaterialCatalog.solid("ice"));
    }

    @Test
    void oneMaterialValueCanLowerIntoDifferentTargetsWithoutFamilySwitch() {
        Object owner = new Object();
        var geometry = new UiMaterialLoweringTarget<List<String>, Integer, String, UiMaterialSpec.Content>();
        var glyphs = new UiMaterialLoweringTarget<List<String>, String, String, UiMaterialSpec.Content>();
        var value = new Custom(.5f);
        var log = new ArrayList<String>();
        assertThrows(IllegalArgumentException.class, () -> geometry.lower(log, 4, "bg", value));
        geometry.register(owner, Custom.class, (out, count, paint, mat) -> out.add(count + ":" + paint + ":" + mat.intensity()));
        glyphs.register(owner, Custom.class, (out, text, paint, mat) -> out.add(text + ":" + paint + ":" + mat.intensity()));
        geometry.lower(log, 4, "bg", value);
        glyphs.lower(log, "text", "fg", value);
        assertEquals(List.of("4:bg:0.5", "text:fg:0.5"), log);
        assertThrows(IllegalArgumentException.class, () -> geometry.register(new Object(), Custom.class, (a, b, c, d) -> {}));
        assertEquals(1, geometry.unregisterOwner(owner));
        assertFalse(geometry.supports(Custom.class));
        assertTrue(glyphs.supports(Custom.class));
    }
}
