/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.util.List;
import java.util.Objects;
import net.minecraft.client.resources.language.I18n;

/**
 * Localizable, non-empty explanation for a setting restriction, refusal, or validation error.
 * A blank reason is never valid and cannot silently convert a refusal into permission.
 */
public record SettingReason(String key, List<Object> args, String literal) {

    public SettingReason {
        boolean hasKey = key != null && !key.isBlank();
        boolean hasLiteral = literal != null && !literal.isBlank();
        if (!hasKey && !hasLiteral) {
            throw new IllegalArgumentException("SettingReason requires a non-blank translation key or literal text");
        }
        key = hasKey ? key.trim() : "";
        literal = hasLiteral ? literal.trim() : "";
        args = args == null || args.isEmpty() ? List.of() : List.copyOf(args);
    }

    public static SettingReason key(String translationKey, Object... args) {
        Objects.requireNonNull(translationKey, "translationKey");
        return new SettingReason(translationKey, args == null ? List.of() : List.of(args), "");
    }

    public static SettingReason literal(String text) {
        Objects.requireNonNull(text, "text");
        return new SettingReason("", List.of(), text);
    }

    public static SettingReason evaluationFailed(long incidentId) {
        return key("setting.reason.evaluation_failed", incidentId);
    }

    public static SettingReason quarantined(long incidentId) {
        return key("setting.reason.quarantined", incidentId);
    }

    public static SettingReason invalidReasonProvider() {
        return key("setting.reason.missing_reason");
    }

    /** Resolves localized text when Minecraft i18n is active, falling back to literal text or key. */
    public String resolve() {
        if (!key.isEmpty()) {
            try {
                String translated = args.isEmpty() ? I18n.get(key) : I18n.get(key, args.toArray());
                if (translated != null && !translated.isBlank() && !translated.equals(key)) {
                    return translated;
                }
            } catch (Throwable ignored) {
                // Headless or early startup without Minecraft language tables.
            }
        }
        if (!literal.isEmpty()) {
            return literal;
        }
        return args.isEmpty() ? key : key + " " + args;
    }
}
