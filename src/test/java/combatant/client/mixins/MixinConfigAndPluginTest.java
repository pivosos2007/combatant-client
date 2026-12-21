/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class MixinConfigAndPluginTest {

    private record MixinConfigEntries(String pkg, List<String> common, List<String> client, List<String> server) {
        List<String> allFullNames() {
            List<String> out = new ArrayList<>();
            for (String s : common) out.add(pkg + "." + s);
            for (String s : client) out.add(pkg + "." + s);
            for (String s : server) out.add(pkg + "." + s);
            return out;
        }
    }

    private static MixinConfigEntries readConfig(Path path) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        String pkg = root.get("package").getAsString();
        return new MixinConfigEntries(
                pkg,
                readArray(root.getAsJsonArray("mixins")),
                readArray(root.getAsJsonArray("client")),
                readArray(root.getAsJsonArray("server"))
        );
    }

    private static List<String> readArray(JsonArray arr) {
        if (arr == null) return List.of();
        List<String> out = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            out.add(el.getAsString());
        }
        return out;
    }

    @Test
    void rendererPackagesRequireTheirOwnModEvenInMixedPacks() {
        for (String id : java.util.List.of("sodium", "iris", "moreculling")) {
            String mixin = "combatant.client.mixins." + id + ".gui.OptionalHook";
            assertFalse(CombatantMixinPlugin.shouldApplyMixin(mixin, mod -> !id.equals(mod)));
            assertTrue(CombatantMixinPlugin.shouldApplyMixin(mixin, id::equals));
        }
    }

    @Test
    void mixinConfigsHaveExistingClassesAndZeroDuplicatesAndClientOnlySplit() throws IOException {
        MixinConfigEntries mainCfg = readConfig(Path.of("src/main/resources/combatant.mixins.json"));
        MixinConfigEntries devCfg = readConfig(Path.of("src/dev/resources/combatant-dev.mixins.json"));
        ClassLoader cl = MixinConfigAndPluginTest.class.getClassLoader();

        Set<String> seen = new HashSet<>();
        for (String fqcn : mainCfg.allFullNames()) {
            assertTrue(seen.add(fqcn), "Duplicate mixin in combatant.mixins.json: " + fqcn);
            assertNotNull(cl.getResource(fqcn.replace('.', '/') + ".class"),
                    "Missing compiled class for mixin: " + fqcn);
        }
        Set<String> devSeen = new HashSet<>();
        for (String fqcn : devCfg.allFullNames()) {
            assertTrue(devSeen.add(fqcn), "Duplicate mixin in combatant-dev.mixins.json: " + fqcn);
            assertTrue(cl.getResource(fqcn.replace('.', '/') + ".class") != null
                            || Files.isRegularFile(Path.of("src/dev/java", fqcn.replace('.', '/') + ".java")),
                    "Missing source/class for dev mixin: " + fqcn);
        }

        // Common "mixins" array must not contain client-only optional mod mixins.
        for (String entry : mainCfg.common()) {
            assertFalse(entry.startsWith("seedcracker."), "seedcracker mixin belongs in client[]: " + entry);
            assertFalse(entry.startsWith("xaero."), "xaero mixin belongs in client[]: " + entry);
        }
    }

    @Test
    void mixinPluginGetMixinsIsEmptyAndGatesAllOptionalModMixins() throws IOException {
        CombatantMixinPlugin plugin = new CombatantMixinPlugin();
        assertTrue(plugin.getMixins().isEmpty(), "getMixins() must not duplicate SoundEngineLifecycleMixin");

        MixinConfigEntries mainCfg = readConfig(Path.of("src/main/resources/combatant.mixins.json"));
        for (String fqcn : mainCfg.allFullNames()) {
            String rel = fqcn.substring(mainCfg.pkg().length() + 1);
            if (rel.startsWith("sodium.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Sodium mixin must not apply without sodium: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "sodium"::equals),
                        "Sodium mixin should apply when sodium is loaded: " + fqcn);
            } else if (rel.startsWith("iris.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Iris mixin must not apply without iris: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "iris"::equals),
                        "Iris mixin should apply when iris is loaded: " + fqcn);
            } else if (rel.startsWith("xaero.minimap.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Xaero minimap mixin must not apply without xaerominimap: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "xaerominimap"::equals),
                        "Xaero minimap mixin should apply when xaerominimap is loaded: " + fqcn);
            } else if (rel.startsWith("xaero.worldmap.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Xaero worldmap mixin must not apply without xaeroworldmap: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "xaeroworldmap"::equals),
                        "Xaero worldmap mixin should apply when xaeroworldmap is loaded: " + fqcn);
            } else if (rel.startsWith("xaero.lib.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Xaero lib mixin must not apply without xaero mods: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "xaerolib"::equals));
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "xaerominimap"::equals));
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "xaeroworldmap"::equals));
            } else if (rel.startsWith("seedcracker.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "SeedCracker mixin must not apply without seedcrackerx: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "seedcrackerx"::equals));
            } else if (rel.startsWith("moreculling.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "MoreCulling mixin must not apply without moreculling: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "moreculling"::equals));
            } else if (rel.startsWith("litematica.")) {
                assertFalse(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Litematica mixin must not apply without litematica: " + fqcn);
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, "litematica"::equals));
            } else {
                // Core & bundled compat mixins (appleskin, geardiff, hmi_recode, security, accessors)
                assertTrue(CombatantMixinPlugin.shouldApplyMixin(fqcn, mod -> false),
                        "Core/bundled mixin must apply when no optional mods loaded: " + fqcn);
            }
        }

        // Iris-disabled Sodium mixins must return false when both sodium and iris are loaded.
        String disabledWithIris = "combatant.client.mixins.sodium.SodiumShaderChunkRendererMixin";
        assertTrue(CombatantMixinPlugin.shouldApplyMixin(disabledWithIris, "sodium"::equals));
        assertFalse(CombatantMixinPlugin.shouldApplyMixin(disabledWithIris,
                mod -> "sodium".equals(mod) || "iris".equals(mod)));
        assertFalse(CombatantMixinPlugin.shouldApplyMixin(
                "combatant.client.mixins.sodium.DevDeferredSodiumShaderChunkRendererMixin",
                mod -> "sodium".equals(mod) || "iris".equals(mod)));
        assertFalse(CombatantMixinPlugin.shouldApplyMixin(
                "combatant.client.mixins.sodium.SodiumFutureMixin", mod -> false));
        assertTrue(CombatantMixinPlugin.shouldApplyMixin(
                "combatant.client.mixins.sodium.SodiumFutureMixin", "sodium"::equals));
    }

    @Test
    void chatScreenAndMouseHandlerMixinsDoNotUseFragileRedirect() throws IOException {
        assertNoRedirectAnnotation("combatant.client.mixins.ChatScreenMixin");
        assertNoRedirectAnnotation("combatant.client.mixins.MouseHandlerMixin");
    }

    private static void assertNoRedirectAnnotation(String fqcn) throws IOException {
        String resource = fqcn.replace('.', '/') + ".class";
        try (InputStream in = MixinConfigAndPluginTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (MethodNode method : node.methods) {
                if (method.visibleAnnotations != null) {
                    for (AnnotationNode ann : method.visibleAnnotations) {
                        assertNotEquals("Lorg/spongepowered/asm/mixin/injection/Redirect;", ann.desc,
                                fqcn + "#" + method.name + " must not use @Redirect");
                    }
                }
                if (method.invisibleAnnotations != null) {
                    for (AnnotationNode ann : method.invisibleAnnotations) {
                        assertNotEquals("Lorg/spongepowered/asm/mixin/injection/Redirect;", ann.desc,
                                fqcn + "#" + method.name + " must not use @Redirect");
                    }
                }
            }
        }
    }
}
