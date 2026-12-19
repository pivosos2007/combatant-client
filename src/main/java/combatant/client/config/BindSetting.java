/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.BindMode;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a {@code KeyBindValue} field as a bind setting declaration with the
 * given mode. Scanned by {@code Module.postInit} alongside
 * {@link SettingId}; replaces direct {@code action(...)} helper calls for
 * field-declared binds.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface BindSetting {
    BindMode mode() default BindMode.PRESS;
}
