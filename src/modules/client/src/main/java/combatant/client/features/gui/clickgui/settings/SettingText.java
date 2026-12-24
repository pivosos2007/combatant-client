/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.ConfigLang;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.values.ConfigValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Presentation-owned text metadata and label resolution for one setting row.
 * Translation keys, common-key fallbacks and display-name caches live here rather
 * than on the semantic model or the rendering widget contract.
 */
public final class SettingText {
    private final String name;
    private final ConfigValue<?> model;
    private final Map<String, String> cachedOptionDisplayNames = new HashMap<>();
    private String translationId;
    private String translationPrefix;
    private String fixedTranslationKey;
    private SettingTextMetadata metadata = SettingTextMetadata.DEFAULT;
    private boolean explicitMetadata;
    private Supplier<String> displayNameOverride;
    private Function<String, String> optionLabelOverride;
    private String cachedDisplayName;
    private long cachedDisplayNameGeneration = -1L;
    private long cachedOptionNamesGeneration = -1L;
    private String cachedTranslationKey;
    private String cachedTranslationPrefix;

    SettingText(String name, ConfigValue<?> model) {
        this.name = name;
        this.model = model;
        this.translationId = defaultTranslationId(name);
    }

    private static String defaultTranslationId(String name) {
        if (name == null || name.isBlank()) return name;
        return name.replace(" ", "_");
    }

    public String name() {
        return name;
    }

    public SettingTextMetadata metadata() {
        return metadata;
    }

    public boolean isNameI18nEnabled() {
        return metadata.nameEnabled();
    }

    public boolean isOptionsI18nEnabled() {
        return metadata.optionsEnabled();
    }

    public void setI18nEnabled(boolean nameEnabled, boolean optionsEnabled) {
        metadata = metadata.withFlags(nameEnabled, optionsEnabled);
        explicitMetadata = true;
        invalidateCaches();
    }

    public void setMetadata(SettingTextMetadata metadata) {
        this.metadata = metadata == null ? SettingTextMetadata.DEFAULT : metadata;
        explicitMetadata = true;
        invalidateCaches();
    }

    void applyResolvedMetadata(SettingTextMetadata resolved) {
        if (explicitMetadata) return;
        SettingTextMetadata next = resolved == null ? SettingTextMetadata.DEFAULT : resolved;
        if (!next.equals(metadata)) {
            metadata = next;
            invalidateCaches();
        }
    }

    void attachOwner(SettingOwner owner) {
        String prefix = SettingTextResolver.translationPrefix(owner);
        if (prefix == null ? translationPrefix != null : !prefix.equals(translationPrefix)) {
            translationPrefix = prefix;
            invalidateCaches();
        }
    }

    public void setTranslationId(String id) {
        if (id != null && !id.isBlank() && !id.equals(translationId)) {
            translationId = id;
            invalidateCaches();
        }
    }

    public void setFixedTranslationKey(String key) {
        if (key != null && !key.isBlank() && !key.equals(fixedTranslationKey)) {
            fixedTranslationKey = key;
            invalidateCaches();
        }
    }

    public void setDisplayNameOverride(Supplier<String> override) {
        displayNameOverride = override;
        invalidateCaches();
    }

    public void setOptionLabelOverride(Function<String, String> override) {
        optionLabelOverride = override;
        invalidateCaches();
    }

    public String getTranslationKey() {
        if (fixedTranslationKey != null) return fixedTranslationKey;
        if (translationPrefix == null) return null;
        if (cachedTranslationKey != null && translationPrefix.equals(cachedTranslationPrefix)) {
            return cachedTranslationKey;
        }
        String id = translationId;
        if (translationPrefix.isBlank() || id == null || id.isBlank()) return null;
        cachedTranslationPrefix = translationPrefix;
        cachedTranslationKey = translationPrefix + "." + id;
        return cachedTranslationKey;
    }

    public List<String> translationKeys() {
        ArrayList<String> keys = new ArrayList<>(4);
        String local = getTranslationKey();
        if (local != null && !local.isBlank()) {
            keys.add(local);
            String legacyId = name == null ? "" : name.toLowerCase(Locale.ROOT).replace(" ", "_");
            if (translationPrefix != null && !legacyId.isBlank()) {
                String legacy = translationPrefix + "." + legacyId;
                if (!legacy.equals(local)) keys.add(legacy);
            }
        }
        for (String commonI18nKey : metadata.commonKeys()) {
            if (commonI18nKey != null && !commonI18nKey.isBlank()) {
                keys.add(SettingTextMetadata.COMMON_KEY_PREFIX + commonI18nKey);
            }
        }
        if (translationId != null && !translationId.isBlank()) {
            keys.add(SettingTextMetadata.COMMON_KEY_PREFIX + translationId);
        }
        return keys;
    }

