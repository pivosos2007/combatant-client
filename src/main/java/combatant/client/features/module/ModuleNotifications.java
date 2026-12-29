/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

@ClientService(requires = NotificationChannels.class)
public final class ModuleNotifications implements ClientServiceProvider {
    public ModuleNotifications() { }

    @Override
    public void start(OwnerScope owner) {
        owner.own(ModuleStateEvents.addListener((module, enabled) -> {
            if (!owner.isActive()) return;
            if (!module.isShownInModuleList()) return;
            NotificationMessage.Kind kind = ModuleStateEvents.isToggleSoundSuppressed()
                    ? NotificationMessage.Kind.SILENT_MODULE_STATE
                    : NotificationMessage.Kind.MODULE_STATE;
            NotificationMessage message = NotificationMessage.state(module.getClass(), kind, ModuleText.displayName(module), enabled);
            NotificationChannels.publish(ClientNotificationChannel.class, message);
        }));
    }
}
