/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeState;
import combatant.client.runtime.error.FailureBoundary;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Indexed client-lifetime registrations; a failed startup rolls back all registrations. */
public final class ClientServices {
    private ClientServices() { }
    private static OwnerScope root;

    public record Entry<T extends ClientServiceProvider>(Class<T> type,
                        List<Class<? extends ClientServiceProvider>> requires,
                        Supplier<T> factory) {
        public Entry { requires = List.copyOf(requires); }
    }

    public static void start() {
        if (root != null) return;
        OwnerScope candidate = new OwnerScope(ClientServices.class, OwnerScope.Lifetime.CLIENT,
                () -> ClientRuntime.state() == ClientRuntimeState.ACTIVE || ClientRuntime.state() == ClientRuntimeState.BOOTING);
        try {
            Map<Class<? extends ClientServiceProvider>, Entry<?>> factories = new LinkedHashMap<>();
            for (Entry<?> entry : GeneratedClientIndex.services()) {
                if (factories.putIfAbsent(entry.type(), entry) != null)
                    throw new IllegalStateException("Duplicate service: " + entry.type().getName());
            }
            Set<Class<? extends ClientServiceProvider>> started = new HashSet<>();
            Set<Class<? extends ClientServiceProvider>> visiting = new HashSet<>();
            for (var type : factories.keySet()) start(type, factories, started, visiting, candidate);
            root = candidate;
        } catch (Throwable ex) {
            try { candidate.close(); } catch (RuntimeException cleanup) { ex.addSuppressed(cleanup); }
            throw FailureBoundary.propagate(ex);
        }
    }

    public static void stop() {
        OwnerScope old = root;
        root = null;
        if (old != null) old.close();
    }

    private static void start(Class<? extends ClientServiceProvider> type,
                              Map<Class<? extends ClientServiceProvider>, Entry<?>> factories,
                              Set<Class<? extends ClientServiceProvider>> started,
                              Set<Class<? extends ClientServiceProvider>> visiting, OwnerScope parent) {
        if (started.contains(type)) return;
        Entry<?> entry = factories.get(type);
        if (entry == null) throw new IllegalStateException("Missing required service: " + type.getName());
        if (!visiting.add(type)) throw new IllegalStateException("Service dependency cycle: " + type.getName());
        for (var dependency : entry.requires()) start(dependency, factories, started, visiting, parent);
        OwnerScope owner = parent.own(new OwnerScope(entry.type(), OwnerScope.Lifetime.CLIENT, parent::isActive));
        entry.factory().get().start(owner);
        visiting.remove(type);
        started.add(type);
    }
}
