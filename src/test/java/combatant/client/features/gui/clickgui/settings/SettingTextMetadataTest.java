/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.CommonSetting;
import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SettingTextMetadataTest {

    private static final class AnnotatedOwner implements SettingOwner {
        @CommonSetting({"render.scale", "setting.common.scale_alias"})
        private final BooleanValue annotated = new BooleanValue("annotated_flag", false);
        @DisableSettingI18n(name = false, options = true)
        private final BooleanValue rawOptions = new BooleanValue("raw_options", false);

        @Override public String name() { return "annotated"; }
        @Override public void saveConfig() { }
    }

    private static final class ProviderOwner implements SettingOwner, SettingTextMetadataProvider {
        private final BooleanValue dynamic = new BooleanValue("provider_flag", false);
        @CommonSetting("annotation.key")
        private final BooleanValue merged = new BooleanValue("merged_flag", false);

        @Override public String name() { return "provider"; }
        @Override public void saveConfig() { }

        @Override
        public SettingTextMetadata textMetadata(ConfigValue<?> value) {
            if (value == dynamic) return SettingTextMetadata.common("provider.key");
            if (value == merged) return SettingTextMetadata.untranslatedOptions();
            return null;
        }
    }

    private static final class PrefixOwner implements SettingOwner, SettingTranslationOwner {
        private final BooleanValue value = new BooleanValue("hud_option", false);

        @Override public String name() { return "hud_owner"; }
        @Override public void saveConfig() { }
        @Override public String getTranslationKeyPrefix() { return "setting.hud_custom"; }
    }

    @Test
    void presentationMetadataIsResolvedOutsideModelContracts() throws Exception {
        AnnotatedOwner owner = new AnnotatedOwner();
        SettingDef def = SettingDef.bool("annotated", owner.annotated);
        Setting setting = SettingFactory.fromDef(owner, def);

        SettingTextMetadata metadata = setting.text().metadata();
        assertEquals(List.of("render.scale", "scale_alias"), metadata.commonKeys());
        assertTrue(metadata.nameEnabled());
        assertTrue(metadata.optionsEnabled());
        List<String> keys = setting.text().translationKeys();
        assertTrue(keys.contains("setting.annotated.annotated"));
        assertTrue(keys.contains("setting.common.render.scale"));
        assertTrue(keys.contains("setting.common.scale_alias"));
        assertTrue(keys.contains("setting.common.annotated"));

        Setting rawOptions = SettingFactory.fromDef(owner, SettingDef.bool("raw_options", owner.rawOptions));
        assertTrue(rawOptions.text().isNameI18nEnabled());
        assertFalse(rawOptions.text().isOptionsI18nEnabled());
        assertEquals("raw_option_id", rawOptions.text().optionDisplayName("raw_option_id"));

        for (Method method : SettingOwner.class.getDeclaredMethods()) {
            assertFalse(method.getName().equals("getTranslationKeyPrefix"),
                    "SettingOwner must not own translation metadata");
        }
        for (Method method : SettingDef.class.getDeclaredMethods()) {
            assertFalse(method.getName().toLowerCase(java.util.Locale.ROOT).contains("i18n"),
                    "SettingDef must stay semantic only: " + method.getName());
            assertFalse(method.getName().equals("common"), "SettingDef must not carry common i18n keys");
        }
    }

    @Test
    void providerMetadataMergesWithAnnotationsAndPresentationPrefixOverridesDefault() {
        ProviderOwner owner = new ProviderOwner();
        Setting dynamic = SettingFactory.fromDef(owner, SettingDef.bool("provider_flag", owner.dynamic));
        assertTrue(dynamic.text().translationKeys().contains("setting.provider.provider_flag"));
        assertTrue(dynamic.text().translationKeys().contains("setting.common.provider.key"));

        Setting merged = SettingFactory.fromDef(owner, SettingDef.bool("merged_flag", owner.merged));
        assertEquals(List.of("annotation.key"), merged.text().metadata().commonKeys());
        assertFalse(merged.text().isOptionsI18nEnabled());
        assertTrue(merged.text().isNameI18nEnabled());

        PrefixOwner prefixOwner = new PrefixOwner();
        Setting hud = SettingFactory.fromDef(prefixOwner, SettingDef.bool("hud_option", prefixOwner.value));
        assertTrue(hud.text().translationKeys().contains("setting.hud_custom.hud_option"));

        Setting explicit = new BooleanSetting("raw", new BooleanValue("raw_flag", false));
        explicit.text().setI18nEnabled(false, false);
        explicit.setParent(prefixOwner);
        assertFalse(explicit.text().isNameI18nEnabled());
        assertFalse(explicit.text().isOptionsI18nEnabled());
        assertEquals("setting.hud_custom.raw", explicit.text().translationKeys().get(0));
    }
}
