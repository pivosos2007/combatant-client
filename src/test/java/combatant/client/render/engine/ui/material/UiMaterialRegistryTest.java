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

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialRegistryTest {
    private record Custom(float intensity) implements UiMaterialSpec.Content {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("test", path);
    }

    private static UiMaterialRegistry.Definition<Custom> definition(String path, float intensity) {
        return new UiMaterialRegistry.Definition<>(new UiMaterialRegistry.Key<>(id(path), Custom.class),
                new Custom(intensity), List.of(UiMaterialRegistry.Parameter.floating("intensity",
                        UiMaterialRegistry.Unit.FRACTION, 0f, 1f, Custom::intensity)),
                material -> UiMaterialRegistry.Inputs.NONE);
    }

    @Test
    void aliasesAreAtomicAndTypedAndOwnerRemovalPreservesOldSnapshot() {
        var registry = new UiMaterialRegistry();
        Object owner = new Object();
        Object other = new Object();
        var def = definition("material", .5f);
        registry.register(owner, def, id("alias"));
        assertSame(def, registry.find(def.key()));
        assertSame(def, registry.find(id("alias"), Custom.class));
        assertNull(registry.find(id("alias"), UiSurfaceMaterialSpec.class));
        var previous = registry.definitions();
        assertThrows(IllegalArgumentException.class,
                () -> registry.register(other, definition("new", .1f), id("alias"), id("unpublished")));
        assertNull(registry.find(id("new"), Custom.class));
        assertNull(registry.find(id("unpublished"), Custom.class));
        assertEquals(0, registry.unregisterOwner(other));
        registry.register(other, definition("other", .1f));
        assertEquals(1, registry.unregisterOwner(owner));
        assertNull(registry.find(def.key()));
        assertNull(registry.find(id("alias"), Custom.class));
        assertEquals(List.of(def), previous);
        assertEquals(1, registry.definitions().size());
    }

    @Test
    void ownerIdentityIsNotValueEquality() {
        var registry = new UiMaterialRegistry();
        Object a = new String("owner");
        Object b = new String("owner");
        registry.register(a, definition("a", .2f));
        registry.register(b, definition("b", .3f));
        assertEquals(1, registry.unregisterOwner(a));
        assertNotNull(registry.find(id("b"), Custom.class));
    }

    @Test
    void rejectsInvalidSchemaDefaultsAndDuplicateParameters() {
        assertThrows(IllegalArgumentException.class, () -> definition("bad", Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> definition("bad", 1.01f));
        var parameter = UiMaterialRegistry.Parameter.floating("intensity",
                UiMaterialRegistry.Unit.FRACTION, 0f, 1f, Custom::intensity);
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialRegistry.Definition<>(
                new UiMaterialRegistry.Key<>(id("bad"), Custom.class), new Custom(.5f),
                List.of(parameter, parameter), material -> UiMaterialRegistry.Inputs.NONE));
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
        assertEquals(14, UiMaterialCatalog.registry().definitions().size());
    }

    @Test
    void materialInputsFollowActualLightingAndTextureCapabilities() {
        var registry = UiMaterialCatalog.registry();
        var def = registry.find(Identifier.fromNamespaceAndPath("combatant", "material/solid/graphite"),
                UiSurfaceMaterialSpec.class);
        assertEquals(UiMaterialRegistry.Inputs.NONE, def.requiredInputs(def.defaults()));
        var lit = def.defaults().withLighting(UiMaterialLightingSpec.CURRENT).withMicrotexture(true);
        assertEquals(new UiMaterialRegistry.Inputs(UiMaterialLightingSpec.Source.CURRENT_TARGET, false, true),
                def.requiredInputs(lit));
        var optics = registry.find(Identifier.fromNamespaceAndPath("combatant", "material/glass/liquid"),
                UiGlassOpticsSpec.class);
        assertTrue(optics.requiredInputs(optics.defaults()).explicitBackdrop());
    }

    @Test
    void externalTypedPresetIsResolvedThroughTheRealCatalog() {
        Object owner = new Object();
        var registry = UiMaterialCatalog.registry();
        var custom = UiSurfaceMaterialSpec.CERAMIC.withAccent(0xff001122);
        var key = new UiMaterialRegistry.Key<>(id("custom-surface"), UiSurfaceMaterialSpec.class);
        registry.register(owner, new UiMaterialRegistry.Definition<>(key, custom, List.of(),
                material -> UiMaterialRegistry.Inputs.NONE));
        try {
            assertSame(custom, UiMaterialCatalog.solid(key.id().toString()));
        } finally {
            registry.unregisterOwner(owner);
        }
        assertNull(UiMaterialCatalog.solid(key.id().toString()));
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