    public List<String> optionTranslationKeys(String optionId) {
        ArrayList<String> optionKeys = new ArrayList<>();
        if (optionId == null || optionId.isBlank()) return optionKeys;
        ArrayList<String> variants = optionIdVariants(optionId);
        for (String base : translationKeys()) {
            if (base == null || base.isBlank()) continue;
            for (String variant : variants) addOptionKey(optionKeys, base, variant);
        }
        return optionKeys;
    }

    public String displayName() {
        if (displayNameOverride != null) return displayNameOverride.get();
        if (SettingI18n.isLanguageReady() && cachedDisplayName != null
                && cachedDisplayNameGeneration == SettingI18n.languageGeneration()) {
            return cachedDisplayName;
        }
        if (metadata.nameEnabled()) {
            String translated = SettingI18n.resolveFirstTranslation(translationKeys(), true);
            if (translated != null) {
                if (SettingI18n.isLanguageReady()) {
                    cachedDisplayName = translated;
                    cachedDisplayNameGeneration = SettingI18n.languageGeneration();
                }
                return translated;
            }
        }
        if (model != null) {
            String fallback = ConfigLang.getName(model);
            if (fallback != null && !fallback.isBlank() && !fallback.equals(model.getName())) {
                if (SettingI18n.isLanguageReady()) {
                    cachedDisplayName = fallback;
                    cachedDisplayNameGeneration = SettingI18n.languageGeneration();
                }
                return fallback;
            }
        }
        if (SettingI18n.isLanguageReady()) {
            cachedDisplayName = name;
            cachedDisplayNameGeneration = SettingI18n.languageGeneration();
        }
        return name;
    }

    public String optionDisplayName(String optionId) {
        if (optionId == null || optionId.isBlank()) return optionId;
        if (optionLabelOverride != null) {
            String label = optionLabelOverride.apply(optionId);
            if (label != null) return label;
        }
        if (!metadata.optionsEnabled()) return optionId;
        if (SettingI18n.isLanguageReady()) {
            ensureOptionCacheGeneration();
            String cached = cachedOptionDisplayNames.get(optionId);
            if (cached != null) return cached;
        }
        String translated = SettingI18n.resolveFirstTranslation(optionTranslationKeys(optionId), true);
        String resolved = translated != null ? translated : optionId;
        if (SettingI18n.isLanguageReady()) {
            ensureOptionCacheGeneration();
            cachedOptionDisplayNames.put(optionId, resolved);
        }
        return resolved;
    }

    public void preflightI18n() {
        if (!metadata.nameEnabled()) return;
        SettingI18n.resolveFirstTranslation(translationKeys(), true);
    }

    public void preflightOptionI18n(String optionId) {
        if (!metadata.optionsEnabled()) return;
        if (optionId == null || optionId.isBlank()) return;
        SettingI18n.resolveFirstTranslation(optionTranslationKeys(optionId), true);
    }

    private void ensureOptionCacheGeneration() {
        if (cachedOptionNamesGeneration != SettingI18n.languageGeneration()) {
            cachedOptionDisplayNames.clear();
            cachedOptionNamesGeneration = SettingI18n.languageGeneration();
        }
    }

    private static ArrayList<String> optionIdVariants(String optionId) {
        ArrayList<String> variants = new ArrayList<>();
        addVariant(variants, optionId);
        String lower = optionId.toLowerCase(Locale.ROOT);
        addVariant(variants, lower);
        addNormalizedOptionVariants(variants, lower);
        addVariant(variants, optionId.toUpperCase(Locale.ROOT));
        if (!lower.isEmpty()) {
            addVariant(variants, Character.toUpperCase(lower.charAt(0)) + lower.substring(1));
        }
        return variants;
    }

    private static void addNormalizedOptionVariants(ArrayList<String> variants, String lower) {
        if (lower == null || lower.isBlank()) return;
        String normalized = lower.trim().replace('-', '_').replace(' ', '_');
        while (normalized.contains("__")) normalized = normalized.replace("__", "_");
        normalized = stripEdgeUnderscores(normalized);
        addVariant(variants, normalized);
        addVariant(variants, normalized.replace("_", ""));
    }

    private static String stripEdgeUnderscores(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '_') start++;
        while (end > start && value.charAt(end - 1) == '_') end--;
        return start == 0 && end == value.length() ? value : value.substring(start, end);
    }

    private static void addVariant(ArrayList<String> variants, String value) {
        if (value != null && !value.isBlank() && !variants.contains(value)) variants.add(value);
    }

    private static void addOptionKey(ArrayList<String> keys, String base, String optionId) {
        String key = base + ".option." + optionId;
        if (!keys.contains(key)) keys.add(key);
    }

    private void invalidateCaches() {
        cachedDisplayName = null;
        cachedDisplayNameGeneration = -1L;
        cachedOptionNamesGeneration = -1L;
        cachedTranslationKey = null;
        cachedTranslationPrefix = null;
        cachedOptionDisplayNames.clear();
    }
}
