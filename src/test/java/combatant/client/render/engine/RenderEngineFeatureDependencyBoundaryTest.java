/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import combatant.client.runtime.discovery.ClientServiceProvider;
import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RenderEngineFeatureDependencyBoundaryTest {
    private static final Path ENGINE_ROOT = Path.of(
            "src/modules/client/src/main/java/combatant/client/render/engine");
    private static final List<String> FORBIDDEN_SOURCE_REFERENCES = List.of(
            "combatant.client.features.",
            "ClickGuiRenderer",
            "ClickGuiSectionManager",
            "PickerCatalogFactory",
            "ModulesMenuCategory",
            "HudScriptLayouts",
            "ModuleStateEvents",
            "StaticHudElementRegistry",
            "DraggableHudElementRegistry",
            "SwapTooltip",
            "XaeroWaypointHudOverlay",
            "PlayerLocationHudOverlay"
    );
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+([^;]+);");

    @Test
    void engineSourcesDoNotReferenceFeatureOwnersOrUseClassLookup() throws IOException {
        for (String relative : List.of(
                "prewarm/RenderPrewarmManager.java",
                "prewarm/RenderPrewarmContributors.java",
                "hud/HudRenderContributions.java")) {
            Path source = ENGINE_ROOT.resolve(relative);
            assertTrue(Files.isRegularFile(source), "missing engine source: " + source);
            String text = Files.readString(source, StandardCharsets.UTF_8);
            Matcher imports = IMPORT.matcher(text);
            while (imports.find()) {
                assertFalse(imports.group(1).contains("combatant.client.features."),
                        source + " still imports a feature owner: " + imports.group(1));
            }
            for (String forbidden : FORBIDDEN_SOURCE_REFERENCES) {
                assertFalse(text.contains(forbidden), source + " still references " + forbidden);
            }
            assertFalse(text.contains("Class.forName"), source + " must not resolve owners by class name");
            assertFalse(text.contains("getDeclaredConstructor"), source + " must not instantiate owners reflectively");
        }
    }

    @Test
    void compiledEngineClassesContainNoFeaturePackageReferences() throws Exception {
        for (String className : List.of(
                "combatant.client.render.engine.prewarm.RenderPrewarmManager",
                "combatant.client.render.engine.prewarm.RenderPrewarmContributors",
                "combatant.client.render.engine.hud.HudRenderContributions")) {
            List<byte[]> classes = readClassAndNested(className);
            assertFalse(classes.isEmpty(), className);
            for (byte[] bytes : classes) {
                String constantPool = new String(bytes, StandardCharsets.ISO_8859_1);
                assertFalse(constantPool.contains("combatant/client/features/"),
                        className + " bytecode references a feature type");
                assertFalse(constantPool.contains("combatant.client.features."),
                        className + " bytecode contains a feature package string");
            }
        }
    }

    @Test
    void featureAdaptersOwnTheirConcreteDependencies() throws Exception {
        Path sourceRoot = Path.of("src/modules/client/src/main/java/combatant/client");
        Path clickGui = sourceRoot.resolve("features/gui/clickgui/prewarm/ClickGuiRenderPrewarmAdapter.java");
        Path hud = sourceRoot.resolve("features/gui/hud/prewarm/HudRenderPrewarmAdapter.java");
        Path module = sourceRoot.resolve("features/module/ModuleRenderPrewarmAdapter.java");
        Path xaero = sourceRoot.resolve("compat/xaero/XaeroWaypointHudAdapter.java");
        Path playerLocation = sourceRoot.resolve("render/map/PlayerLocationHudAdapter.java");

        assertAdapter(clickGui, List.of("ClickGuiRenderer", "ClickGuiSectionManager",
                "PickerCatalogFactory", "PickerMode", "ModulesMenuCategory", "MenuScreen"));
        assertAdapter(hud, List.of("HudScriptLayouts", "StaticHudElementRegistry",
                "DraggableHudElementRegistry", "SwapTooltip"));
        assertAdapter(module, List.of("ModuleStateEvents"));
        assertAdapter(xaero, List.of("XaeroWaypointHudOverlay", "FabricLoader"));
        assertAdapter(playerLocation, List.of("PlayerLocationHudOverlay"));

        assertTrue(ClientServiceProvider.class.isAssignableFrom(
                Class.forName("combatant.client.features.gui.clickgui.prewarm.ClickGuiRenderPrewarmAdapter")));
        assertTrue(ClientServiceProvider.class.isAssignableFrom(
                Class.forName("combatant.client.features.gui.hud.prewarm.HudRenderPrewarmAdapter")));
        assertTrue(ClientServiceProvider.class.isAssignableFrom(
                Class.forName("combatant.client.features.module.ModuleRenderPrewarmAdapter")));
        assertTrue(ClientServiceProvider.class.isAssignableFrom(
                Class.forName("combatant.client.compat.xaero.XaeroWaypointHudAdapter")));
        assertTrue(ClientServiceProvider.class.isAssignableFrom(
                Class.forName("combatant.client.render.map.PlayerLocationHudAdapter")));
    }

    private static void assertAdapter(Path source, List<String> ownedReferences) throws IOException {
        assertTrue(Files.isRegularFile(source), "missing adapter: " + source);
        String text = Files.readString(source, StandardCharsets.UTF_8);
        assertTrue(text.contains("@ClientService"), source + " is not connected through ClientServices");
        assertTrue(text.contains("implements ClientServiceProvider"), source + " is not a client service");
        for (String reference : ownedReferences) {
            assertTrue(text.contains(reference), source + " does not retain owner reference " + reference);
        }
    }

    private static List<byte[]> readClassAndNested(String className) throws Exception {
        String resource = className.replace('.', '/') + ".class";
        ClassLoader loader = RenderPrewarmManager.class.getClassLoader();
        URL url = loader.getResource(resource);
        assertNotNull(url, "missing compiled class: " + className);
        String fileName = resource.substring(resource.lastIndexOf('/') + 1);
        String prefix = fileName.substring(0, fileName.length() - ".class".length());
        List<byte[]> result = new ArrayList<>();
        if ("file".equals(url.getProtocol())) {
            Path classFile = Path.of(url.toURI());
            Path directory = classFile.getParent();
            List<Path> matches;
            try (var stream = Files.list(directory)) {
                matches = stream
                        .filter(path -> {
                            String name = path.getFileName().toString();
                            return name.equals(fileName) || name.startsWith(prefix + "$");
                        })
                        .sorted()
                        .toList();
            }
            for (Path match : matches) result.add(Files.readAllBytes(match));
            return result;
        }
        if ("jar".equals(url.getProtocol())) {
            JarURLConnection connection = (JarURLConnection) url.openConnection();
            connection.setUseCaches(false);
            String directory = resource.substring(0, resource.lastIndexOf('/') + 1);
            try (JarFile jar = connection.getJarFile()) {
                List<JarEntry> matches = jar.stream()
                        .filter(entry -> {
                            String name = entry.getName();
                            if (!name.startsWith(directory)) return false;
                            String tail = name.substring(directory.length());
                            return tail.equals(fileName) || tail.startsWith(prefix + "$");
                        })
                        .sorted(Comparator.comparing(JarEntry::getName))
                        .toList();
                for (JarEntry entry : matches) {
                    try (var stream = jar.getInputStream(entry)) {
                        result.add(stream.readAllBytes());
                    }
                }
            }
            return result;
        }
        try (var stream = url.openStream()) {
            result.add(stream.readAllBytes());
        }
        return result;
    }
}
