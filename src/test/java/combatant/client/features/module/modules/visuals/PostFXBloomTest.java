/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.ConfigObject;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.ModuleConfigView;
import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModulePersistence;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.graph.PostProcessGraph;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A2.0: PostFX owns the priority-4 Bloom pass and its owner switch gates both passes.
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

    private static PostProcessExecutionContext untouchableExecution() {
        GpuTextureView untouchable = (GpuTextureView) java.lang.reflect.Proxy.newProxyInstance(
                GpuTextureView.class.getClassLoader(), new Class<?>[]{GpuTextureView.class},
                (proxy, method, args) -> {
                    throw new AssertionError("GPU view touched before owner admission: " + method.getName());
                });
        var context = new PostProcessContext(PostProcessPass.Phase.POST_HAND, 0f, null, null, null, null,
                null, 64, 64, null);
        return new PostProcessExecutionContext(context, null, untouchable, untouchable, null, null);
    }

    @Test
    void bloomPassKeepsPriorityFourOrderOwnerAdmissionAndZeroIntensity() throws Exception {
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

        // Matrix PostFX × Bloom: OFF/OFF, OFF/ON, ON/OFF, ON/ON.
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());

        BooleanValue bloomEnabled = (BooleanValue) module.getConfigValue("postFxBloomEnabled");
        NumberValue<Float> intensity = (NumberValue<Float>) module.getConfigValue("postFxBloomIntensity");
        RGBColorValue tint = (RGBColorValue) module.getConfigValue("postFxBloomTint");
        @SuppressWarnings("unchecked")
        ConfigValue<String> preset = (ConfigValue<String>) module.getConfigValue("postFxPreset");

        // Changing the Bloom flag under a disabled owner keeps both passes inactive.
        assertTrue(bloomEnabled.set(true).isApplied());
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());

        setEnabled(module, true);
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());

        assertTrue(bloomEnabled.set(false).isApplied());
        assertTrue(module.isActive());
        assertFalse(bloom.isActive());

        assertTrue(bloomEnabled.set(true).isApplied());
        assertTrue(intensity.set(1.25f).isApplied());
        assertTrue(tint.set("#336699").isApplied());
        assertTrue(preset.set("Cinema").isApplied());
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());

        // Disabling the owner gates Bloom and retains all saved settings.
        setEnabled(module, false);
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());
        assertFalse(bloom.render(untouchableExecution()),
                "render must refuse before touching GPU views when the owner is off");
        assertTrue(bloomEnabled.get());
        assertEquals(1.25f, intensity.get());
        assertEquals("#336699", tint.get());
        assertEquals("Cinema", preset.get());

        assertTrue(bloomEnabled.set(false).isApplied());
        assertFalse(bloom.isActive());
        assertTrue(bloomEnabled.set(true).isApplied());
        assertFalse(bloom.isActive());

        setEnabled(module, true);
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());
        assertEquals(1.25f, intensity.get());
        assertEquals("#336699", tint.get());
        assertEquals("Cinema", preset.get());

        assertTrue(intensity.set(0.0f).isApplied());
        assertFalse(bloom.isActive());
        assertTrue(module.isActive());
        assertTrue(intensity.set(0.5f).isApplied());
        assertTrue(bloom.isActive());

        module.ready = false;
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());
        module.ready = true;
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());

        ErrorHandler.report(module, FailureRegistry.Scope.MODULE, "PostFXBloomTest",
                "PostFX", "render", new IllegalStateException("blocked"), FailureBoundary.ISOLATE);
        assertTrue(ErrorHandler.blocked(module));
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());
    }

    @Test
    void profileReadWithPostFxOffAndBloomOnKeepsFlagWhileBothPassesStayInactive() throws Exception {
        module = new TestPostFX();
        JsonObject profile = JsonParser.parseString("""
                {
                  "enabled": false,
                  "postFxPreset": "Cinema",
                  "postFxBloomEnabled": true,
                  "postFxBloomIntensity": 1.1,
                  "postFxBloomTint": "#112233"
                }
                """).getAsJsonObject();
        Method apply = ConfigSerializer.class.getDeclaredMethod("applyJsonObject",
                ConfigObject.class, JsonObject.class, Path.class);
        apply.setAccessible(true);
        apply.invoke(null, ModuleConfigView.of(module), profile, Path.of("postfx-profile-off-bloom-on.json"));
        ModulePersistence.applyConfiguredEnabledState(module);

        PostProcessPass bloom = module.postProcessPasses().get(0);
        assertEquals(Boolean.FALSE, ((BooleanValue) module.getConfigValue("enabled")).get());
        assertEquals(Boolean.TRUE, ((BooleanValue) module.getConfigValue("postFxBloomEnabled")).get());
        assertEquals(1.1f, ((NumberValue<Float>) module.getConfigValue("postFxBloomIntensity")).get());
        assertEquals("#112233", ((RGBColorValue) module.getConfigValue("postFxBloomTint")).get());
        assertEquals("Cinema", module.getConfigValue("postFxPreset").get());
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());

        setEnabled(module, true);
        assertTrue(module.isActive());
        assertTrue(bloom.isActive());
        assertEquals("Cinema", module.getConfigValue("postFxPreset").get());

        apply.invoke(null, ModuleConfigView.of(module), profile, Path.of("postfx-profile-off-bloom-on-again.json"));
        ModulePersistence.applyConfiguredEnabledState(module);
        assertFalse(module.isActive());
        assertFalse(bloom.isActive());
        assertEquals(Boolean.TRUE, ((BooleanValue) module.getConfigValue("postFxBloomEnabled")).get());
        assertEquals(1.1f, ((NumberValue<Float>) module.getConfigValue("postFxBloomIntensity")).get());
        assertEquals("#112233", ((RGBColorValue) module.getConfigValue("postFxBloomTint")).get());
    }
}
