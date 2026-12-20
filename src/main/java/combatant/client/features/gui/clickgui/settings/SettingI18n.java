/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import net.minecraft.client.resources.language.I18n;

import java.util.List;

/** Presentation-side translation readiness, preflight reporting and fallback lookup. */
public final class SettingI18n {
    private static final ThreadLocal<MissingI18nReporter> MISSING_REPORTER = new ThreadLocal<>();
    private static boolean langReady;
    private static long languageGeneration;

    private SettingI18n() { }

    static String resolveFirstTranslation(List<String> keys, boolean logIfMissing) {
        if (keys == null || keys.isEmpty()) return null;
        if (!ensureLangReady()) return null;

        String firstLoggable = null;
        for (String key : keys) {
            if (key == null || key.isBlank()) continue;
            boolean loggable = key.startsWith("setting.");
            if (loggable && firstLoggable == null) firstLoggable = key;
            String translated = I18n.get(key);
            if (translated.startsWith("Format error:")) {
                MissingI18nReporter reporter = MISSING_REPORTER.get();
                if (reporter != null) reporter.malformed(key);
                continue;
            }
            if (!translated.equals(key)) return translated;
        }
        if (logIfMissing && firstLoggable != null) {
            MissingI18nReporter reporter = MISSING_REPORTER.get();
            if (reporter != null) reporter.missing(keys);
        }
        return null;
    }

    private static boolean ensureLangReady() {
        if (langReady) return true;
        if (!I18n.get("setting.module.bind").equals("setting.module.bind")) {
            langReady = true;
        }
        return langReady;
    }

    public static boolean isLanguageReady() {
        return langReady;
    }

    public static boolean prepareI18nPreflightPass() {
        langReady = false;
        languageGeneration++;
        return ensureLangReady();
    }

    public static long languageGeneration() {
        return languageGeneration;
    }

    public static AutoCloseable captureMissingI18n(MissingI18nReporter reporter) {
        MissingI18nReporter previous = MISSING_REPORTER.get();
        if (reporter == null) MISSING_REPORTER.remove();
        else MISSING_REPORTER.set(reporter);
        return () -> {
            if (previous == null) MISSING_REPORTER.remove();
            else MISSING_REPORTER.set(previous);
        };
    }

    @FunctionalInterface
    public interface MissingI18nReporter {
        void missing(List<String> keyChain);

        default void malformed(String key) {
            if (key != null && !key.isBlank()) missing(List.of(key + " [format error]"));
        }
    }
}
