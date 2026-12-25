/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.events.UsedImplicitly;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@UsedImplicitly
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface NotificationChannel {
    NotificationChannelDefinition.Scope scope();
}
