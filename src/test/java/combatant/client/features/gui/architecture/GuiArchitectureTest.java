/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import combatant.client.features.gui.application.GuiApplication;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.util.resources.asset.UiScriptAsset;
import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class GuiArchitectureTest {
    private static final String GUI = "combatant/client/features/gui/";
    private static final List<String> CLIENT_DEPENDENCIES = List.of(
            "net/minecraft/", "net/fabricmc/", "com/mojang/", "org/lwjgl/", "com/caoccao/",
            "com/google/gson/", "javax/script/", "java/io/", "java/nio/", "java/util/zip/",
            "java/net/", "java/lang/reflect/", "combatant/client/render/",
            GUI + "presentation/", GUI + "hud/presentation/", GUI + "preview/");

    @Test
    void guiLogicCanRunWithoutClientGraphicsAndIo() throws Exception {
        Path root = Path.of(GuiApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        for (String layer : List.of("domain", "application", "adapter", "settings")) {
            try (var files = Files.walk(root.resolve(GUI + layer))) {
                for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    for (var entry : ClassFile.of().parse(file).constantPool()) {
                        if (entry instanceof ClassEntry type && !allowed(layer, type.asInternalName())) {
                            fail(root.relativize(file) + " depends on " + type.asInternalName());
                        }
                    }
                }
            }
        }
    }

    private static boolean allowed(String layer, String type) {
        if (CLIENT_DEPENDENCIES.stream().anyMatch(type::startsWith)) return false;
        if (layer.equals("adapter") || layer.equals("settings")) return true;
        return type.startsWith("java/") || type.startsWith("[") || type.startsWith(GUI + "domain/")
                || layer.equals("application") && type.startsWith(GUI + "application/");
    }

    @Test
    void indexedUiScriptsResolveToPackagedResources() throws Exception {
        var hosts = CombatantIndex.classNames(CombatantIndex.Kind.UI_SCRIPT);
        assertFalse(hosts.isEmpty());
        for (String host : hosts) {
            var owner = Class.forName(host, false, getClass().getClassLoader());
            var script = owner.getAnnotation(UiScriptAsset.class);
            assertNotNull(script, host);
            String[] id = script.value().split(":", 2);
            assertEquals(2, id.length, host);
            assertNotNull(getClass().getResource("/assets/" + id[0] + "/ui/" + id[1] + ".js"), script.value());
        }
    }
}
