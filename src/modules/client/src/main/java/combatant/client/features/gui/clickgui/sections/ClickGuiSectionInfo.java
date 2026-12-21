/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.sections;

import combatant.client.events.UsedImplicitly;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// TODO: Keep stable section identity, localized title and navigation metadata separate from screen geometry and implementation.
/** Declares a built-in ClickGUI section discovered automatically at runtime. */
@UsedImplicitly
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ClickGuiSectionInfo {
    String id();

    String label();

    int order() default 0;

    String[] requiredMods() default {};
}
