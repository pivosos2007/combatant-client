/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.CommonSetting;
import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.ConfigValue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Resolves presentation text metadata from static field annotations or an owner's
 * dynamic provider. The annotated-field index is computed once per owner class.
 */
public final class SettingTextResolver {
    private record AnnotatedField(Field field, SettingTextMetadata metadata) { }

    private static final ClassValue<List<AnnotatedField>> ANNOTATED_FIELDS = new ClassValue<>() {
        @Override
        protected List<AnnotatedField> computeValue(Class<?> type) {
            List<Class<?>> hierarchy = new ArrayList<>();
            for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
                hierarchy.add(current);
            }
            Collections.reverse(hierarchy);
            List<AnnotatedField> fields = new ArrayList<>();
            for (Class<?> current : hierarchy) {
                for (Field field : current.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    if (!ConfigValue.class.isAssignableFrom(field.getType())) continue;
                    CommonSetting common = field.getAnnotation(CommonSetting.class);
                    DisableSettingI18n disabled = field.getAnnotation(DisableSettingI18n.class);
                    if (common == null && disabled == null) continue;
                    List<String> keys = common == null ? List.of() : Arrays.asList(common.value());
                    boolean nameEnabled = disabled == null || !disabled.name();
                    boolean optionsEnabled = disabled == null || !disabled.options();
                    fields.add(new AnnotatedField(field, SettingTextMetadata.of(keys, nameEnabled, optionsEnabled)));
                }
            }
            return List.copyOf(fields);
        }
    };

    private SettingTextResolver() { }

    public static SettingTextMetadata metadataFor(SettingOwner owner, ConfigValue<?> value) {
        if (owner == null || value == null) return SettingTextMetadata.DEFAULT;
        SettingTextMetadata annotated = annotatedMetadata(owner, value);
        SettingTextMetadata supplied = null;
        if (owner instanceof SettingTextMetadataProvider provider) {
            supplied = provider.textMetadata(value);
        }
        if (annotated == null) return supplied == null ? SettingTextMetadata.DEFAULT : supplied;
        return supplied == null ? annotated : annotated.merge(supplied);
    }

    private static SettingTextMetadata annotatedMetadata(SettingOwner owner, ConfigValue<?> value) {
        for (AnnotatedField entry : ANNOTATED_FIELDS.get(owner.getClass())) {
            try {
                if (!entry.field().canAccess(owner)) entry.field().setAccessible(true);
                if (entry.field().get(owner) == value) return entry.metadata();
            } catch (IllegalAccessException | RuntimeException failure) {
                throw new IllegalStateException("Failed to resolve setting text annotations on "
                        + owner.getClass().getName() + "." + entry.field().getName(), failure);
            }
        }
        return null;
    }

    public static String translationPrefix(SettingOwner owner) {
        if (owner == null) return null;
        if (owner instanceof SettingTranslationOwner translationOwner) {
            return translationOwner.getTranslationKeyPrefix();
        }
        String name = owner.name();
        return name == null || name.isBlank() ? null : "setting." + name;
    }
}
