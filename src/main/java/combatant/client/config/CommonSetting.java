/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an ordinary setting declaration as carrying the given common i18n
 * keys. The value is one i18n key, or several keys/aliases for schemas that
 * span multiple common settings. This replaces the former
 * {@code CommonSettingSchema} hierarchy: the setting itself stays an ordinary
 * typed declaration and only its i18n key set is shared.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface CommonSetting {
    String[] value();
}
