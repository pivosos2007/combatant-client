/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CombatantIndexTest {
    @TempDir
    Path tempDir;

    @Test
    void containsTopLevelAndNestedBuiltinComponents() {
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.MODULE)
                .contains("combatant.client.features.module.modules.visuals.Zoom"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.SOUND)
                .contains("combatant.client.features.gui.hud.draggable.impl.HudNotifier$NotificationSound"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.ASSET_HOOK)
                .contains("combatant.client.util.sound.SoundSystem"));
        assertTrue(CombatantIndex.classNames(CombatantIndex.Kind.CONFIG)
                .contains("combatant.client.features.relations.PlayerRelations"));
    }

    @Test
    void packageFilterDoesNotLeakOtherComponentPackages() {
        assertTrue(CombatantIndex.classNames(
                        CombatantIndex.Kind.COMMAND,
                        "combatant.client.features.command.impl"
                ).stream()
                .allMatch(name -> name.startsWith("combatant.client.features.command.impl.")));
    }

    @Test
    void parseIndexSkipsMalformedUnknownAndBlankLinesWithoutAborting() throws IOException {
        String content = """
                # header comment
                
                MODULE\tcombatant.client.FirstModule
                UNKNOWN_FUTURE_KIND\tcombatant.client.FutureThing
                MALFORMED_NO_TAB
                \tmissing.kind
                MODULE\t   
                COMMAND\t  combatant.client.TrimmedCommand  
                  # indented comment
                MODULE\tcombatant.client.SecondModule
                """;
        EnumMap<CombatantIndex.Kind, Set<String>> collected = new EnumMap<>(CombatantIndex.Kind.class);
        CombatantIndex.parseIndex(new BufferedReader(new StringReader(content)), collected, "test.idx");

        assertEquals(List.of("combatant.client.FirstModule", "combatant.client.SecondModule"),
                List.copyOf(collected.get(CombatantIndex.Kind.MODULE)));
        assertEquals(List.of("combatant.client.TrimmedCommand"),
                List.copyOf(collected.get(CombatantIndex.Kind.COMMAND)));
        assertEquals(Set.of(CombatantIndex.Kind.MODULE, CombatantIndex.Kind.COMMAND), collected.keySet());
    }

    @Test
    void loadsIndexNamesFromManifestAndIndexesFromSplitClasspathAndJar() throws Exception {
        Path first = tempDir.resolve("first");
        Path second = tempDir.resolve("second");
        write(first, "META-INF/combatant/index/indexes.list",
                "# model\nzeta\nalpha\ninvalid name\n\n");
        write(first, "META-INF/combatant/index/alpha.idx",
                "# generated\nMODULE\tcombatant.client.Alpha\nCOMMAND\tcombatant.client.AlphaCommand\n");
        write(second, "META-INF/combatant/index/zeta.idx",
                "# generated\nMODULE\tcombatant.client.Zeta\n");

        try (URLClassLoader split = new URLClassLoader(
                new URL[]{first.toUri().toURL(), second.toUri().toURL()}, null)) {
            assertEquals(List.of("alpha", "zeta"), CombatantIndex.readIndexNames(split));
            Map<CombatantIndex.Kind, List<String>> loaded = CombatantIndex.loadFrom(split);
            assertEquals(List.of("combatant.client.Alpha", "combatant.client.Zeta"),
                    loaded.get(CombatantIndex.Kind.MODULE));
            assertEquals(List.of("combatant.client.AlphaCommand"),
                    loaded.get(CombatantIndex.Kind.COMMAND));
        }

        Path jar = tempDir.resolve("indexes.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            addEntry(out, first, "META-INF/combatant/index/indexes.list");
            addEntry(out, first, "META-INF/combatant/index/alpha.idx");
            addEntry(out, second, "META-INF/combatant/index/zeta.idx");
        }
        try (URLClassLoader jarLoader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, null)) {
            Map<CombatantIndex.Kind, List<String>> loaded = CombatantIndex.loadFrom(jarLoader);
            assertEquals(List.of("combatant.client.Alpha", "combatant.client.Zeta"),
                    loaded.get(CombatantIndex.Kind.MODULE));
        }
    }

    @Test
    void releasesJarHandlesAfterIndexLoading() throws Exception {
        Path dir = tempDir.resolve("handles");
        write(dir, "META-INF/combatant/index/indexes.list", "alpha\n");
        write(dir, "META-INF/combatant/index/alpha.idx", "MODULE\tcombatant.client.Alpha\n");
        Path jar = tempDir.resolve("handles.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            addEntry(out, dir, "META-INF/combatant/index/indexes.list");
            addEntry(out, dir, "META-INF/combatant/index/alpha.idx");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, null)) {
            assertEquals(List.of("combatant.client.Alpha"),
                    CombatantIndex.loadFrom(loader).get(CombatantIndex.Kind.MODULE));
        }
        Files.delete(jar);
        assertFalse(Files.exists(jar));
    }

    @Test
    void preservesBuiltinComponentsAndTypedRegistrationOrder() {
        // verifyComponentDeclarations matches module names to the compiled @ModuleInfo declarations.
        int nonModuleEntries = 0;
        for (CombatantIndex.Kind kind : CombatantIndex.Kind.values()) {
            if (kind != CombatantIndex.Kind.MODULE) {
                nonModuleEntries += CombatantIndex.entries(kind).size();
            }
        }
        assertEquals(427, nonModuleEntries);

        List<String> services = GeneratedClientIndex.services().stream()
                .map(entry -> entry.type().getName())
                .toList();
        assertEquals(List.of(
                "combatant.client.compat.xaero.XaeroWaypointHudAdapter",
                "combatant.client.features.account.SkinManager",
                "combatant.client.features.gui.clickgui.prewarm.ClickGuiRenderPrewarmAdapter",
                "combatant.client.features.gui.hud.HudProfileSource",
                "combatant.client.features.gui.hud.draggable.impl.HudNotifier$Inbox",
                "combatant.client.features.gui.hud.prewarm.HudRenderPrewarmAdapter",
                "combatant.client.features.gui.mainmenu.MainMenuRenderPrewarmAdapter",
                "combatant.client.features.gui.schematic.SchematicRenderPrewarmAdapter",
                "combatant.client.features.maplink.runtime.MapLinkRuntimeService",
                "combatant.client.features.module.ModuleNotifications",
                "combatant.client.features.module.ModuleRenderPrewarmAdapter",
                "combatant.client.notification.NotificationChannels",
                "combatant.client.render.engine.prewarm.RenderPrewarmContributors",
                "combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSources",
                "combatant.client.render.engine.renderer.ui.runtime.script.UiWorldSource",
                "combatant.client.render.engine.text.FontPaths",
                "combatant.client.render.map.PlayerLocationHudAdapter",
                "combatant.client.util.session.microsoft.MicrosoftAuthService"), services);
        assertEquals(List.of("combatant.client.notification.ClientNotificationChannel"),
                GeneratedClientIndex.notificationChannels().stream()
                        .map(entry -> entry.type().getName())
                        .toList());
    }

    @Test
    void discoversEachRenderPrewarmAdapterOnce() throws Exception {
        List<String> services = GeneratedClientIndex.services().stream()
                .map(entry -> entry.type().getName())
                .toList();
        ClassLoader loader = CombatantIndexTest.class.getClassLoader();
        for (String adapter : List.of(
                "combatant.client.features.gui.clickgui.prewarm.ClickGuiRenderPrewarmAdapter",
                "combatant.client.features.gui.hud.prewarm.HudRenderPrewarmAdapter",
                "combatant.client.features.gui.mainmenu.MainMenuRenderPrewarmAdapter",
                "combatant.client.features.gui.schematic.SchematicRenderPrewarmAdapter",
                "combatant.client.features.module.ModuleRenderPrewarmAdapter")) {
            assertEquals(1, services.stream().filter(adapter::equals).count(), adapter);
            int resources = 0;
            Enumeration<URL> found = loader.getResources(adapter.replace('.', '/') + ".class");
            while (found.hasMoreElements()) {
                found.nextElement();
                resources++;
            }
            assertEquals(1, resources, adapter);
            assertFalse(Class.forName(adapter, false, loader).isInterface());
        }
    }

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void addEntry(ZipOutputStream out, Path root, String relative) throws IOException {
        out.putNextEntry(new ZipEntry(relative));
        out.write(Files.readAllBytes(root.resolve(relative)));
        out.closeEntry();
    }
}
