/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import net.minecraft.client.resources.language.I18n;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ConfigValue;

public enum ConfigLang {
    ;

    public static String getName(ConfigValue<?> v) {
        String key = "config." + v.getName() + ".name";
        return translateOrFallback(key, v.getName());
    }

    public static String getDesc(ConfigValue<?> v) {
        String key = "config." + v.getName() + ".desc";
        return translateOrFallback(key, "");
    }

    /** Localizes a typed reason using its stable key and arguments; falls back to the key itself. */
    public static String localizeReason(Reason reason) {
        if (reason == null) return "";
        String code = reason.code();
        try {
            String formatted = reason.args().isEmpty()
                    ? I18n.get(code)
                    : I18n.get(code, reason.args().toArray());
            if (formatted != null && !formatted.isBlank()
                    && !formatted.equals(code) && !formatted.startsWith("Format error:")) {
                return formatted.trim();
            }
        } catch (RuntimeException ignored) {
            // Headless unit test environments without initialized Minecraft I18n fall back to the reason code.
        }
        return code;
    }

    private static String translateOrFallback(String key, String fallback) {
        String translated = I18n.get(key);
        return translated.equals(key) ? fallback : translated;
    }
}
