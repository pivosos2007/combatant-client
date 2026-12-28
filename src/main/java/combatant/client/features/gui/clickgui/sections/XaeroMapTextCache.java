/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import combatant.client.features.gui.clickgui.settings.SettingI18n;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import net.minecraft.client.Minecraft;

/**
 * Generation-scoped translation cache shared by the map chrome. The render path asks for the
 * same labels every frame; caching keeps I18n lookups and fallback validation out of the loop
 * while still invalidating immediately when the active language changes.
 */
final class XaeroMapTextCache {
    @FunctionalInterface
    interface Translator {
        String translate(String key, String fallback);
    }

    static final int DEFAULT_CAPACITY = 256;

    private static String lastSelectedLanguage;
    private static long lastSettingLanguageGeneration = Long.MIN_VALUE;
    private static long combinedLanguageRevision;

    static long currentLanguageRevision() {
        long settingGeneration = SettingI18n.languageGeneration();
        String selected = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.getLanguageManager() != null) {
            selected = minecraft.getLanguageManager().getSelected();
        }
        if (settingGeneration != lastSettingLanguageGeneration
                || !Objects.equals(lastSelectedLanguage, selected)) {
            lastSettingLanguageGeneration = settingGeneration;
            lastSelectedLanguage = selected;
            combinedLanguageRevision++;
        }
        return combinedLanguageRevision;
    }

    private final LinkedHashMap<String, Entry> entries;
    private final LongSupplier generation;
    private final Translator translator;
    private final int capacity;
    private long cachedGeneration;
    private boolean generationInitialized;

    XaeroMapTextCache(LongSupplier generation, Translator translator) {
        this(generation, translator, DEFAULT_CAPACITY);
    }

    XaeroMapTextCache(LongSupplier generation, Translator translator, int capacity) {
        this.generation = generation != null ? generation : () -> 0L;
        this.translator = translator;
        this.capacity = Math.max(1, capacity);
        this.entries = new LinkedHashMap<>(Math.max(4, Math.min(64, this.capacity * 2)), 0.75f, true);
    }

    String tr(String key, String fallback) {
        if (key == null) return fallback == null ? "" : fallback;
        syncGeneration();
        Entry entry = entries.get(key);
        if (entry != null && entry.matches(fallback)) return entry.value;
        String resolved = translator != null ? translator.translate(key, fallback) : fallback;
        if (resolved == null) resolved = fallback == null ? "" : fallback;
        entries.put(key, new Entry(fallback, resolved));
        trim();
        return resolved;
    }

    long generation() {
        syncGeneration();
        return cachedGeneration;
    }

    int size() {
        return entries.size();
    }

    void clear() {
        entries.clear();
        generationInitialized = false;
    }

    private void syncGeneration() {
        long now = generation.getAsLong();
        if (!generationInitialized || now != cachedGeneration) {
            entries.clear();
            cachedGeneration = now;
            generationInitialized = true;
        }
    }

    private void trim() {
        if (entries.size() <= capacity) return;
        Iterator<Map.Entry<String, Entry>> iterator = entries.entrySet().iterator();
        while (entries.size() > capacity && iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
    }

    private static final class Entry {
        final String fallback;
        final String value;

        Entry(String fallback, String value) {
            this.fallback = fallback;
            this.value = value;
        }

        boolean matches(String candidate) {
            return fallback == null ? candidate == null : fallback.equals(candidate);
        }
    }
}
