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
 * Marks a {@code ConfigValue} field as a module setting declaration.
 * {@code Module.postInit} scans annotated fields and derives the
 * {@link SettingDef} from the value type, so ordinary direct field
 * declarations replace the former helper-call families. An empty value derives the id from the config value name
 * via the module owner-prefix stripping rule.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface SettingId {
    String value() default "";
}
