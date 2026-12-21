/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.BindSetting;
import combatant.client.config.CommonSetting;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.SettingOwner;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.PickerMode;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModulePersistence;
import combatant.client.features.module.RuntimeControlModule;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleSettingsTest {

    @ModuleInfo(id = "test_module_presentation", displayName = "Test Module Presentation",
            category = ModuleCategory.MISC)
    private static final class PresentationModule extends Module {
        @CommonSetting("presentation.flag")
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("testPresentationFlag", false);
        @SettingId("probe_action") @BindSetting
        private final ActionBind action = new ActionBind(new KeyBindValue("probe_action", "NONE"), BindMode.PRESS);

        private PresentationModule() {
            super();
        }
    }

    @ModuleInfo(id = "test_module_runtime_control", displayName = "Test Runtime Control",
            category = ModuleCategory.MISC)
    private static final class RuntimeControlModuleFixture extends Module implements RuntimeControlModule {
        @SettingId("control_action") @BindSetting
        private final ActionBind action = new ActionBind(new KeyBindValue("control_action", "NONE"), BindMode.PRESS);

        @Override public void onRuntimeControlTick() { }
    }

    @ModuleInfo(id = "test_module_external_setting", displayName = "Test External Setting",
            category = ModuleCategory.MISC)
    private static final class ExternalSettingModule extends Module {
        private ExternalSettingModule(ItemIdSetValue external) {
            super();
            setting(SettingDef.textList("ignored_entities", external, PickerMode.ENTITIES));
        }
    }

    private static final class ExternalOwner implements SettingOwner {
        @Override public String name() { return "external"; }
        @Override public void saveConfig() { }
    }

    @Test
    void rowsAreProjectedFromSemanticDeclarationsAndStayStable() {
        PresentationModule module = new PresentationModule();
        try {
            List<Setting> rows = ModuleSettings.get(module);
            assertSame(rows, ModuleSettings.get(module), "presentation rows must stay stable for a module");
            assertEquals(3, rows.size());

            assertEquals(ActionBind.ExecutionPolicy.NORMAL, module.toggleBind().executionPolicy());
            assertEquals(ActionBind.ExecutionPolicy.NORMAL, module.action.executionPolicy());

            KeyBindSetting toggle = assertInstanceOf(KeyBindSetting.class, rows.get(0));
            assertSame(module.toggleBind(), toggle.bind());
            assertSame(module, toggle.getParent());
            assertSame(toggle, ModuleSettings.toggleBind(module));

            KeyBindSetting action = assertInstanceOf(KeyBindSetting.class, rows.get(1));
            assertEquals("probe_action", action.getName());
            assertSame(module.action, action.bind());
            assertSame(module, action.getParent());

            BooleanSetting flag = assertInstanceOf(BooleanSetting.class, rows.get(2));
            assertEquals("flag", flag.getName());
            assertSame(module, flag.getParent());
            assertTrue(flag.text().translationKeys().contains("setting.common.presentation.flag"),
                    "module field annotations must resolve into presentation text metadata");
            assertTrue(module.getSettingDefs().stream().anyMatch(def -> def.id().equals("flag")));
            assertTrue(module.getConfigValues().stream().anyMatch(value -> value.getName().equals("testPresentationFlag")));

            Object extensionOwner = new Object();
            BooleanValue extension = new BooleanValue("extension_flag", false);
            assertTrue(module.addExtensionSetting(extensionOwner, SettingDef.bool("extension", extension)));
            List<Setting> rebuilt = ModuleSettings.get(module);
            assertNotSame(rows, rebuilt, "declaration changes rebuild the projection");
            assertEquals(4, rebuilt.size());
            assertEquals("extension", rebuilt.get(3).getName());
            assertSame(module, extension.owner());
            assertSame(extension, module.getConfigValue("extension_flag"));

            assertEquals(1, module.removeExtensionSettings(extensionOwner));
            List<Setting> afterRemoval = ModuleSettings.get(module);
            assertNotSame(rebuilt, afterRemoval, "removal invalidates the projection");
            assertEquals(3, afterRemoval.size());
            assertFalse(afterRemoval.stream().anyMatch(setting -> "extension".equals(setting.getName())));
            assertNull(module.getConfigValue("extension_flag"));
            assertTrue(extension.disposed());
        } finally {
            for (ActionBind bind : module.getActionBinds()) bind.detach();
            module.toggleBind().detach();
        }
    }

    @Test
    void runtimeControlModuleActionsKeepRuntimeControlPolicy() {
        RuntimeControlModuleFixture module = new RuntimeControlModuleFixture();
        try {
            module.getActionBinds();
            assertEquals(ActionBind.ExecutionPolicy.RUNTIME_CONTROL, module.toggleBind().executionPolicy());
            assertEquals(ActionBind.ExecutionPolicy.RUNTIME_CONTROL, module.action.executionPolicy());
        } finally {
            for (ActionBind bind : module.getActionBinds()) bind.detach();
            module.toggleBind().detach();
        }
    }

    @Test
    void externallyOwnedSettingIsPresentedButNotPersistedByModule() {
        ItemIdSetValue external = new ItemIdSetValue("ignored_entities");
        ExternalOwner owner = new ExternalOwner();
        external.attachOwner(owner);
        ExternalSettingModule module = new ExternalSettingModule(external);
        try {
            assertTrue(module.getSettingDefs().stream().anyMatch(def -> def.value() == external));
            assertFalse(module.getConfigValues().stream().anyMatch(value -> value == external));
            Setting row = ModuleSettings.get(module).stream()
                    .filter(setting -> "ignored_entities".equals(setting.getName()))
                    .findFirst()
                    .orElseThrow();
            assertSame(external, row.getConfigValue());
            assertSame(module, row.getParent(), "i18n context belongs to the presenting owner");
            assertSame(owner, external.owner(), "model ownership belongs to the persisted owner");
        } finally {
            module.toggleBind().detach();
        }
    }

    @Test
    void legacyMapMigrationUsesSemanticModelValuesWithoutPresentationRows() {
        PresentationModule module = new PresentationModule();
        try {
            ModulePersistence.applyLegacySettings(module, Map.of(
                    "flag", true,
                    "bind", "R",
                    "probe_action", "V"
            ));
            assertEquals(Boolean.TRUE, module.getConfigValue("testPresentationFlag").get());
            assertEquals("R", module.toggleBind().serialized());
            assertEquals("V", module.action.serialized());
        } finally {
            for (ActionBind bind : module.getActionBinds()) bind.detach();
            module.toggleBind().detach();
        }
    }

    @Test
    void coreModuleAndFailureIsolationDoNotExposePresentationTypes() {
        for (Field field : Module.class.getDeclaredFields()) {
            assertFalse(field.getType().getName().startsWith("combatant.client.features.gui."), field.toString());
        }
        for (Method method : Module.class.getDeclaredMethods()) {
            assertFalse(method.getReturnType().getName().startsWith("combatant.client.features.gui."), method.toString());
            for (Class<?> parameter : method.getParameterTypes()) {
                assertFalse(parameter.getName().startsWith("combatant.client.features.gui."), method.toString());
            }
        }
        for (Method method : FailureIsolation.class.getDeclaredMethods()) {
            assertFalse(method.getReturnType().getName().startsWith("combatant.client.features.gui."), method.toString());
            for (Class<?> parameter : method.getParameterTypes()) {
                assertFalse(parameter.getName().startsWith("combatant.client.features.gui."), method.toString());
            }
        }
    }

    @Test
    void coreModuleManagerConfigAndProfileBodiesHaveNoPresentationReferences() throws IOException {
        List<Path> sources = new ArrayList<>();
        Path moduleRoot = Path.of("src/main/java/combatant/client/features/module");
        try (Stream<Path> files = Files.list(moduleRoot)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(sources::add);
        }
        Path configRoot = Path.of("src/main/java/combatant/client/config");
        try (Stream<Path> files = Files.walk(configRoot)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(sources::add);
        }
        Path eventsRoot = Path.of("src/main/java/combatant/client/events");
        try (Stream<Path> files = Files.walk(eventsRoot)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(sources::add);
        }
        Path combatUtilRoot = Path.of("src/main/java/combatant/client/util/combat");
        try (Stream<Path> files = Files.walk(combatUtilRoot)) {
            files.filter(path -> path.toString().endsWith(".java")).forEach(sources::add);
        }
        sources.add(Path.of("src/main/java/combatant/client/runtime/error/FailureIsolation.java"));

        assertTrue(sources.stream().anyMatch(path -> path.getFileName().toString().equals("ModuleManager.java")));
        assertTrue(sources.stream().anyMatch(path -> path.getFileName().toString().equals("ConfigProfileApplier.java")));
        assertTrue(sources.stream().anyMatch(path -> path.getFileName().toString().equals("ConfigSerializer.java")));
        assertTrue(sources.stream().anyMatch(path -> path.getFileName().toString().equals("WorldChangeEvent.java")));
        assertTrue(sources.stream().anyMatch(path -> path.getFileName().toString().equals("AttackUtil.java")));
        for (Path source : sources) {
            String code = stripJavaComments(Files.readString(source, StandardCharsets.UTF_8));
            assertFalse(code.contains("combatant.client.features.gui") || code.contains("features.gui")
                            || code.contains("features/gui"),
                    "Core body or fully-qualified name references presentation: " + source);
        }
    }

    /** Removes comments while retaining string/char literals so FQN mentions stay visible to the scan. */
    private static String stripJavaComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        boolean lineComment = false;
        boolean blockComment = false;
        boolean string = false;
        boolean character = false;
        boolean escaped = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (lineComment) {
                if (c == '\n' || c == '\r') {
                    lineComment = false;
                    out.append(c);
                }
                continue;
            }
            if (blockComment) {
                if (c == '*' && next == '/') {
                    blockComment = false;
                    i++;
                } else if (c == '\n' || c == '\r') {
                    out.append(c);
                }
                continue;
            }
            if (string) {
                out.append(c);
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') string = false;
                continue;
            }
            if (character) {
                out.append(c);
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '\'') character = false;
                continue;
            }
            if (c == '/' && next == '/') {
                lineComment = true;
                i++;
            } else if (c == '/' && next == '*') {
                blockComment = true;
                i++;
            } else if (c == '"') {
                string = true;
                out.append(c);
            } else if (c == '\'') {
                character = true;
                out.append(c);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
