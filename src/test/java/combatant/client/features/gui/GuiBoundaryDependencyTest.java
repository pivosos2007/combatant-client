/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins the GUI boundaries in compiled bytecode, not only in source text. */
final class GuiBoundaryDependencyTest {

    @Test
    void compiledOwnersKeepGuiBoundaries() throws Exception {
        assertClass("combatant.client.features.module.modules.movement.InventoryMove",
                List.of("combatant/client/features/gui/api/GuiSessions",
                        "combatant/client/features/gui/application/GuiMovementPolicy"),
                List.of("combatant/client/features/gui/clickgui/",
                        "combatant/client/features/gui/legacy/",
                        "ClickGuiScreen", "ClickGuiEditorScreen", "ClickGuiPickerScreen", "ClickGuiRenderer"));
        assertClass("combatant.client.features.module.modules.misc.ClickGui",
                List.of("combatant/client/features/gui/api/GuiSessions",
                        "combatant/client/features/gui/application/port/GuiSessionPort"),
                List.of("combatant/client/features/gui/clickgui/",
                        "combatant/client/features/gui/legacy/",
                        "combatant/client/features/gui/mainmenu/",
                        "ClickGuiScreen", "ClickGuiEditorScreen", "ClickGuiPickerScreen", "ClickGuiRenderer"));
        assertClass("combatant.client.features.module.modules.misc.ClickGui",
                List.of(),
                List.of("combatant/client/features/gui/hud/HudClimateSurface",
                        "combatant/client/events/impl/RenderPrewarmCollectEvent"));
        assertClass("combatant.client.features.gui.hud.prewarm.ClickGuiRenderPrewarmAdapter",
                List.of("combatant/client/features/gui/hud/HudClimateSurface",
                        "combatant/client/events/impl/RenderPrewarmCollectEvent",
                        "combatant/client/features/module/modules/misc/ClickGui"),
                List.of());
        assertClass("combatant.client.features.module.modules.visuals.Crosshair",
                List.of("combatant/client/features/theme/ThemeColors"),
                List.of("combatant/client/features/gui/hud/HudRenderUtil"));
        for (String owner : List.of(
                "combatant.client.features.module.modules.visuals.ViewModel",
                "combatant.client.features.module.modules.visuals.Chams")) {
            assertClass(owner, List.of("combatant/client/features/gui/preview/VisualPreviewData"),
                    List.of("combatant/client/features/gui/preview/VisualPreviewRuntime"));
        }
        for (String owner : List.of(
                "combatant.client.features.module.modules.player.offhand.OffhandConsumer",
                "combatant.client.features.module.modules.player.Offhand")) {
            assertClass(owner, List.of(),
                    List.of("combatant/client/features/gui/hud/actions/HudActionRegistry",
                            "combatant/client/features/gui/hud/actions/HudActionCatalog",
                            "combatant/client/features/gui/hud/draggable/impl/Itemizer"));
        }
        for (String owner : List.of(
                "combatant.client.features.module.modules.movement.ElytraHelper",
                "combatant.client.features.module.modules.movement.WindJump",
                "combatant.client.features.module.modules.player.ClickPearl")) {
            assertClass(owner, List.of("combatant/client/features/module/hud/HudActionData"),
                    List.of("combatant/client/features/gui/hud/actions/HudActionRegistry",
                            "combatant/client/features/gui/hud/actions/HudActionCatalog",
                            "combatant/client/features/gui/hud/draggable/impl/Itemizer"));
        }
        for (String consumer : List.of(
                "combatant.client.features.module.modules.movement.ElytraFly",
                "combatant.client.features.module.modules.movement.EntityControl",
                "combatant.client.features.module.modules.movement.EntityFlight",
                "combatant.client.features.module.modules.movement.LongJump",
                "combatant.client.features.module.modules.movement.Speed",
                "combatant.client.features.module.modules.movement.Timer",
                "combatant.client.features.module.modules.movement.NoStun")) {
            assertClass(consumer, List.of("combatant/client/features/module/hud/gauges/GaugeRegistry"),
                    List.of("combatant/client/features/gui/hud/gauges/"));
        }
        assertClass("combatant.client.features.gui.hud.actions.HudActionCatalog",
                List.of("combatant/client/features/module/hud/HudActionData",
                        "combatant/client/features/gui/hud/actions/HudActionRegistry"),
                List.of("combatant/client/features/gui/hud/draggable/impl/Itemizer"));
        assertClass("combatant.client.features.gui.hud.draggable.impl.Gauges",
                List.of("combatant/client/features/module/hud/gauges/GaugeRegistry"),
                List.of("combatant/client/features/gui/hud/gauges/"));
    }

    @Test
    void compiledGuiAdaptersStayFreeOfMinecraftIoReflectionAndPresentation() throws Exception {
        for (String adapter : List.of(
                "combatant.client.features.gui.adapter.ConfigGuiModelAdapter",
                "combatant.client.features.gui.adapter.ConfigProfileAdapter",
                "combatant.client.features.gui.adapter.HudConfigAdapter",
                "combatant.client.features.gui.adapter.ThemeConfigAdapter")) {
            assertClass(adapter, List.of(),
                    List.of("net/minecraft", "combatant/client/render",
                            "combatant/client/features/gui/legacy/",
                            "combatant/client/features/gui/presentation/",
                            "combatant/client/features/gui/hud/presentation/",
                            "combatant/client/features/gui/preview/",
                            "java/nio/file/Path", "java/nio/file/Files",
                            "java/io/", "java/lang/reflect/", "com/google/gson/", "com/caoccao/"));
        }
        assertClass("combatant.client.features.gui.application.GuiApplication",
                List.of(),
                List.of("net/minecraft", "combatant/client/render",
                        "combatant/client/features/gui/presentation/",
                        "combatant/client/features/gui/preview/",
                        "java/nio/file/", "java/nio/file", "java/io/", "java/lang/reflect/",
                        "com/google/gson/", "com/caoccao/"));
    }

    @Test
    void hudActionRegistryHasNoReflectionModuleScanning() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/actions/HudActionRegistry.java"),
                StandardCharsets.UTF_8);
        assertFalse(source.contains("getModules()"));
        assertFalse(source.contains("HudAction.class"));
        assertFalse(source.contains("Class.forName"));
        assertFalse(source.contains("java.lang.reflect"));
        assertFalse(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/actions/HudAction.java")));
        String catalog = Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/actions/HudActionCatalog.java"),
                StandardCharsets.UTF_8);
        assertTrue(catalog.contains("@ClientService"));
    }

    private static void assertClass(String className, List<String> required, List<String> forbidden) throws Exception {
        String resource = className.replace('.', '/') + ".class";
        byte[] bytes;
        try (InputStream stream = GuiBoundaryDependencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            bytes = stream.readAllBytes();
        }
        String constants = new String(bytes, StandardCharsets.ISO_8859_1);
        for (String needle : required) {
            assertTrue(constants.contains(needle), resource + " missing " + needle);
        }
        for (String needle : forbidden) {
            assertFalse(constants.contains(needle), resource + " still references " + needle);
        }
    }
}
