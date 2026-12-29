/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.modules.visuals.PostFX;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A2.4 persistence checks for the new PostFX fields and deliberate non-migration from the old Bloom module.
 */
final class PostFXConfigPersistenceTest {
    private PostFX module;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("PostFXConfigPersistenceTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        if (module != null) {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
            module = null;
        }
        FailureIsolation.clearSession();
        ClientRuntime.markActive("PostFXConfigPersistenceTest cleanup");
    }

    private static NumberValue<Float> number(PostFX module, String name) {
        @SuppressWarnings("unchecked")
        NumberValue<Float> value = (NumberValue<Float>) module.getConfigValue(name);
        assertNotNull(value, name);
        return value;
    }

    private static BooleanValue bool(PostFX module, String name) {
        assertTrue(module.getConfigValue(name) instanceof BooleanValue, name);
        return (BooleanValue) module.getConfigValue(name);
    }

    private static RGBColorValue color(PostFX module, String name) {
        assertTrue(module.getConfigValue(name) instanceof RGBColorValue, name);
        return (RGBColorValue) module.getConfigValue(name);
    }

    private static void assertFactoryBloomDefaults(PostFX module) {
        assertEquals(Boolean.FALSE, bool(module, "postFxBloomEnabled").get());
        assertEquals(0.78f, number(module, "postFxBloomThreshold").get());
        assertEquals(0.45f, number(module, "postFxBloomIntensity").get());
        assertEquals(2.0f, number(module, "postFxBloomRadius").get());
        assertEquals(0.5f, number(module, "postFxBloomSoftKnee").get());
        assertEquals("#FFFFFF", color(module, "postFxBloomTint").get());
    }

    private static JsonObject serializedModule(PostFX module) {
        // Mirrors ConfigSerializer.buildModuleWrite: every config value maps to its persisted key/value.
        Gson gson = new Gson();
        JsonObject saved = new JsonObject();
        for (ConfigValue<?> value : module.getConfigValues()) {
            saved.add(value.getName(), gson.toJsonTree(value.toJson()));
        }
        return saved;
    }

    @Test
    void missingNewFieldsUseFactoryDefaultsWithBloomDisabledAndOldNamesAreIgnored() {
        module = new PostFX();
        JsonObject oldShape = JsonParser.parseString("""
                {
                  "enabled": true,
                  "postFxPreset": "Soft",
                  "postFxSharpen": 0.2,
                  "bloomThreshold": 1.9,
                  "bloomIntensity": 2.0,
                  "bloomRadius": 5.0,
                  "bloomSoftKnee": 0.9,
                  "bloomTint": "#FF0000",
                  "settings": { "threshold": 1.9, "intensity": 2.0 }
                }
                """).getAsJsonObject();
        ConfigSerializer.applyJsonObject(ModuleConfigView.of(module), oldShape, Path.of("postfx-legacy-ignored.json"));
        assertFactoryBloomDefaults(module);
        assertEquals("Soft", module.getConfigValue("postFxPreset").get());
        assertEquals(0.2f, number(module, "postFxSharpen").get());
        assertEquals(Boolean.TRUE, module.getConfigValue("enabled").get());
        assertNull(module.getConfigValue("bloomThreshold"));
        assertNull(module.getConfigValue("bloomIntensity"));
        assertNull(module.getConfigValue("bloomRadius"));
        assertNull(module.getConfigValue("bloomSoftKnee"));
        assertNull(module.getConfigValue("bloomTint"));
    }

    @Test
    void newPostFxBloomFieldsSaveAndReloadIncludingZeroIntensityAndEnabledState() throws Exception {
        module = new PostFX();
        assertTrue(bool(module, "enabled").set(true).isApplied());
        assertTrue(bool(module, "postFxBloomEnabled").set(true).isApplied());
        assertTrue(number(module, "postFxBloomThreshold").set(1.25f).isApplied());
        assertTrue(number(module, "postFxBloomIntensity").set(0.0f).isApplied());
        assertTrue(number(module, "postFxBloomRadius").set(3.5f).isApplied());
        assertTrue(number(module, "postFxBloomSoftKnee").set(0.75f).isApplied());
        assertTrue(color(module, "postFxBloomTint").set("#336699").isApplied());

        JsonObject saved = serializedModule(module);
        assertEquals(Boolean.TRUE, saved.get("enabled").getAsBoolean());
        assertEquals(Boolean.TRUE, saved.get("postFxBloomEnabled").getAsBoolean());
        assertEquals(1.25f, saved.get("postFxBloomThreshold").getAsFloat());
        assertEquals(0.0f, saved.get("postFxBloomIntensity").getAsFloat());
        assertEquals(3.5f, saved.get("postFxBloomRadius").getAsFloat());
        assertEquals(0.75f, saved.get("postFxBloomSoftKnee").getAsFloat());
        assertEquals("#336699", saved.get("postFxBloomTint").getAsString());
        for (String legacy : new String[]{"bloomThreshold", "bloomIntensity", "bloomRadius",
                "bloomSoftKnee", "bloomTint"}) {
            assertFalse(saved.has(legacy), legacy);
        }

        PostFX reloaded = new PostFX();
        try {
            ConfigSerializer.applyJsonObject(ModuleConfigView.of(reloaded), saved, Path.of("postfx-reloaded.json"));
            assertEquals(Boolean.TRUE, bool(reloaded, "enabled").get());
            assertEquals(Boolean.TRUE, bool(reloaded, "postFxBloomEnabled").get());
            assertEquals(1.25f, number(reloaded, "postFxBloomThreshold").get());
            assertEquals(0.0f, number(reloaded, "postFxBloomIntensity").get());
            assertEquals(3.5f, number(reloaded, "postFxBloomRadius").get());
            assertEquals(0.75f, number(reloaded, "postFxBloomSoftKnee").get());
            assertEquals("#336699", color(reloaded, "postFxBloomTint").get());
            PostFX reloadedOnce = reloaded;
            ConfigSerializer.applyJsonObject(ModuleConfigView.of(reloadedOnce), saved, Path.of("postfx-reloaded-twice.json"));
            assertEquals(2, reloadedOnce.postProcessPasses().size());
            assertSame(reloadedOnce.postProcessPasses().get(0), reloadedOnce.postProcessPasses().get(0));
            assertSame(reloadedOnce.postProcessPasses().get(1), reloadedOnce);

            PostFX fresh = new PostFX();
            try {
                ConfigSerializer.applyJsonObject(ModuleConfigView.of(fresh), new JsonObject(), Path.of("postfx-empty.json"));
                assertFactoryBloomDefaults(fresh);
                assertFalse(bool(fresh, "enabled").get());
            } finally {
                fresh.toggleBind().detach();
                ErrorHandler.unregister(fresh);
            }
        } finally {
            reloaded.toggleBind().detach();
            ErrorHandler.unregister(reloaded);
        }
    }
}
