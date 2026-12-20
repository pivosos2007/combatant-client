/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModulePersistence;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.graph.PostProcessGraph;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A2.4: PostFX owns Bloom as an independent priority-4 pass; the standalone module is gone.
 * These checks cover configuration, toggles, ordering and localization, not GPU output.
 */
final class PostFXBloomTest {
    @ModuleInfo(id = "test_postfx_bloom_fixture", displayName = "Test PostFX Bloom Fixture",
            category = ModuleCategory.MISC)
    private static final class TestPostFX extends PostFX {
        boolean ready = true;

        @Override
        boolean clientReady() {
            return ready;
        }
    }

    private TestPostFX module;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("PostFXBloomTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        if (module != null) {
            setEnabled(module, false);
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
            module = null;
        }
        FailureIsolation.clearSession();
        ClientRuntime.markActive("PostFXBloomTest cleanup");
    }

    private static void setEnabled(PostFX module, boolean enabled) {
        BooleanValue value = (BooleanValue) module.getConfigValue("enabled");
        assertNotNull(value);
        assertFalse(value.set(enabled).isRejected());
        ModulePersistence.applyConfiguredEnabledState(module);
    }

    private static String resource(String path) throws Exception {
        try (InputStream stream = Objects.requireNonNull(PostFXBloomTest.class.getResourceAsStream(path))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, SettingDef> defs(PostFX module) {
        return module.getSettingDefs().stream().collect(Collectors.toMap(SettingDef::id, Function.identity()));
    }

    @Test
    void standaloneBloomModuleIsNotDiscoveredAndLocalizationMovedToPostFx() throws Exception {
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.MODULE).contains(PostFX.class.getName()));
        assertFalse(CombatantIndex.classNames(CombatantIndex.Kind.MODULE)
                .contains("combatant.client.features.module.modules.visuals.Bloom"));
        assertFalse(CombatantIndex.classNames(CombatantIndex.Kind.POST_PROCESS)
                .contains("combatant.client.features.module.modules.visuals.Bloom"));
        assertFalse(CombatantIndex.classNames(CombatantIndex.Kind.POST_PROCESS).contains(PostFX.class.getName()));
        assertFalse(CombatantIndex.classNames(CombatantIndex.Kind.POST_PROCESS)
                .stream().anyMatch(name -> name.contains("BloomPass")));
        List<String> keys = List.of("setting.postfx.bloom_enabled", "setting.postfx.bloom_threshold",
                "setting.postfx.bloom_intensity", "setting.postfx.bloom_radius",
                "setting.postfx.bloom_soft_knee", "setting.postfx.bloom_tint");
        for (String localization : List.of("en_us", "ru_ru")) {
            JsonObject json = JsonParser.parseString(resource("/assets/combatant/lang/" + localization + ".json"))
                    .getAsJsonObject();
            assertFalse(json.has("module.bloom.description"), localization + " still exposes the removed Bloom module");
            for (String key : keys) {
                assertTrue(json.has(key), localization + ": missing " + key);
                String value = json.get(key).getAsString();
                assertFalse(value.isBlank(), localization + ": blank " + key);
                assertNotEquals(key, value, localization + ": untranslated " + key);
            }
        }
    }

    @Test
    void postFxDeclaresLegacyBloomTypesRangesDefaultsAndNoMigrationAliases() {
        module = new TestPostFX();
        Map<String, SettingDef> defs = defs(module);
        assertEquals(SettingDef.Kind.BOOLEAN, defs.get("bloom_enabled").kind());
        BooleanValue enabled = (BooleanValue) defs.get("bloom_enabled").value();
        assertEquals("postFxBloomEnabled", enabled.getName());
        assertFalse(enabled.get());

        assertNumber(defs, "bloom_threshold", "postFxBloomThreshold", 0.78f, 0.1f, 2.0f);
        assertNumber(defs, "bloom_intensity", "postFxBloomIntensity", 0.45f, 0.0f, 2.5f);
        assertNumber(defs, "bloom_radius", "postFxBloomRadius", 2.0f, 0.5f, 6.0f);
        assertNumber(defs, "bloom_soft_knee", "postFxBloomSoftKnee", 0.5f, 0.0f, 1.0f);

        assertEquals(SettingDef.Kind.COLOR_NO_ALPHA, defs.get("bloom_tint").kind());
        RGBColorValue tint = (RGBColorValue) defs.get("bloom_tint").value();
        assertEquals("postFxBloomTint", tint.getName());
        assertEquals("#FFFFFF", tint.get());
        assertEquals(0xFFFFFFFF, tint.getArgb());

        assertTrue(module.getConfigValue("postFxTint") instanceof NumberValue<?>);
        for (String legacy : List.of("bloomThreshold", "bloomIntensity", "bloomRadius",
                "bloomSoftKnee", "bloomTint")) {
            assertNull(module.getConfigValue(legacy), legacy + " must not be an alias");
            assertTrue(module.getLegacyValueNames(legacy).isEmpty(), legacy + " must have no alias");
        }
        assertTrue(module.getLegacyValueNames("postFxBloomThreshold").isEmpty());
        assertFalse(LegacyConfigMigration.class.isAssignableFrom(module.getClass()));
    }

    private static void assertNumber(Map<String, SettingDef> defs, String id, String configName,
                                     float defaultValue, float min, float max) {
        assertEquals(SettingDef.Kind.NUMBER, defs.get(id).kind());
        @SuppressWarnings("unchecked")
        NumberValue<Float> value = (NumberValue<Float>) defs.get(id).value();
        assertEquals(configName, value.getName());
        assertEquals(defaultValue, value.get());
        assertEquals(min, value.getMin());
        assertEquals(max, value.getMax());
    }

    @Test
    void bloomPassKeepsPriorityFourOrderIndependentToggleAndZeroIntensity() throws Exception {
        module = new TestPostFX();
        List<PostProcessPass> passes = module.postProcessPasses();
        assertEquals(2, passes.size());
        PostProcessPass bloom = passes.get(0);
        assertNotSame(bloom, module);
        assertSame(module, passes.get(1));
        assertSame(bloom, module.postProcessPasses().get(0));
        assertSame(module, module.postProcessPasses().get(1));
        assertEquals(4, bloom.getPriority());
        assertEquals(5, module.getPriority());
        assertEquals(PostProcessPass.Phase.POST_HAND, bloom.getPhase());
        assertEquals(PostProcessPass.Phase.POST_HAND, module.getPhase());

        try (var graph = new PostProcessGraph()) {
            assertTrue(graph.add(module));
            assertTrue(graph.add(bloom));
            Field passesField = PostProcessGraph.class.getDeclaredField("passes");
            passesField.setAccessible(true);
            List<?> ordered = new ArrayList<>((List<?>) passesField.get(graph));
            assertEquals(List.of(bloom, module), ordered);
        }

        assertFalse(module.isActive());
        assertFalse(bloom.isActive());

        setEnabled(module, true);
        assertTrue(module.isActive());
        assertFalse(bloom.isActive());

        BooleanValue bloomEnabled = (BooleanValue) module.getConfigValue("postFxBloomEnabled");
        assertTrue(bloomEnabled.set(true).isApplied());
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());

        setEnabled(module, false);
        assertFalse(module.isActive());
        assertTrue(bloom.isActive(), "Bloom switch remains an independent glow-only pass");

        setEnabled(module, true);
        @SuppressWarnings("unchecked")
        NumberValue<Float> intensity = (NumberValue<Float>) module.getConfigValue("postFxBloomIntensity");
        assertTrue(intensity.set(0.0f).isApplied());
        assertFalse(bloom.isActive());
        assertTrue(module.isActive());
        assertTrue(intensity.set(0.5f).isApplied());
        assertTrue(bloom.isActive());
        assertTrue(bloomEnabled.set(false).isApplied());
        assertFalse(bloom.isActive());
        assertTrue(module.isActive());

        assertTrue(bloomEnabled.set(true).isApplied());
        module.ready = false;
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());
    }
}
