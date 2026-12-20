/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Immutable presentation/i18n metadata for one setting declaration. This is kept
 * outside the semantic {@link SettingDef} and {@link SettingOwner} contracts;
 * presentation resolves it from field annotations or an owner provider.
 */
public record SettingTextMetadata(List<String> commonKeys, boolean nameEnabled, boolean optionsEnabled) {

    public static final String COMMON_KEY_PREFIX = "setting.common.";
    public static final SettingTextMetadata DEFAULT = new SettingTextMetadata(List.of(), true, true);

    public SettingTextMetadata {
        List<String> normalized = new ArrayList<>();
        if (commonKeys != null) {
            for (String key : commonKeys) {
                String clean = normalizeCommonKey(key);
                if (clean != null && !normalized.contains(clean)) normalized.add(clean);
            }
        }
        commonKeys = List.copyOf(normalized);
    }

    public static SettingTextMetadata of(List<String> commonKeys, boolean nameEnabled, boolean optionsEnabled) {
        return new SettingTextMetadata(commonKeys, nameEnabled, optionsEnabled);
    }

    public static SettingTextMetadata common(String... keys) {
        return new SettingTextMetadata(keys == null ? List.of() : Arrays.asList(keys), true, true);
    }

    public static SettingTextMetadata i18n(boolean nameEnabled, boolean optionsEnabled) {
        return new SettingTextMetadata(List.of(), nameEnabled, optionsEnabled);
    }

    public static SettingTextMetadata untranslatedOptions() {
        return new SettingTextMetadata(List.of(), true, false);
    }

    private static String normalizeCommonKey(String key) {
        if (key == null) return null;
        String normalized = key.trim();
        if (normalized.startsWith(COMMON_KEY_PREFIX)) {
            normalized = normalized.substring(COMMON_KEY_PREFIX.length());
        }
        return normalized.isBlank() ? null : normalized;
    }

    public SettingTextMetadata withCommonKey(String key) {
        String normalized = normalizeCommonKey(key);
        if (normalized == null || commonKeys.contains(normalized)) return this;
        List<String> next = new ArrayList<>(commonKeys.size() + 1);
        next.addAll(commonKeys);
        next.add(normalized);
        return new SettingTextMetadata(next, nameEnabled, optionsEnabled);
    }

    public SettingTextMetadata withFlags(boolean name, boolean options) {
        return new SettingTextMetadata(commonKeys, name, options);
    }

    /** Combines annotation and provider metadata: common keys union, enablement flags must both allow i18n. */
    public SettingTextMetadata merge(SettingTextMetadata other) {
        if (other == null) return this;
        List<String> keys = new ArrayList<>(commonKeys);
        for (String key : other.commonKeys) {
            if (!keys.contains(key)) keys.add(key);
        }
        return new SettingTextMetadata(keys, nameEnabled && other.nameEnabled, optionsEnabled && other.optionsEnabled);
    }
}
