/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GuiArchitectureTest {

    private static final Path GUI_ROOT = Path.of(
            "src/main/java/combatant/client/features/gui");
    private static final Pattern IMPORT = Pattern.compile("^import\\s+(?:static\\s+)?([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final List<String> FORBIDDEN_TECHNOLOGY_TOKENS = List.of(
            "net.minecraft.", "net.fabricmc.", "com.mojang.", "org.lwjgl.",
            "com.caoccao.", "com.google.gson.", "javax.script.",
            "java.io.", "java.nio.", "java.util.zip.", "java.net.", "java.lang.reflect.",
            "combatant.client.render", "combatant.client.features.gui.legacy.",
            "combatant.client.features.gui.presentation",
            "combatant.client.features.gui.hud.presentation",
            "combatant.client.features.gui.preview",
            ".getAnnotation(", ".getDeclaredFields(", ".getDeclaredField(",
            ".getDeclaredMethods(", "Class.forName(", ".setAccessible("
    );

    @Test
    void domainAndApplicationStayIndependentOfMinecraftRenderingScriptIoAndReflection() throws IOException {
        List<String> violations = new ArrayList<>();
        scan(GUI_ROOT.resolve("domain"), "domain", violations);
        scan(GUI_ROOT.resolve("application"), "application", violations);
        assertTrue(violations.isEmpty(), () -> "Layer violations: " + violations);
    }

    private static void scan(Path root, String layer, List<String> violations) throws IOException {
        if (!Files.isDirectory(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                Matcher matcher = IMPORT.matcher(source);
                while (matcher.find()) {
                    String imported = matcher.group(1);
                    if (!allowed(layer, imported)) {
                        violations.add(layer + " " + GUI_ROOT.relativize(file) + " imports " + imported);
                    }
                }
                rejectForbiddenTechnology(source, layer + " " + GUI_ROOT.relativize(file), violations);
                String pkg = packageOf(source);
                String basePkg = "combatant.client.features.gui." + layer;
                if (!pkg.equals(basePkg) && !pkg.startsWith(basePkg + ".")) {
                    violations.add(layer + " " + GUI_ROOT.relativize(file) + " wrong package " + pkg);
                }
            }
        }
    }

    private static boolean allowed(String layer, String imported) {
        if (imported.startsWith("java.")) return true;
        if ("domain".equals(layer)) return imported.startsWith("combatant.client.features.gui.domain.");
        return imported.startsWith("combatant.client.features.gui.domain.")
                || imported.startsWith("combatant.client.features.gui.application.");
    }

    private static String packageOf(String source) {
        Matcher matcher = Pattern.compile("^package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE).matcher(source);
        return matcher.find() ? matcher.group(1) : "";
    }

    @Test
    void legacySettingsBackendSelectorAndItemizerStayRemoved() throws IOException {
        Path base = Path.of("src/main/java/combatant/client/features/gui");
        for (String removed : new String[]{
                "legacy/clickgui/settings/SettingsImplementation.java",
                "legacy/clickgui/settings/SettingsImplementations.java",
                "legacy/clickgui/settings/SettingsPage.java",
                "legacy/clickgui/settings/JavaSettingsImplementation.java",
                "legacy/clickgui/settings/NativeSettingsPage.java",
                "hud/draggable/impl/Itemizer.java"}) {
            assertFalse(Files.exists(base.resolve(removed)), removed + " must stay removed");
        }
        assertFalse(Files.exists(Path.of(
                "src/main/resources/assets/combatant/ui/modules/hud/draggable/itemizer.js")),
                "itemizer script must stay removed");
        Path clickGui = base.resolve("legacy/clickgui");
        assertNoToken(clickGui, "SettingsImplementation", "Itemizer");
        assertNoToken(Path.of("src/main/java/combatant/client/features/module/modules/misc/ClickGui.java"),
                "settings_implementation", "SettingsImplementations");
        assertNoToken(Path.of("src/main/java/combatant/client/features/module/modules/visuals/Crosshair.java"),
                "Itemizer");
        assertNoToken(Path.of("src/main/java/combatant/client/features/module/modules/player/offhand/OffhandConsumer.java"),
                "Itemizer");
        String en = Files.readString(Path.of("src/main/resources/assets/combatant/lang/en_us.json"));
        String ru = Files.readString(Path.of("src/main/resources/assets/combatant/lang/ru_ru.json"));
        assertFalse(en.contains("itemizer") || en.contains("settings_implementation"));
        assertFalse(ru.contains("itemizer") || ru.contains("settings_implementation"));
    }

    private static void assertNoToken(Path root, String... tokens) throws IOException {
        if (!Files.exists(root)) return;
        List<Path> files;
        if (Files.isDirectory(root)) {
            try (var walk = Files.walk(root)) {
                files = walk.filter(path -> path.toString().endsWith(".java")
                        || path.toString().endsWith(".js")).toList();
            }
        } else {
            files = List.of(root);
        }
        for (Path file : files) {
            String source = Files.readString(file);
            for (String token : tokens) {
                assertFalse(source.contains(token), file + " still contains " + token);
            }
        }
    }

    @Test
    void settingModelsAreSplitByTypeWithoutCentralKindTable() {
        Path domain = GUI_ROOT.resolve("domain");
        for (String removed : new String[]{
                "SettingKind.java", "SettingDescriptor.java", "SettingValue.java",
                "SettingEdit.java", "SettingSnapshot.java"}) {
            assertFalse(Files.exists(domain.resolve(removed)), removed + " must stay removed");
        }
        Path settings = domain.resolve("setting");
        for (String type : new String[]{
                "Setting.java", "SettingEdit.java", "BooleanSetting.java", "NumberSetting.java",
                "ChoiceSetting.java", "ColorSetting.java", "TextSetting.java", "FilePathSetting.java",
                "TextListSetting.java", "ItemListSetting.java", "ColorListSetting.java",
                "CooldownRulesSetting.java", "ProtocolHeuristicsSetting.java", "OptionGroupSetting.java",
                "BindSetting.java"}) {
            assertTrue(Files.exists(settings.resolve(type)), "missing setting model " + type);
        }
        try (var walk = Files.walk(settings)) {
            for (Path file : walk.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                assertFalse(source.contains("combatant.client.render"), file + " must stay render-free");
                assertFalse(source.contains("SettingKind"), file + " must not use a central kind table");
            }
        } catch (IOException failure) {
            throw new RuntimeException(failure);
        }
    }

    @Test
    void adapterAndSettingsExtensionsAvoidRenderingScriptIoReflectionAndMinecraft() throws IOException {
        List<String> violations = new ArrayList<>();
        scanForbidden(GUI_ROOT.resolve("adapter"), "adapter", violations);
        scanForbidden(GUI_ROOT.resolve("settings"), "settings", violations);
        assertTrue(violations.isEmpty(), () -> "Layer violations: " + violations);
    }

    private static void scanForbidden(Path root, String layer, List<String> violations) throws IOException {
        if (!Files.isDirectory(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                Matcher matcher = IMPORT.matcher(source);
                while (matcher.find()) {
                    String imported = matcher.group(1);
                    if (imported.startsWith("net.minecraft")
                            || imported.startsWith("combatant.client.render")
                            || imported.startsWith("combatant.client.features.gui.legacy.")) {
                        violations.add(layer + " " + GUI_ROOT.relativize(file) + " imports " + imported);
                    }
                }
                rejectForbiddenTechnology(source, layer + " " + GUI_ROOT.relativize(file), violations);
            }
        }
    }
    private static void rejectForbiddenTechnology(String source, String location, List<String> violations) {
        for (String token : FORBIDDEN_TECHNOLOGY_TOKENS) {
            if (source.contains(token)) {
                violations.add(location + " references forbidden technology " + token);
            }
        }
    }

    @Test
    void modulesDoNotImportLegacyClickGuiPresenters() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String root : new String[]{
                "src/main/java/combatant/client/features/module"}) {
            Path base = Path.of(root);
            if (!Files.isDirectory(base)) continue;
            try (var walk = Files.walk(base)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(file);
                    if (source.contains("combatant.client.features.gui.legacy.")
                            || source.contains("combatant.client.features.gui.mainmenu")) {
                        violations.add(file.toString());
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "Module depends on legacy GUI presenters: " + violations);
    }

    @Test
    void moduleAndHudModelsDelegateAnnotationScanningToResolvers() throws IOException {
        String module = Files.readString(Path.of(
                "src/main/java/combatant/client/features/module/Module.java"));
        assertFalse(module.contains("java.lang.reflect"), "Module.java must not use reflection");
        assertFalse(module.contains("getDeclaredFields"), "Module.java must not scan fields");
        assertFalse(module.contains("getAnnotation"), "Module.java must not read annotations");
        assertFalse(module.contains("net.minecraft"), "Module.java must not own localized presentation text");
        assertFalse(module.contains("getDisplayName("), "Module.java must delegate localized display names");
        assertFalse(module.contains("getDescription("), "Module.java must delegate localized descriptions");
        assertFalse(module.contains("ModuleText"), "Module.java must not call presentation text helper directly");
        assertFalse(module.contains("declaredSettingDefs"), "Module.java must delegate declaration storage");
        assertFalse(module.contains("extensionSettingsByOwner"), "Module.java must delegate extension declarations");
        String moduleDeclaration = classDeclaration(module, "Module");
        for (String contract : new String[]{"ConfigObject", "SettingDefProvider", "ConfigNameProvider",
                "ConfigValueAliasProvider", "JsonConfigObject", "SettingOwner", "SettingTextMetadataProvider",
                "SettingTranslationOwner"}) {
            assertFalse(moduleDeclaration.contains(contract),
                    "Module.java must not implement config/presentation contract " + contract);
        }
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/config/ModuleConfigView.java")),
                "module config adapter must exist");
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleSettingOwner.java")),
                "module setting owner adapter must exist");
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleAnnotations.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleMetadata.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleDeclarations.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleText.java")));
        assertTrue(Files.readString(Path.of(
                "src/main/java/combatant/client/features/module/ModuleText.java"))
                .contains("public final class ModuleText"));

        String hud = Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/BaseHudElement.java"));
        assertFalse(hud.contains("java.lang.reflect"), "BaseHudElement.java must not use reflection");
        assertFalse(hud.contains(".getAnnotation("), "BaseHudElement.java must delegate annotation lookup");
        assertFalse(hud.contains("I18n"), "BaseHudElement.java must delegate localized text");
        assertFalse(hud.contains("HudElementText"), "BaseHudElement.java must not reference localized text helper");
        assertFalse(hud.contains("getTitle("), "BaseHudElement.java must delegate localized titles");
        assertFalse(hud.contains("getDescription("), "BaseHudElement.java must delegate localized descriptions");
        assertFalse(hud.contains("new BooleanValue("), "BaseHudElement.java must delegate setting declaration");
        assertFalse(hud.contains("ConfigSerializer"), "BaseHudElement.java must delegate persistence");
        assertFalse(hud.contains("features.gui.clickgui.settings"), "HUD element must not import legacy setting widgets");
        String hudDeclaration = classDeclaration(hud, "BaseHudElement");
        for (String contract : new String[]{"JsonConfigObject", "ConfigObject", "SettingDefProvider",
                "ConfigNameProvider", "ConfigProfileAppliedOwner", "SettingOwner", "SettingTranslationOwner",
                "SettingTextMetadataProvider"}) {
            assertFalse(hudDeclaration.contains(contract),
                    "BaseHudElement.java must not implement config/presentation contract " + contract);
        }
        for (String render : new String[]{"net.minecraft", "render.engine.renderer", "render.engine.text",
                "PreviewCatalog", "RenderPrewarmCollectEvent", "HudScriptLayouts", "GuiGraphicsExtractor"}) {
            assertFalse(hud.contains(render), "BaseHudElement.java must not own render/presentation dependency " + render);
        }
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/presentation/RenderableHudElement.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/HudElementConfigView.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/HudElementSettingOwner.java")));
        String renderable = Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/presentation/RenderableHudElement.java"));
        for (String hook : new String[]{"renderEngine", "renderEngineForeground", "renderNativeHudOverlay",
                "previewDefinition", "setPreviewEnabled", "tickSafely"}) {
            assertTrue(renderable.contains(hook), "RenderableHudElement must own presentation hook " + hook);
        }
        assertTrue(Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/AbstractHudElement.java"))
                .contains("extends RenderableHudElement"));
        assertTrue(Files.readString(Path.of(
                "src/main/java/combatant/client/features/gui/hud/draggable/DraggableHudElement.java"))
                .contains("extends RenderableHudElement"));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/HudElementSettings.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/presentation/HudElementText.java")));
        assertFalse(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/HudElementText.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/HudElementPersistence.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/hud/metadata/HudElementMetadataResolver.java")));
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/config/SettingTranslationOwner.java")));
        assertFalse(Files.exists(Path.of(
                "src/main/java/combatant/client/features/gui/legacy/clickgui/settings/SettingTranslationOwner.java")));
    }
    @Test
    void legacyClickGuiPresentationStackStaysRemoved() throws IOException {
        for (String root : new String[]{
                "src/main/java/combatant/client/features/gui/legacy",
                "src/dev/java/combatant/client/features/gui/legacy",
                "src/devTest/java/combatant/client/features/gui/legacy",
                "src/test/java/combatant/client/features/gui/legacy"}) {
            assertFalse(Files.exists(Path.of(root)), root + " must stay removed");
        }
        for (String removed : new String[]{
                "src/main/java/combatant/client/features/theme/EditableClickGuiTheme.java",
                "src/main/java/combatant/client/features/theme/ThemeShockwaveRenderer.java",
                "src/main/java/combatant/client/features/gui/mainmenu/MainMenuVisualPanel.java",
                "src/main/java/combatant/client/features/gui/schematic/SchematicScreen.java",
                "src/main/java/combatant/client/features/gui/schematic/SchematicPanel.java",
                "src/main/java/combatant/client/features/gui/schematic/LitematicaSettingsPanel.java",
                "src/main/java/combatant/client/features/gui/schematic/SchematicUi.java",
                "src/main/java/combatant/client/addon/ClickGuiSectionManager.java",
                "src/main/java/combatant/client/mixins/litematica/GuiConfigsMixin.java",
                "src/main/resources/assets/combatant/ui/modules/clickgui/settings_panel.js",
                "src/main/resources/assets/combatant/ui/modules/clickgui/theme_preview.js",
                "src/main/resources/assets/combatant/ui/modules/clickgui/config_assignments.js",
                "src/main/resources/assets/combatant/ui/modules/clickgui/map_settings.js",
                "src/main/resources/assets/combatant/ui/modules/clickgui/relations_workspace.js",
                "src/main/resources/assets/combatant/ui/modules/litematica",
                "src/main/resources/assets/combatant/ui/modules/schematic"}) {
            assertFalse(Files.exists(Path.of(removed)), removed + " must stay removed");
        }
        Path presentation = GUI_ROOT.resolve("presentation");
        for (String retained : new String[]{
                "SettingsGuiPalette.java", "GuiSound.java", "GuiHintOverlay.java", "ClickGuiSessionAdapter.java"}) {
            assertTrue(Files.exists(presentation.resolve(retained)), "missing neutral presentation utility " + retained);
        }
        List<String> violations = new ArrayList<>();
        for (String root : new String[]{
                "tools/registry-processor/src/main/java",
                "src/main/java",
                "src/dev/java"}) {
            Path base = Path.of(root);
            if (!Files.isDirectory(base)) continue;
            try (var walk = Files.walk(base)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(file);
                    if (source.contains("combatant.client.features.gui.legacy.")
                            || source.contains("ClickGuiRenderer")
                            || source.contains("ClickGuiEditorScreen")
                            || source.contains("ClickGuiPickerScreen")
                            || source.contains("ClickGuiScreen")
                            || source.contains("ClickGuiSectionManager")
                            || source.contains("ClickGuiSectionInfo")
                            || source.contains("EditableClickGuiTheme")
                            || source.contains("ThemeShockwaveRenderer")) {
                        violations.add(file.toString());
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "Legacy ClickGui presentation references remain: " + violations);
    }

    @Test
    void productionUiModuleScriptsHaveLiveHostsOrSharedHelpers() throws IOException {
        Path uiRoot = Path.of("src/main/resources/assets/combatant/ui");
        Path modules = uiRoot.resolve("modules");
        Pattern declared = Pattern.compile("@UiScriptAsset\\s*\\(\\s*\"combatant:([^\"]+)\"\\s*\\)");
        java.util.Set<String> referenced = new java.util.HashSet<>();
        for (String root : new String[]{
                "src/main/java",
                "src/dev/java"}) {
            Path base = Path.of(root);
            if (!Files.isDirectory(base)) continue;
            try (var walk = Files.walk(base)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                    Matcher matcher = declared.matcher(Files.readString(file));
                    while (matcher.find()) referenced.add(matcher.group(1));
                }
            }
        }
        List<Path> scripts;
        try (var walk = Files.walk(modules)) {
            scripts = walk.filter(p -> p.toString().endsWith(".js")).sorted().toList();
        }
        List<String> missingAssets = new ArrayList<>();
        for (String asset : referenced) {
            if (!Files.exists(uiRoot.resolve(asset + ".js"))) missingAssets.add(asset);
        }
        assertTrue(missingAssets.isEmpty(), () -> "Missing UI script assets: " + missingAssets);

        List<String> orphaned = new ArrayList<>();
        for (Path script : scripts) {
            String relative = uiRoot.relativize(script).toString().replace('\\', '/');
            String asset = relative.substring(0, relative.length() - 3);
            if (referenced.contains(asset)) continue;
            String fileName = script.getFileName().toString();
            boolean importedByHost = false;
            for (Path other : scripts) {
                if (other.equals(script)) continue;
                String otherSource = Files.readString(other);
                if (otherSource.contains("\"./" + fileName + "\"")
                        || otherSource.contains("\"/" + fileName + "\"")) {
                    importedByHost = true;
                    break;
                }
            }
            if (!importedByHost) orphaned.add(relative);
        }
        assertTrue(orphaned.isEmpty(), () -> "Orphaned production UI module scripts: " + orphaned);
    }

    @Test
    void visualPreviewConsumersUsePreviewDataWithoutScreenKnowledge() throws IOException {
        for (String path : new String[]{
                "src/main/java/combatant/client/features/module/modules/visuals/ViewModel.java",
                "src/main/java/combatant/client/features/module/modules/visuals/Chams.java"}) {
            String source = Files.readString(Path.of(path));
            assertFalse(source.contains("VisualPreviewRuntime"), path + " must not reference preview screen runtime");
            assertTrue(source.contains("VisualPreviewData"), path + " must consume preview data");
        }
    }

    @Test
    void moduleProducersStayOffGuiPresentationPackages() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String root : new String[]{
                "src/main/java/combatant/client/features/module/modules"}) {
            Path base = Path.of(root);
            if (!Files.isDirectory(base)) continue;
            try (var walk = Files.walk(base)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(file);
                    for (String forbidden : new String[]{
                            "combatant.client.features.gui.hud.gauges",
                            "combatant.client.features.gui.hud.actions.HudActionRegistry",
                            "combatant.client.features.gui.hud.actions.HudActionCatalog",
                            "combatant.client.features.gui.hud.draggable.impl.Itemizer",
                            "combatant.client.features.gui.preview.VisualPreviewRuntime",
                            "combatant.client.features.gui.hud.HudClimateSurface",
                            "combatant.client.features.gui.hud.HudRenderUtil",
                            "combatant.client.events.impl.RenderPrewarmCollectEvent"}) {
                        if (source.contains(forbidden)) violations.add(file + " references " + forbidden);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "Module producers retain GUI presentation dependencies: " + violations);
    }

    @Test
    void newWorkspaceHostUsesScriptAssetAndThinApplicationBridge() throws IOException {
        Path screen = Path.of(
                "src/main/java/combatant/client/features/gui/workspace/GuiWorkspaceScreen.java");
        String source = Files.readString(screen);
        assertTrue(source.contains("@UiScriptAsset(\"combatant:modules/clickgui/workspace\")"));
        assertTrue(source.contains("GuiWorkspaceController"));
        assertTrue(source.contains("GuiApplication"));
        assertFalse(source.contains("ClickGuiRenderer") || source.contains("SettingsImplementations"));
        assertFalse(source.contains("HudScriptLayouts"), "new workspace host must not depend on HUD script layouts");
        Path adapter = Path.of(
                "src/main/java/combatant/client/features/gui/presentation/ClickGuiSessionAdapter.java");
        String session = Files.readString(adapter);
        assertTrue(session.contains("GuiWorkspaceScreen"));
        assertFalse(session.contains("ClickGuiRenderer"));
        assertTrue(Files.isRegularFile(Path.of(
                "src/main/resources/assets/combatant/ui/modules/clickgui/workspace.js")));
    }

    private static String classDeclaration(String source, String simpleName) {
        Matcher matcher = Pattern.compile("(?s)public\\s+(?:final\\s+|abstract\\s+)*class\\s+"
                + Pattern.quote(simpleName) + "\\b[^\\{]*\\{").matcher(source);
        assertTrue(matcher.find(), "missing class declaration for " + simpleName);
        return matcher.group();
    }
}
