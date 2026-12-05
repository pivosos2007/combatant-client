/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.runtime.discovery.GeneratedClientIndex;
import java.util.Objects;

@ClientService
public final class NotificationChannels implements ClientServiceProvider {
    private static NotificationRegistry registry;

    public record Entry(Class<? extends NotificationChannelType> type,
                        NotificationChannelDefinition.Scope scope) { }

    @Override
    public void start(OwnerScope owner) {
        synchronized (NotificationChannels.class) {
            if (registry != null) throw new IllegalStateException("Notifications already active");
            NotificationRegistry next = owner.own(new NotificationRegistry());
            for (Entry entry : GeneratedClientIndex.notificationChannels()) {
                next.register(entry.type(), entry.scope());
            }
            owner.own(() -> {
                synchronized (NotificationChannels.class) { registry = null; }
            });
            registry = next;
        }
    }

    public static synchronized NotificationRegistry.Registration register(OwnerScope owner,
            Class<? extends NotificationChannelType> channel, NotificationChannelDefinition.Scope scope) {
        owner.requireOpen();
        if (registry == null) throw new IllegalStateException("Notifications are inactive");
        return owner.own(registry.register(channel, scope));
    }

    public static synchronized NotificationCollector create(Class<? extends NotificationChannelType> channel,
            OwnerScope owner, NotificationChannelDefinition policy) {
        if (registry == null) throw new IllegalStateException("Notifications are inactive");
        return registry.create(channel, owner, policy);
    }

    /** Publishes to every currently attached collector. A consumer attached later receives no replay. */
    public static synchronized boolean publish(Class<? extends NotificationChannelType> channel, NotificationMessage message) {
        return registry != null && registry.publish(channel, null, message);
    }

    public static synchronized boolean upsert(Class<? extends NotificationChannelType> channel, Enum<?> key,
                                               NotificationMessage message) {
        Objects.requireNonNull(key, "key");
        return registry != null && registry.publish(channel, key, message);
    }

    public static synchronized boolean remove(Class<? extends NotificationChannelType> channel, Class<?> source, Enum<?> key) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(key, "key");
        return registry != null && registry.remove(channel, source, key);
    }
}
