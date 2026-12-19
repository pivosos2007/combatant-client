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
    private static volatile NotificationRegistry registry;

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
    public static boolean publish(Class<? extends NotificationChannelType> channel, NotificationMessage message) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(message, "message");
        NotificationRegistry current = registry;
        return current != null && current.publish(channel, null, message);
    }

    public static boolean upsert(Class<? extends NotificationChannelType> channel, Enum<?> key,
                                 NotificationMessage message) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(message, "message");
        NotificationRegistry current = registry;
        return current != null && current.publish(channel, key, message);
    }

    public static boolean remove(Class<? extends NotificationChannelType> channel, Class<?> source, Enum<?> key) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(key, "key");
        NotificationRegistry current = registry;
        return current != null && current.remove(channel, source, key);
    }
}
