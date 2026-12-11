/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.runtime.OwnerScope;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Owner-thread action dispatch. Exact native IDs precede parameterized IDs.
 * Scoped registrations reserve their canonical action key, including its arguments.
 */
public final class UiActionRegistry {
    private final Object2ObjectOpenHashMap<String, Entry> actions = new Object2ObjectOpenHashMap<>();
    private IdentityHashMap<OwnerScope, RegistrationScope> scopes;
    private UiNode root;
    private boolean rootBound;
    private boolean dispatchSuspended;
    private long nextRegistration;
    private final Object captureIdentity = new Object();

    /** Binds node-originated dispatch to the owner's committed tree. Null retires all node targets. */
    public void bindRoot(UiNode root) {
        this.root = root;
        rootBound = true;
    }
    /** Reconciliation must not dispatch actions against provisional or retiring nodes. */
    public void setDispatchSuspended(boolean suspended) { dispatchSuspended = suspended; }

    public void register(String key, UiAction action) {
        if (key == null || key.isBlank() || action == null) return;
        if (scopes != null && !scopes.isEmpty()
                && (isScoped(actions.get(key))
                    || isScoped(actions.get(UiActionRef.parse(key).key())))) {
            throw new IllegalStateException("Scoped UI action already registered: " + key);
        }
        Entry existing = actions.get(key);
        if (existing != null) {
            // Legacy hosts refresh handlers during rendering. Keep the native slot alive until removal.
            existing.action = action;
        } else {
            actions.put(key, new Entry(++nextRegistration, null, null, null, action));
        }
    }

    public void unregister(String key) {
        if (key == null || key.isBlank()) return;
        if (!isScoped(actions.get(key))) actions.remove(key);
    }

    /**
     * One registration lifetime per document/component owner. Closing it releases all its handlers.
     * Reuse the scope during the owner's lifetime; the owner retains closed resource tokens until disposal.
     */
    public RegistrationScope scoped(OwnerScope owner) {
        Objects.requireNonNull(owner).requireOpen();
        if (scopes == null) scopes = new IdentityHashMap<>();
        else if (!scopes.isEmpty()) scopes.values().iterator().next().checkThread();
        RegistrationScope existing = scopes.get(owner);
        if (existing != null) return existing;
        RegistrationScope scope = owner.own(new RegistrationScope(this, owner));
        scopes.put(owner, scope);
        return scope;
    }

    public void clear() {
        if (scopes != null) {
            for (RegistrationScope scope : scopes.values()) scope.checkThread();
            for (RegistrationScope scope : scopes.values()) scope.detach();
            scopes = null;
        }
        actions.clear();
    }

    public boolean contains(String key) {
        return key != null && actions.containsKey(key);
    }

    /** Captures the resolved registration, without retaining its handler or owner. */
    public CapturedAction capture(String rawRef) {
        if (dispatchSuspended || rawRef == null || rawRef.isBlank()) return null;
        UiActionRef ref = UiActionRef.parse(rawRef);
        String key = ref.key();
        Entry entry = resolve(rawRef, key);
        if (!active(entry)) return null;
        return new CapturedAction(captureIdentity, rawRef, key, ref, entry.id);
    }

    /** Uses the cached resolution keys without parsing paths or running validators. */
    public boolean isCurrent(CapturedAction captured) {
        if (captured == null || captured.registry != captureIdentity) return false;
        Entry entry = resolve(captured.raw, captured.key);
        return entry != null && entry.id == captured.id && active(entry);
    }

    public boolean dispatchCaptured(CapturedAction captured, UiActionContext baseContext) {
        if (captured == null || captured.registry != captureIdentity) return false;
        Entry entry = resolve(captured.raw, captured.key);
        if (entry == null || entry.id != captured.id) return false;
        return dispatch(entry, captured.raw, captured.key, captured.ref, baseContext);
    }

    public boolean dispatch(String rawRef, UiActionContext baseContext) {
        if (rawRef == null || rawRef.isBlank()) return false;
        UiActionRef ref = UiActionRef.parse(rawRef);
        String key = ref.key();
        return dispatch(resolve(rawRef, key), rawRef, key, ref, baseContext);
    }

    private Entry resolve(String raw, String key) {
        Entry entry = actions.get(raw);
        return entry != null ? entry : actions.get(key);
    }

    private static boolean isScoped(Entry entry) { return entry != null && entry.scope != null; }

    private static boolean active(Entry entry) {
        if (entry == null) return false;
        if (entry.scope == null) return true;
        entry.scope.checkThread();
        OwnerScope owner = entry.scope.owner;
        return owner != null && owner.isActive();
    }

