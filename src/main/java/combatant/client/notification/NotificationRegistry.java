/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import combatant.client.runtime.time.MonotonicClock;

/**
 * Thread-safe definition registry. A registration owns its created instances; closing either the
 * registration or registry closes those instances. Closing an instance releases its registry lease.
 * Discovery supplies definitions through register; this class does not scan or expose other instances.
 */
public final class NotificationRegistry implements AutoCloseable {
    private final Map<Class<? extends NotificationChannelType>, Registration> registrations = new HashMap<>();
    private boolean closed;

    public synchronized Registration register(Class<? extends NotificationChannelType> type, NotificationChannelDefinition.Scope scope) {
        if (closed) throw new IllegalStateException("Notification registry is closed");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(scope, "scope");
        if (registrations.containsKey(type)) {
            throw new IllegalArgumentException("Duplicate notification channel: " + type.getName());
        }
        Registration registration = new Registration(type, scope);
        registrations.put(type, registration);
        return registration;
    }

    public synchronized NotificationCollector create(Class<? extends NotificationChannelType> type, OwnerScope owner,
                                                     NotificationChannelDefinition policy) {
        return registration(type).create(owner, policy);
    }

    private Registration registration(Class<? extends NotificationChannelType> type) {
        Registration registration = registrations.get(type);
        if (registration == null) throw new IllegalArgumentException("Unknown notification channel: " + type.getName());
        return registration;
    }

    boolean publish(Class<? extends NotificationChannelType> type, Enum<?> key, NotificationMessage message) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(message, "message");
        if (message.lifetime() == NotificationMessage.Lifetime.UNTIL_REMOVED && key == null)
            throw new IllegalArgumentException("Persistent notifications require a typed key");
        List<NotificationCollector> targets;
        synchronized (this) {
            if (closed) return false;
            Set<NotificationCollector> instances = registration(type).instances;
            if (instances.isEmpty()) return false;
            targets = new ArrayList<>(instances);
        }
        boolean delivered = false;
        for (NotificationCollector collector : targets) {
            delivered |= collector.route(key, message);
        }
        return delivered;
    }

    boolean remove(Class<? extends NotificationChannelType> type, Class<?> source, Enum<?> key) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(source, "source");
        List<NotificationCollector> targets;
        synchronized (this) {
            if (closed) return false;
            Set<NotificationCollector> instances = registration(type).instances;
            if (instances.isEmpty()) return false;
            targets = new ArrayList<>(instances);
        }
        boolean removed = false;
        for (NotificationCollector collector : targets) {
            removed |= collector.removeRouted(source, key);
        }
        return removed;
    }

    private static void validateLifetime(NotificationChannelDefinition.Scope scope, OwnerScope.Lifetime lifetime) {
        boolean compatible = switch (scope) {
            case CLIENT -> true;
            case SESSION -> lifetime == OwnerScope.Lifetime.SESSION;
            case WORLD -> lifetime == OwnerScope.Lifetime.WORLD;
            case DOCUMENT -> lifetime == OwnerScope.Lifetime.DOCUMENT;
        };
        if (!compatible) throw new IllegalArgumentException("Incompatible notification owner lifetime: " + lifetime);
    }

    /** Invalidates handles for the selected scope while retaining definitions for the next scope. */
    public void reset(NotificationChannelDefinition.Scope scope) {
        Objects.requireNonNull(scope, "scope");
        ArrayList<NotificationCollector> instances = new ArrayList<>();
        synchronized (this) {
            for (Registration registration : registrations.values()) {
                if (registration.scope == scope) {
                    instances.addAll(registration.instances);
                    registration.instances.clear();
                }
            }
        }
        instances.forEach(NotificationCollector::close);
    }

    @Override
    public void close() {
        ArrayList<NotificationCollector> instances = new ArrayList<>();
        synchronized (this) {
            if (closed) return;
            closed = true;
            for (Registration registration : registrations.values()) {
                instances.addAll(registration.instances);
                registration.instances.clear();
                registration.closed = true;
            }
            registrations.clear();
        }
        instances.forEach(NotificationCollector::close);
    }

    public final class Registration implements AutoCloseable {
        private final Class<? extends NotificationChannelType> type;
        private final NotificationChannelDefinition.Scope scope;
        private final Set<NotificationCollector> instances = new HashSet<>();
        private boolean closed;

        private Registration(Class<? extends NotificationChannelType> type, NotificationChannelDefinition.Scope scope) {
            this.type = type;
            this.scope = scope;
        }

        public NotificationCollector create(OwnerScope owner, NotificationChannelDefinition policy) {
            owner.requireOpen();
            validateLifetime(scope, owner.lifetime());
            synchronized (NotificationRegistry.this) {
                if (closed) throw new IllegalStateException("Notification registration is closed");
                NotificationCollector collector = new NotificationCollector(policy, MonotonicClock::nowNanos, instance -> {
                    synchronized (NotificationRegistry.this) { instances.remove(instance); }
                });
                instances.add(collector);
                try {
                    return owner.own(collector);
                } catch (RuntimeException | Error ex) {
                    instances.remove(collector);
                    try {
                        collector.close();
                    } catch (Throwable cleanup) {
                        if (cleanup != ex) ex.addSuppressed(cleanup);
                    }
                    throw ex;
                }
            }
        }

        @Override
        public void close() {
            ArrayList<NotificationCollector> owned;
            synchronized (NotificationRegistry.this) {
                if (closed) return;
                closed = true;
                registrations.remove(type, this);
                owned = new ArrayList<>(instances);
                instances.clear();
            }
            owned.forEach(NotificationCollector::close);
        }
    }
}
