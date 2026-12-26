/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlLifecycle;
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
    private static final String MOUNTED_NAMESPACE = "@mounted";
    private static final String MOUNTED_STORAGE = "@mounted$";
    private static final int MAX_COMPONENT_HOPS = 255;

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
        String canonical = UiActionRef.parse(key).key();
        if (reserved(canonical)) throw new IllegalArgumentException("Reserved mounted action namespace");
        if (scopes != null && !scopes.isEmpty()
                && (isScoped(actions.get(key)) || isScoped(actions.get(canonical)))) {
            throw new IllegalStateException("Scoped UI action already registered: " + key);
        }
        Entry existing = actions.get(key);
        if (existing != null) {
            // Legacy hosts refresh handlers during rendering. Keep the native slot alive until removal.
            existing.action = action;
        } else {
            actions.put(key, new Entry(++nextRegistration, null, null, null, action, null));
        }
    }

    public void unregister(String key) {
        if (key == null || key.isBlank()) return;
        if (reserved(UiActionRef.parse(key).key())) throw new IllegalArgumentException("Reserved mounted action namespace");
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
        return key != null && !key.startsWith(MOUNTED_STORAGE) && actions.containsKey(key);
    }

    /** Captures the resolved registration, without retaining its handler or owner. */
    public CapturedAction capture(String rawRef) {
        return capture(rawRef, null);
    }

    /** Mounted references require a committed input-eligible origin. */
    public CapturedAction capture(String rawRef, UiNode origin) {
        if (dispatchSuspended || rawRef == null || rawRef.isBlank()) return null;
        UiActionRef ref = UiActionRef.parse(rawRef);
        Entry entry = resolve(rawRef, ref, origin);
        if (!active(entry)) return null;
        return new CapturedAction(captureIdentity, rawRef, ref.key(), ref, entry.id, entry.mountedKey);
    }

    /** Uses the cached resolution keys without parsing paths or running validators. */
    public boolean isCurrent(CapturedAction captured) {
        if (captured == null || captured.registry != captureIdentity) return false;
        Entry entry = captured.mountedKey == null ? resolveGlobal(captured.raw, captured.key)
                : actions.get(captured.mountedKey);
        return entry != null && entry.id == captured.id && active(entry);
    }

    /** Also checks that the origin still resolves to the same lexical component registration. */
    public boolean isCurrent(CapturedAction captured, UiNode origin) {
        if (captured == null || captured.registry != captureIdentity) return false;
        Entry entry = captured.mountedKey == null ? resolveGlobal(captured.raw, captured.key)
                : resolve(captured.raw, captured.ref, origin);
        return entry != null && entry.id == captured.id && active(entry);
    }

    /** Resolves optional input lifecycle only through the exact current mounted capture. */
    public UiControlLifecycle controlLifecycle(CapturedAction captured, UiNode origin) {
        return dispatchSuspended ? null : resolveControlLifecycle(captured, origin);
    }

    /** Identity-only check for an existing mounted gesture, including during committed-tree pruning.
     * Does not expose a lifecycle or authorize dispatch while the registry is suspended.
     */
    public boolean isCurrentControl(CapturedAction captured, UiNode origin, UiControlLifecycle expected) {
        return expected != null && expected == resolveControlLifecycle(captured, origin);
    }

    private UiControlLifecycle resolveControlLifecycle(CapturedAction captured, UiNode origin) {
        if (captured == null || captured.registry != captureIdentity
                || captured.mountedKey == null || origin == null) return null;
        Entry entry = resolve(captured.raw, captured.ref, origin);
        return entry != null && entry.id == captured.id && active(entry) ? entry.control : null;
    }

    /** Revokes the exact mounted registration whose control failed cancellation, even if its
     * origin is no longer input-eligible. A synchronous replacement is never removed.
     * Owner thread only; no action or lifecycle callback is invoked.
     */
    public void revokeFailedControl(CapturedAction captured, UiControlLifecycle expected) {
        if (captured == null || captured.registry != captureIdentity || captured.mountedKey == null
                || expected == null) return;
        Entry entry = actions.get(captured.mountedKey);
        if (entry == null || entry.id != captured.id || entry.control != expected) return;
        entry.scope.checkThread();
        actions.remove(captured.mountedKey);
    }

    public boolean dispatchCaptured(CapturedAction captured, UiActionContext baseContext) {
        if (captured == null || captured.registry != captureIdentity) return false;
        UiNode origin = baseContext != null ? baseContext.node() : null;
        Entry entry = captured.mountedKey == null ? resolveGlobal(captured.raw, captured.key)
                : resolve(captured.raw, captured.ref, origin);
        if (entry == null || entry.id != captured.id) return false;
        return dispatch(entry, captured.raw, captured.ref, baseContext);
    }

    public boolean dispatch(String rawRef, UiActionContext baseContext) {
        if (rawRef == null || rawRef.isBlank()) return false;
        UiActionRef ref = UiActionRef.parse(rawRef);
        UiNode origin = baseContext != null ? baseContext.node() : null;
        return dispatch(resolve(rawRef, ref, origin), rawRef, ref, baseContext);
    }

    private Entry resolveGlobal(String raw, String key) {
        if (reserved(key)) return null;
        Entry entry = actions.get(raw);
        return entry != null ? entry : actions.get(key);
    }

    private Entry resolve(String raw, UiActionRef ref, UiNode origin) {
        if (!MOUNTED_NAMESPACE.equals(ref.namespace())) return resolveGlobal(raw, ref.key());
        if (!rootBound || root == null || origin == null || !origin.isInputEligible(root)) return null;
        String name = ref.name();
        int hops = 0;
        int delimiter = name.indexOf('.');
        if (delimiter >= 0) {
            if (delimiter == 0 || delimiter > 3 || name.charAt(0) == '0') return null;
            for (int i = 0; i < delimiter; i++) {
                int digit = name.charAt(i) - '0';
                if (digit < 0 || digit > 9) return null;
                hops = hops * 10 + digit;
            }
            if (hops > MAX_COMPONENT_HOPS) return null;
            name = name.substring(delimiter + 1);
        }
        if (!validLocalName(name)) return null;
        // Count logical identities, including wrappers lowered onto the same primitive.
        // Never fall back to another owner if the selected identity has no registration.
        for (UiNode node = origin; node != null; node = node.parent()) {
            var chain = node.componentIdentities();
            for (int i = chain.size() - 1; i >= 0; i--) {
                if (hops-- == 0) return actions.get(mountedKey(chain.get(i), name));
            }
            if (node == root) break;
        }
        return null;
    }

    private static boolean reserved(String key) {
        return key.equals(MOUNTED_NAMESPACE) || key.startsWith(MOUNTED_NAMESPACE + ".")
                || key.startsWith(MOUNTED_STORAGE);
    }

    private static boolean validLocalName(String name) {
        if (name == null || name.isEmpty() || name.length() > 64) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean letter = c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c == '_';
            if (!letter && (i == 0 || !(c >= '0' && c <= '9' || c == '-'))) return false;
        }
        return true;
    }

    private static String mountedKey(UiComponentIdentity component, String name) {
        return MOUNTED_STORAGE + component.instanceId() + "." + name;
    }

    private static boolean isScoped(Entry entry) { return entry != null && entry.scope != null; }

    private static boolean active(Entry entry) {
        if (entry == null) return false;
        if (entry.scope == null) return true;
        entry.scope.checkThread();
        OwnerScope owner = entry.scope.owner;
        return owner != null && owner.isActive();
    }

    private boolean dispatch(Entry entry, String raw, UiActionRef ref, UiActionContext baseContext) {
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
            if (scope.owner != owner || !owner.isActive() || resolve(raw, ref, node) != entry || !eligible(node)) return false;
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
        final String mountedKey;
        UiAction action;
        UiControlLifecycle control;

        Entry(long id, RegistrationScope scope, Class<?> eventType, Predicate<UiActionRef> validator, UiAction action,
              String mountedKey) {
            this.id = id;
            this.scope = scope;
            this.eventType = eventType;
            this.validator = validator;
            this.action = action;
            this.mountedKey = mountedKey;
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
        private final String mountedKey;

        private CapturedAction(Object registry, String raw, String key, UiActionRef ref, long id, String mountedKey) {
            this.registry = registry;
            this.raw = raw;
            this.key = key;
            this.ref = ref;
            this.id = id;
            this.mountedKey = mountedKey;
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

        /**
         * Registers a lexical action on the committed component's own scope. Register once per
         * mount; replacement invalidates captures. The argument validator sees the authored
         * reference, never the private storage key. Handlers execute synchronously on the owner.
         */
        public <E> void registerMounted(UiComponentIdentity component, String name, Class<E> eventType,
                                        Predicate<UiActionRef> validator, TypedAction<E> action) {
            String key = requireMountedKey(component, name);
            Objects.requireNonNull(eventType);
            Objects.requireNonNull(validator);
            Objects.requireNonNull(action);
            registry.actions.put(key, new Entry(++registry.nextRegistration, this, eventType, validator,
                    context -> action.run(context, eventType.cast(context.event())), key));
        }

        /** Attach once to this existing registration; replacement creates a new capture identity. */
        public void attachMountedControl(UiComponentIdentity component, String name, UiControlLifecycle control) {
            String key = requireMountedKey(component, name);
            Entry entry = registry.actions.get(key);
            if (entry == null || entry.scope != this || entry.control != null) {
                throw new IllegalStateException("Control lifecycle requires an unattached mounted action");
            }
            entry.control = Objects.requireNonNull(control);
        }

        /** Owner-side lookup does not depend on hit testing or origin visibility. */
        public boolean hasMounted(UiComponentIdentity component, String name) {
            return registry.actions.containsKey(requireMountedKey(component, name));
        }

        public boolean ownsMountedControl(UiComponentIdentity component, String name, UiControlLifecycle control) {
            String key = requireMountedKey(component, name);
            Entry entry = registry.actions.get(key);
            return control != null && entry != null && entry.scope == this && entry.control == control;
        }

        /** A retiring control must never unregister a newer or foreign replacement. */
        public void removeMountedControl(UiComponentIdentity component, String name, UiControlLifecycle control) {
            String key = requireMountedKey(component, name);
            Entry entry = registry.actions.get(key);
            if (control != null && entry != null && entry.scope == this && entry.control == control) {
                registry.actions.remove(key);
            }
        }

        public void unregisterMounted(UiComponentIdentity component, String name) {
            String key = requireMountedKey(component, name);
            Entry entry = registry.actions.get(key);
            if (entry != null && entry.scope == this) registry.actions.remove(key);
        }

        private String requireMountedKey(UiComponentIdentity component, String name) {
            requireOpen();
            Objects.requireNonNull(component);
            if (!validLocalName(name)) throw new IllegalArgumentException("Invalid mounted action name");
            if (!component.acceptsInput() || component.owner() != owner || !owner.isActive()) {
                throw new IllegalArgumentException("Mounted action requires the component owner");
            }
            return mountedKey(component, name);
        }

        private void put(String key, Class<?> eventType, Predicate<UiActionRef> validator, UiAction action) {
            requireOpen();
            UiActionRef ref = UiActionRef.parse(key);
            if (ref.name().isBlank() || !ref.key().equals(key) || reserved(key)) {
                throw new IllegalArgumentException("Canonical UI action key required: " + key);
            }
            // Native exact argument IDs cannot bypass the scoped validator.
            for (var registered : registry.actions.entrySet()) {
                if (UiActionRef.parse(registered.getKey()).key().equals(key)
                        && registered.getValue().scope != this) {
                    throw new IllegalStateException("UI action already registered: " + key);
                }
            }
            registry.actions.put(key, new Entry(++registry.nextRegistration, this, eventType, validator, action, null));
        }

        public void unregister(String key) {
            requireOpen();
            if (key != null && reserved(UiActionRef.parse(key).key())) throw new IllegalArgumentException("Reserved mounted action namespace");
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