    private boolean dispatch(Entry entry, String raw, String key, UiActionRef ref, UiActionContext baseContext) {
        UiNode node = baseContext != null ? baseContext.node() : null;
        if (entry == null || !eligible(node)) return false;
        Object event = baseContext != null ? baseContext.event() : null;
        RegistrationScope scope = entry.scope;
        if (scope == null) return entry.action.run(new UiActionContext(node, ref, event));
        scope.checkThread();
        OwnerScope owner = scope.owner;
        if (owner == null || !owner.isActive()) return false;
        if (entry.eventType != null && !entry.eventType.isInstance(event)) return false;
        try {
            if (entry.validator != null && !entry.validator.test(ref)) return false;
            if (scope.owner != owner || !owner.isActive() || resolve(raw, key) != entry || !eligible(node)) return false;
            return entry.action.run(new UiActionContext(node, ref, event));
        } catch (RuntimeException failure) {
            owner.reportFailure("ui-action", failure);
            return false;
        }
    }

    private boolean eligible(UiNode node) {
        return !dispatchSuspended && (!rootBound || root != null && (node == null || node.isInputEligible(root)));
    }

    private static final class Entry {
        final long id;
        final RegistrationScope scope;
        final Class<?> eventType;
        final Predicate<UiActionRef> validator;
        UiAction action;

        Entry(long id, RegistrationScope scope, Class<?> eventType, Predicate<UiActionRef> validator, UiAction action) {
            this.id = id;
            this.scope = scope;
            this.eventType = eventType;
            this.validator = validator;
            this.action = action;
        }
    }

    /**
     * Owner-thread gesture identity. Invalid after scoped replacement, slot removal or registry clear.
     * Native handler refreshes keep the slot identity until removal. The input owner consumes the gesture.
     */
    public static final class CapturedAction {
        private final Object registry;
        private final String raw;
        private final String key;
        private final UiActionRef ref;
        private final long id;

        private CapturedAction(Object registry, String raw, String key, UiActionRef ref, long id) {
            this.registry = registry;
            this.raw = raw;
            this.key = key;
            this.ref = ref;
            this.id = id;
        }
    }

    @FunctionalInterface
    public interface TypedAction<E> {
        boolean run(UiActionContext context, E event);
    }

    /** Registrations are confined to the scope's owner thread; a closed scope cannot be reused. */
    public static final class RegistrationScope implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private UiActionRegistry registry;
        private OwnerScope owner;

        private RegistrationScope(UiActionRegistry registry, OwnerScope owner) {
            this.registry = registry;
            this.owner = owner;
        }

        public void register(String key, UiAction action) {
            put(key, null, null, Objects.requireNonNull(action));
        }

        /**
         * Rejects a missing/wrong event type or invalid argument before invoking the handler.
         * The validator runs synchronously on the owner thread and must not perform the action itself.
         */
        public <E> void registerTyped(String key, Class<E> eventType, Predicate<UiActionRef> validator,
                                      TypedAction<E> action) {
            Objects.requireNonNull(eventType);
            Objects.requireNonNull(validator);
            Objects.requireNonNull(action);
            put(key, eventType, validator, context -> action.run(context, eventType.cast(context.event())));
        }

        private void put(String key, Class<?> eventType, Predicate<UiActionRef> validator, UiAction action) {
            requireOpen();
            UiActionRef ref = UiActionRef.parse(key);
            if (ref.name().isBlank() || !ref.key().equals(key)) {
                throw new IllegalArgumentException("Canonical UI action key required: " + key);
            }
            // Native exact argument IDs cannot bypass the scoped validator.
            for (var registered : registry.actions.entrySet()) {
                if (UiActionRef.parse(registered.getKey()).key().equals(key)
                        && registered.getValue().scope != this) {
                    throw new IllegalStateException("UI action already registered: " + key);
                }
            }
            registry.actions.put(key, new Entry(++registry.nextRegistration, this, eventType, validator, action));
        }

        public void unregister(String key) {
            requireOpen();
            Entry entry = registry.actions.get(key);
            if (entry != null && entry.scope == this) {
                registry.actions.remove(key);
            }
        }

        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("UI action owner thread required");
        }

        private void requireOpen() {
            checkThread();
            if (registry == null) throw new IllegalStateException("UI action scope closed");
            owner.requireOpen();
        }

        private void detach() {
            registry = null;
            owner = null;
        }

        @Override public void close() {
            checkThread();
            if (registry == null) return;
            registry.actions.values().removeIf(entry -> entry.scope == this);
            registry.scopes.remove(owner);
            if (registry.scopes.isEmpty()) registry.scopes = null;
            detach();
        }
    }
}
