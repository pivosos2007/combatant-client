/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiMaterialRegistry;
import combatant.client.render.engine.ui.material.UiMaterialResources;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialResourcesTest {
    private static final Identifier FILE = Identifier.parse("test:ui/materials/coat.json");
    private static final Identifier ID = Identifier.parse("test:material/shader/coat");
    private static final Identifier ALIAS = Identifier.parse("test:material/shader/alias");
    private static final Identifier SHADER = Identifier.parse("combatant:shaders/ui/materials/custom/tint_band.glsl");
    private static final String VALID = """
            {"version":1,"shader":"combatant:shaders/ui/materials/custom/tint_band.glsl",
             "aliases":["test:material/shader/alias"],"parameters":[
               {"name":"intensity","type":"float","unit":"FRACTION","min":0,"max":1,"default":0.25},
               {"name":"tint","type":"argb","default":"#FF99BBFF"},
               {"name":"enabled","type":"bool","default":true}]}
            """;

    private static ResourceManager resources(Map<Identifier, String> definitions) {
        return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "listResources" -> {
                        var result = new HashMap<Identifier, Resource>();
                        definitions.forEach((id, json) -> result.put(id, new Resource(null,
                                () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
                        yield result;
                    }
                    case "getResource" -> {
                        Identifier id = (Identifier) args[0];
                        var path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
                        yield Files.isRegularFile(path) ? Optional.of(new Resource(null,
                                () -> Files.newInputStream(path))) : Optional.empty();
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private static void reload(UiMaterialRegistry registry, Map<Identifier, String> definitions) {
        var manager = resources(definitions);
        UiMaterialResources.reload(manager, registry, candidate -> UiShaderMaterialReload.validateSources(manager, candidate));
    }

    private static UiShaderMaterialSpec value(UiMaterialRegistry registry) {
        return registry.instantiate(new UiMaterialRegistry.Key<>(ID, UiShaderMaterialSpec.class), Map.of()).value();
    }

    @Test void actualPackDefinitionUsesExistingSchemaAndShaderPipelineIdentity() throws Exception {
        var registry = new UiMaterialRegistry();
        var file = Identifier.parse("combatant:ui/materials/tint-band-soft.json");
        var json = Files.readString(Path.of("src/main/resources/assets/combatant/ui/materials/tint-band-soft.json"));
        reload(registry, Map.of(file, json));
        var id = Identifier.parse("combatant:material/shader/tint-band-soft");
        var instance = registry.instantiate(new UiMaterialRegistry.Key<>(id, UiShaderMaterialSpec.class), Map.of());
        assertEquals(.25f, Float.intBitsToFloat(instance.value().word(0)));
        var changed = instance.with(Map.of("intensity", .8f));
        assertEquals(.8f, Float.intBitsToFloat(changed.value().word(0)));
        assertEquals(instance.value().fragmentVariant(2, false), changed.value().fragmentVariant(2, false));
        assertTrue(changed.value().isCurrentDefinition());
    }

    @Test void discoveryIsAtomicAndRemovedDefinitionsRejectOldDerivedValues() {
        var registry = new UiMaterialRegistry();
        reload(registry, Map.of(FILE, VALID));
        var instance = registry.instantiate(new UiMaterialRegistry.Key<>(ID, UiShaderMaterialSpec.class), Map.of());
        var old = instance.with(Map.of("intensity", .5f)).value();
        assertSame(registry.find(ID), registry.find(ALIAS));
        assertTrue(old.isCurrentDefinition());
        reload(registry, Map.of(FILE, VALID.replace("0.25", "0.75")));
        assertFalse(old.isCurrentDefinition());
        assertNotNull(UiMaterialEncoder.rejection(UiShape.roundedRect(0, 0, 20, 20, 2), UiPaint.solid(-1), old));
        assertEquals(.75f, Float.intBitsToFloat(value(registry).word(0)));
        var current = value(registry);
        reload(registry, Map.of());
        assertNull(registry.find(ID));
        assertNull(registry.find(ALIAS));
        assertFalse(current.isCurrentDefinition());
    }

    @Test void invalidAbiKeepsOldSnapshotAndUnrelatedOwner() {
        var registry = new UiMaterialRegistry();
        var otherId = Identifier.parse("test:material/shader/other");
        var other = UiShaderMaterialSpec.definition(otherId, SHADER, List.of(
                new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0, 1, .2f),
                new UiShaderMaterialSpec.Color("tint", -1), new UiShaderMaterialSpec.Toggle("enabled", true)));
        registry.register(new Object(), other);
        reload(registry, Map.of(FILE, VALID));
        var old = registry.definitions();
        var oldValue = value(registry);
        assertThrows(IllegalStateException.class, () -> reload(registry,
                Map.of(FILE, VALID.replace("intensity", "different"))));
        assertSame(old, registry.definitions());
        assertSame(other, registry.find(otherId));
        assertTrue(oldValue.isCurrentDefinition());
        reload(registry, Map.of());
        assertSame(other, registry.find(otherId));
    }

    @Test void malformedDescriptorsFailBeforePublishing() {
        var registry = new UiMaterialRegistry();
        reload(registry, Map.of(FILE, VALID));
        var old = registry.definitions();
        for (String invalid : List.of(VALID.replace("\"version\":1", "\"version\":1,\"version\":1"),
                VALID.replace("0.25", "\"0.25\""), VALID.replace("0.25", "1e1000"),
                VALID.replace("0.25", "2"), VALID.replace("#FF99BBFF", "#99BBFF"),
                VALID.replace("true", "\"true\""), VALID.replace("\"float\"", "\"texture\""),
                VALID.replace("\"version\":1", "\"version\":1,\"typo\":false"), VALID + " true")) {
            assertThrows(IllegalArgumentException.class, () -> reload(registry, Map.of(FILE, invalid)), invalid);
            assertSame(old, registry.definitions());
        }
    }

    @Test void aliasConflictAndReentrantValidationDoNotChangeRegistry() {
        var registry = new UiMaterialRegistry();
        reload(registry, Map.of(FILE, VALID));
        var old = registry.definitions();
        var otherFile = Identifier.parse("test:ui/materials/second.json");
        assertThrows(IllegalArgumentException.class, () -> reload(registry, Map.of(FILE, VALID, otherFile, VALID)));
        assertSame(old, registry.definitions());
        var manager = resources(Map.of(FILE, VALID));
        assertThrows(IllegalStateException.class, () -> UiMaterialResources.reload(manager, registry, candidate -> {
            assertSame(old, registry.definitions());
            assertThrows(UnsupportedOperationException.class, candidate::clear);
            registry.unregisterOwner(new Object());
        }));
        assertSame(old, registry.definitions());
    }

    @Test void textureDefaultsAreDetachedRequestsValidatedByExistingShaderAbi() {
        var registry = new UiMaterialRegistry();
        String json = """
                {"version":1,"shader":"combatant:shaders/ui/materials/custom/texture_tint.glsl",
                 "parameters":[{"name":"intensity","type":"float","min":0,"max":1,"default":0.5},
                 {"name":"pattern","type":"texture","default":{
                     "assetType":"document-pattern","asset":"pattern-1","intrinsicWidth":32,
                     "providerRevisionHint":9007199254740993,"animated":true}}]}
                """;
        reload(registry, Map.of(FILE, json));
        var material = value(registry);
        assertEquals(1, material.wordCount());
        assertEquals(1, material.sampledInputCount());
        assertFalse(material.texturesBound());
        assertFalse(material.textures().getFirst().isBound());
        assertEquals("pattern-1", material.textures().getFirst().request().get("asset"));
        assertEquals(9007199254740993L, material.textures().getFirst().request().get("providerRevisionHint"));
        assertTrue(registry.instantiate(ID, Map.of()).requiredInputs().materialTexture());
        var old = registry.definitions();
        for (String invalid : List.of(json.replace("\"asset\":\"pattern-1\"", "\"asset\":\"\""),
                json.replace("\"animated\":true", "\"animated\":{}"),
                json.replace("\"intrinsicWidth\":32", "\"intrinsicWidth\":-1"),
                json.replace("\"providerRevisionHint\":9007199254740993", "\"providerRevisionHint\":1e1000"),
                json.replace("9007199254740993", "9223372036854775808"),
                json.replace("\"animated\":true", "\"animated\":null"))) {
            assertThrows(IllegalArgumentException.class, () -> reload(registry, Map.of(FILE, invalid)), invalid);
            assertSame(old, registry.definitions());
        }
        // Changing texture defaults keeps ABI but invalidates the previously published definition.
        reload(registry, Map.of(FILE, json.replace("pattern-1", "pattern-2")));
        assertFalse(material.isCurrentDefinition());
        assertEquals(material.fragmentVariant(2, false), value(registry).fragmentVariant(2, false));
        assertEquals("pattern-2", value(registry).textures().getFirst().request().get("asset"));
    }

    @Test void sceneMetadataUsesExistingCaptureContract() {
        var registry = new UiMaterialRegistry();
        String json = """
                {"version":1,"shader":"combatant:shaders/ui/materials/custom/scene_tint.glsl",
                 "parameters":[{"name":"intensity","type":"float","min":0,"max":1,"default":0.5}],
                 "scene":{"name":"backdrop","source":"CURRENT_TARGET"}}
                """;
        reload(registry, Map.of(FILE, json));
        assertEquals(UiMaterialLightingSpec.Source.CURRENT_TARGET, value(registry).sceneSource());
        var instance = registry.instantiate(ID, Map.of());
        assertEquals(UiMaterialLightingSpec.Source.CURRENT_TARGET, instance.requiredInputs().lighting());
        assertThrows(IllegalArgumentException.class, () -> instance.with(Map.of("backdrop", UiMaterialLightingSpec.Source.CAPTURED_SCENE)));
    }
}
