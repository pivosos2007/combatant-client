/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import combatant.client.events.UsedImplicitly;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A public provider with a public no-argument constructor. */
@UsedImplicitly
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface ClientService {
    Class<? extends ClientServiceProvider>[] requires() default {};
}
