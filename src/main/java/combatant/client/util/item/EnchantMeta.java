/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import net.minecraft.client.resources.language.I18n;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Presentation-independent metadata for a vanilla enchantment key.
 * Names are resolved against the current client language on each call; the
 * category is a caller-defined grouping label, not a registry constraint.
 *
 * @param key unqualified vanilla enchantment path, expected to be non-null
 * @param category grouping label, stored without validation
 */
public record EnchantMeta(
        String key,
        String category
) {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    /** @return translation key in the vanilla enchantment namespace */
    public String translationKey() {
        return "enchantment.minecraft." + key;
    }

    /**
     * Resolves the current translation, falling back to a space-separated,
     * capitalized form of the path for missing or blank translations.
     *
     * @return localized or fallback name, which may be empty
     */
    public String localizedName() {
        String translationKey = translationKey();
        String translated = I18n.get(translationKey);
        if (translated != null && !translated.isBlank() && !translationKey.equals(translated)) {
            return translated.trim();
        }
        return fallbackName();
    }

    /** @return a label of at most three Unicode code points in the current language */
    public String shortName() {
        return abbreviate(localizedName());
    }

    /**
     * Splits on non-letter/non-number Unicode characters. A single word retains
     * its first three code points and original case. Multiple words contribute
     * uppercase initials from words longer than two code points; if no such words
     * exist, all words are eligible. This is a length heuristic, not linguistic
     * stop-word detection.
     *
     * @param name display name, or null
     * @return at most three code points, empty if there are no eligible words
     */
    static String abbreviate(String name) {
        if (name == null || name.isBlank()) return "";

        Matcher words = WORD.matcher(name);
        if (!words.find()) return "";
        int firstStart = words.start();
        int firstEnd = words.end();
        int firstLength = name.codePointCount(firstStart, firstEnd);
        if (!words.find()) {
            return name.substring(firstStart,
                    name.offsetByCodePoints(firstStart, Math.min(3, firstLength)));
        }

        StringBuilder all = new StringBuilder(3);
        StringBuilder meaningful = new StringBuilder(3);
        int firstInitial = Character.toUpperCase(name.codePointAt(firstStart));
        all.appendCodePoint(firstInitial);
        if (firstLength > 2) meaningful.appendCodePoint(firstInitial);

        do {
            int start = words.start();
            int initial = Character.toUpperCase(name.codePointAt(start));
            if (all.codePointCount(0, all.length()) < 3) all.appendCodePoint(initial);
            if (name.codePointCount(start, words.end()) > 2) {
                meaningful.appendCodePoint(initial);
                if (meaningful.codePointCount(0, meaningful.length()) == 3) break;
            }
        } while (words.find());
        return (meaningful.isEmpty() ? all : meaningful).toString();
    }

    /** Builds a language-independent fallback from underscore-delimited path segments. */
    private String fallbackName() {
        String[] words = key.toLowerCase(Locale.ROOT).split("_");
        StringBuilder result = new StringBuilder(key.length() + 4);
        for (String word : words) {
            if (word.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            int first = word.codePointAt(0);
            result.appendCodePoint(Character.toUpperCase(first));
            result.append(word.substring(Character.charCount(first)));
        }
        return result.toString();
    }

}
