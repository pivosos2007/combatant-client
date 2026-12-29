/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.ConfigNameProvider;
import combatant.client.config.ConfigProfileAppliedOwner;
import combatant.client.config.JsonConfigObject;
import combatant.client.config.SettingDefProvider;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.SettingTranslationOwner;
import combatant.client.features.gui.hud.presentation.HudElementText;
import combatant.client.features.gui.hud.presentation.RenderableHudElement;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HudElementConfigViewTest {

    private static final class Probe extends AbstractHudElement {
        private Probe() {
            super("probe_element", "Probe", false);
            exposeEnabledSetting();
        }

        @Override
        public String getConfigName() {
            return "probe_element_config";
        }
    }

    private static Probe element() {
        return new Probe();
    }

    @Test
    void configViewDelegatesIdentityDeclarationsValuesAndProfileHook() {
        Probe element = new Probe();
        HudElementConfigView view = HudElementConfigView.of(element);
        assertTrue(view instanceof JsonConfigObject);
        assertTrue(view instanceof ConfigNameProvider);
        assertTrue(view instanceof SettingDefProvider);
        assertTrue(view instanceof ConfigProfileAppliedOwner);
        assertEquals("probe_element_config", view.getConfigName());
        assertEquals(element.getSettingDefs(), view.getSettingDefs());
        assertSame(element.getConfigValues().getFirst(), view.getConfigValues().getFirst());
        assertSame(element.enabledValue(), view.getConfigValues().getFirst());
        view.afterProfileApplied(false);
        assertFalse(element.isEnabled());
        assertTrue(view.getConfigValues().stream().anyMatch(value -> value == element.enabledValue()));
    }

    private static final class GlassProbe extends AbstractHudElement {
        private final HudGlassSettings glass = new HudGlassSettings("probe_glass", UiGlassOpticsSpec.LIQUID);

        private GlassProbe() {
            super("glass_probe", "Glass", false);
            registerGlassTextSource(glass);
        }

        @Override
        public String getConfigName() {
            return "glass_probe_config";
        }
    }

    @Test
    void settingOwnerAdapterExposesRegisteredGlassMetadataWithoutModelInterface() {
        GlassProbe element = new GlassProbe();
        HudElementSettingOwner owner = element.settingOwner();
        SettingTextMetadata metadata = owner.textMetadata(element.glass.values().getFirst());
        assertTrue(metadata != null && metadata.commonKeys().contains("hud_glass.customize"));
        assertEquals("setting.hud_element.glass_probe", owner.getTranslationKeyPrefix());
        assertSame(element, owner.settingModel());
    }

    @Test
    void renderableShellOwnsPreviewStateSeparateFromConfiguredEnabledValue() {
        Probe element = new Probe();
        assertTrue(element instanceof RenderableHudElement);
        assertFalse(element.isEnabled());

        element.setPreviewEnabled(true);
        assertTrue(element.isEnabled(), "preview visibility must not rewrite configured enabled state");
        assertFalse(element.enabledValue().get());

        element.setPreviewEnabled(false);
        assertFalse(element.isEnabled());

        element.setRuntimeEnabledTransient(true);
        assertTrue(element.isEnabled());
        assertTrue(element.enabledValue().get());
    }

    @Test
    void baseHudModelNoLongerImplementsConfigPersistenceOrPresentationInterfaces() {
        Class<?> type = BaseHudElement.class;
        assertThrows(NoSuchMethodException.class, () -> type.getDeclaredMethod("getTitle"));
        assertThrows(NoSuchMethodException.class, () -> type.getDeclaredMethod("getDescription"));
        Probe element = element();
        assertEquals("Probe", element.rawTitle());
        assertEquals("", element.rawDescription());
        assertEquals("Probe", HudElementText.title(element));
        assertEquals("", HudElementText.description(element));
        for (Class<?> contract : new Class<?>[]{JsonConfigObject.class, ConfigNameProvider.class,
                SettingDefProvider.class, ConfigProfileAppliedOwner.class, SettingOwner.class,
                SettingTranslationOwner.class, SettingTextMetadataProvider.class}) {
            assertTrue(!contract.isAssignableFrom(type), "BaseHudElement must not implement " + contract.getSimpleName());
        }
        var owner = element.settingOwner();
        assertEquals("probe_element", owner.name());
        assertEquals("setting.hud_element.probe_element", owner.getTranslationKeyPrefix());
        assertSame(element, owner.settingModel());
        assertTrue(owner instanceof SettingOwner);
        assertTrue(owner instanceof SettingTranslationOwner);
        assertTrue(owner instanceof SettingTextMetadataProvider);
    }
}
