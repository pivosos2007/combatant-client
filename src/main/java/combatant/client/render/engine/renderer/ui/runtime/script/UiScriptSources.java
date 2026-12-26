/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

/** Indexed source registry. Registration, lookup and retirement run on the client owner thread;
 * only detached snapshots may cross lanes. One discovered registration is allowed per owner type.
 */
@ClientService
public final class UiScriptSources implements ClientServiceProvider {
    private static volatile Registry active;

    @Override public void start(OwnerScope owner) {
        owner.requireOpen();
        if (active != null) throw new IllegalStateException("UI sources already active");
        Registry registry = new Registry(owner);
        owner.own(registry);
        active = registry;
    }

    /** Registers a source for the owner's class identity, with retirement tied to that scope. */
    public static Registration register(OwnerScope owner, UiScriptDataStore.Schema schema) {
        owner.requireOpen();
        Registry registry = active;
        if (registry == null) throw new IllegalStateException("UI sources inactive");
        registry.checkThread();
        registry.owner.requireOpen();
        Class<?> type = owner.type();
        if (registry.sources.containsKey(type)) throw new IllegalStateException("Duplicate UI source: " + type.getName());
        Registration source = new Registration(registry, owner, schema, null);
        owner.own(source);
        registry.sources.put(type, source);
        return source;
    }

    /** Registers an owner-local projection without granting scalar state authority. */
    static Registration registerMounted(OwnerScope owner, UiScriptDataStore.Schema schema,
                                        BiConsumer<Registration, UiScriptDataStore.Snapshot> refresh) {
        return registerMountedProjection(owner, schema, refresh, null);
    }

    /** Registers a projection with the exact native component-state capability. */
    static Registration registerMounted(OwnerScope owner, UiScriptDataStore.Schema schema,
                                        BiConsumer<Registration, UiScriptDataStore.Snapshot> refresh,
                                        UiMountedState.Binding binding) {
        return registerMountedProjection(owner, schema, refresh, Objects.requireNonNull(binding));
    }

    private static Registration registerMountedProjection(OwnerScope owner, UiScriptDataStore.Schema schema,
                                        BiConsumer<Registration, UiScriptDataStore.Snapshot> refresh,
                                        UiMountedState.Binding binding) {
        owner.requireOpen();
        Registry registry = active;
        if (registry == null) throw new IllegalStateException("UI sources inactive");
        registry.checkThread();
        registry.owner.requireOpen();
        if (!owner.isActive()) throw new IllegalStateException("Mounted UI source owner inactive");
        Registration source = new Registration(registry, owner, schema, Objects.requireNonNull(refresh));
        source.mountedBinding = binding;
        owner.own(source);
        registry.mounted.put(source, Boolean.TRUE);
        return source;
    }

    /** Returns a read-only registration view, or null if no source of this type is registered. */
    public static ReadView find(Class<?> type) {
        Objects.requireNonNull(type);
        Registry registry = active;
        if (registry == null) return null;
        registry.checkThread();
        Registration registration = registry.sources.get(type);
        return registration == null ? null : registration.view;
    }

    private static final class Registry implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private final OwnerScope owner;
        private final IdentityHashMap<Class<?>, Registration> sources = new IdentityHashMap<>();
        private final IdentityHashMap<Registration, Boolean> mounted = new IdentityHashMap<>();

        private Registry(OwnerScope owner) { this.owner = owner; }
        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("UI source registry outside owner thread");
        }
        @Override public void close() {
            checkThread();
            if (active == this) active = null;
            // ClientServices normally retires dependent provider scopes first.
            for (Registration source : sources.values()) source.retire();
            sources.clear();
            for (Registration source : mounted.keySet()) source.retire();
            mounted.clear();
        }
    }

    /** Producer capability; the store cannot be mutated through a consumer view. */
    public static final class Registration implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private final ReadView view = new ReadView(this);
        private Registry registry;
        private OwnerScope owner;
        private UiScriptDataStore store;
        private final FieldLink[] fields;
        private Subscription subscriptions;
        private BiConsumer<Registration, UiScriptDataStore.Snapshot> refresh;
        private final boolean mounted;
        private UiMountedState.Binding mountedBinding;

        private Registration(Registry registry, OwnerScope owner, UiScriptDataStore.Schema schema,
                             BiConsumer<Registration, UiScriptDataStore.Snapshot> refresh) {
            this.registry = registry; this.owner = owner;
            this.refresh = refresh;
            this.mounted = refresh != null;
            this.fields = new FieldLink[schema.size()];
            this.store = new UiScriptDataStore(schema, this::available, this::published);
        }

        public ReadView view() { return view; }

        /** Requires a live, active owner and an exact previous source revision. */
        public UiScriptDataStore.Update begin(long expectedRevision) {
            checkThread();
            if (!available()) throw new IllegalStateException("UI source inactive");
            owner.requireOpen();
            return store.begin(expectedRevision);
        }

        private boolean available() {
            return store != null && active == registry && registry.owner.isActive() && owner.isActive();
        }

        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("UI source outside owner thread");
        }

        @Override public void close() {
            checkThread();
            if (store == null) return;
            if (mounted) registry.mounted.remove(this);
            else registry.sources.remove(owner.type(), this);
            retire();
        }

        private void published(UiScriptDataStore.Snapshot snapshot) {
            for (int i = 0; i < snapshot.changedCount(); i++) {
                for (FieldLink link = fields[snapshot.changedFieldAt(i)]; link != null; link = link.next) {
                    link.subscription.dirty = true;
                }
            }
        }

        private void retire() {
            while (subscriptions != null) subscriptions.detach();
            store.close();
            var retiredBinding = mountedBinding;
            store = null; owner = null; registry = null; refresh = null; mountedBinding = null;
            // Revoke the source before closing its detached writer receipts. The component
            // may outlive this registration (for example during a client service reset).
            if (retiredBinding != null) retiredBinding.closeDetachedScalars();
        }
    }

    /** Cached owner-thread read capability. An inactive or retired registration returns null;
     * it never resolves to a replacement generation. Previously acquired snapshots stay detached.
     */
    public static final class ReadView {
        private final Registration source;
        private ReadView(Registration source) { this.source = source; }
        /** Owner-side only; this capability never enters a detached snapshot. */
        UiMountedState.Binding mountedBinding() {
            source.checkThread();
            return source.available() ? source.mountedBinding : null;
        }

        public UiScriptDataStore.Snapshot snapshot() {
            source.checkThread();
            if (!source.available()) return null;
            if (source.refresh != null) source.refresh.accept(source, source.store.snapshot());
            return source.available() ? source.store.snapshot() : null;
        }

        /** Validates an already sampled publication without invoking its refresh callback again.
         * Native component state and environment must still match the revisions projected into it.
         */
        boolean isPublished(UiScriptDataStore.Snapshot observed) {
            source.checkThread();
            return observed != null && source.available() && source.store != null
                    && projectionCurrent() && source.store.snapshot() == observed;
        }

        /** Mounted projections must not publish work for retired identities or obsolete read fields. */
        boolean acceptsMountedPublication(UiScriptDataStore.Snapshot observed,
                                          List<UiScriptDependencies.Dependency> dependencies) {
            source.checkThread();
            if (!source.mounted) return true;
            if (observed == null) return false;
            return matchesMountedReadSet(observed, snapshot(), dependencies);
        }

        /** Revalidate a sampled mounted source inside reconciliation without calling its refresh hook.
         * Pending native writer admission uses exact snapshots; settled publications use JS reads.
         */
        boolean acceptsPublishedMountedPublication(UiScriptDataStore.Snapshot observed,
                List<UiScriptDependencies.Dependency> dependencies, boolean exact) {
            source.checkThread();
            if (!source.mounted) return true;
            if (observed == null || !source.available() || source.store == null || !projectionCurrent()) return false;
            var current = source.store.snapshot();
            return exact ? observed == current : matchesMountedReadSet(observed, current, dependencies);
        }

        private boolean projectionCurrent() {
            var binding = source.mountedBinding;
            return binding == null || binding.projectionCurrent();
        }

        private static boolean matchesMountedReadSet(UiScriptDataStore.Snapshot observed,
                UiScriptDataStore.Snapshot current, List<UiScriptDependencies.Dependency> dependencies) {
            return current == observed || current != null && UiScriptDependencies.fieldReadSet(observed.schema(), dependencies)
                    .unchanged(observed, current);
        }

        /** Creates one owner-affine dependency set. Observed must be the snapshot used by the
         * accepted evaluation, not a fresh snapshot read after that evaluation completes.
         * Up to 4096 field IDs are accepted; duplicates are collapsed. An empty set tracks
         * source availability only.
         */
        public Subscription subscribeTracked(OwnerScope owner, UiScriptDataStore.Snapshot observed,
                                             List<UiScriptDependencies.Dependency> dependencies) {
            source.checkThread();
            owner.requireOpen();
            return subscribe(owner, observed, UiScriptDependencies.fieldReadSet(observed.schema(), dependencies).fields);
        }

        /** Creates one owner-affine dependency set from schema-local numeric field IDs. */
        public Subscription subscribe(OwnerScope owner, UiScriptDataStore.Snapshot observed, int... fields) {
            return subscribeInternal(owner, observed, fields, true);
        }

        // The owner-scoped CachedUiScriptRuntime closes its subscriptions on reset/rebinding.
        Subscription subscribeRuntime(OwnerScope owner, UiScriptDataStore.Snapshot observed, int[] fields) {
            return subscribeInternal(owner, observed, fields, false);
        }

        private Subscription subscribeInternal(OwnerScope owner, UiScriptDataStore.Snapshot observed,
                                               int[] fields, boolean ownSubscription) {
            source.checkThread();
            owner.requireOpen();
            if (!source.available() || !owner.isActive()) throw new IllegalStateException("UI source or subscriber inactive");
            Subscription subscription = new Subscription(source, owner);
            subscription.next = source.subscriptions;
            if (subscription.next != null) subscription.next.previous = subscription;
            source.subscriptions = subscription;
            try {
                subscription.replace(observed, fields);
                return ownSubscription ? owner.own(subscription) : subscription;
            } catch (RuntimeException failure) {
                subscription.close();
                throw failure;
            }
        }
    }

    private static final class FieldLink {
        final Subscription subscription;
        final int field;
        FieldLink previous, next;

        FieldLink(Subscription subscription, int field) {
            this.subscription = subscription;
            this.field = field;
        }

        void attach(Registration source) {
            next = source.fields[field];
            if (next != null) next.previous = this;
            source.fields[field] = this;
        }

        void detach(Registration source) {
            if (previous == null) source.fields[field] = next;
            else previous.next = next;
            if (next != null) next.previous = previous;
            previous = next = null;
        }
    }

    /** Owner-thread invalidation latch for a single source generation and consumer scope.
     * Publication marks only subscribers of changed field IDs; no consumer code runs in the
     * producer transaction. A successful dependency replacement acknowledges an evaluation.
     * Retirement permanently invalidates the subscription until the consumer closes it.
     */
    public static final class Subscription implements AutoCloseable {
        private static final FieldLink[] EMPTY = new FieldLink[0];
        private final Thread thread = Thread.currentThread();
        private Registration source;
        private OwnerScope owner;
        private Subscription previous, next;
        private FieldLink[] links = EMPTY;
        private long observedRevision = -1;
        private boolean dirty;

        private Subscription(Registration source, OwnerScope owner) {
            this.source = source;
            this.owner = owner;
        }

        /** Reads the coalesced invalidation without consuming it. Inactive consumers retain
         * pending changes until they resume; inactive sources are reported as unavailable.
         */
        public boolean isDirty() {
            checkThread();
            if (owner == null || !owner.isActive()) return false;
            if (source == null || !source.available()) dirty = true;
            else if (source.mounted && source.view.snapshot() == null) dirty = true;
            return dirty;
        }

        /** Replaces the complete dependency set after an accepted evaluation. A field changed
         * since observed remains dirty, including when it was not in the previous dependency set.
         * A stale generation, older accepted revision or invalid field leaves the set untouched.
         */
        public void replaceTracked(UiScriptDataStore.Snapshot observed,
                                   List<UiScriptDependencies.Dependency> dependencies) {
            checkThread();
            replace(observed, UiScriptDependencies.fieldReadSet(observed.schema(), dependencies).fields);
        }

        /** Replaces the complete dependency set using schema-local numeric field IDs. */
        public void replace(UiScriptDataStore.Snapshot observed, int... fields) {
            checkThread();
            if (owner == null || !owner.isActive() || source == null || !source.available()) {
                throw new IllegalStateException("UI subscription inactive");
            }
            Objects.requireNonNull(observed);
            Objects.requireNonNull(fields);
            UiScriptDataStore.Snapshot current = source.mounted ? source.view.snapshot() : source.store.snapshot();
            if (current == null) throw new IllegalStateException("UI source retired during dependency refresh");
            if (!current.sameSource(observed) || observed.revision() < observedRevision || observed.revision() > current.revision()) {
                throw new IllegalArgumentException("Stale or foreign UI source snapshot");
            }
            if (fields.length > 4096) throw new IllegalArgumentException("Too many UI source dependencies");
            int[] sorted = fields.clone();
            Arrays.sort(sorted);
            int count = 0;
            for (int field : sorted) {
                Objects.checkIndex(field, source.fields.length);
                if (count == 0 || sorted[count - 1] != field) sorted[count++] = field;
            }
            boolean changed = count != links.length;
            boolean pending = false;
            for (int i = 0; i < count; i++) {
                int field = sorted[i];
                if (!changed && links[i].field != field) changed = true;
                if (current.fieldRevision(field) > observed.revision()) pending = true;
            }
            if (changed) {
                FieldLink[] replacement = count == 0 ? EMPTY : new FieldLink[count];
                for (int i = 0; i < count; i++) replacement[i] = new FieldLink(this, sorted[i]);
                for (FieldLink link : links) link.detach(source);
                links = replacement;
                for (FieldLink link : links) link.attach(source);
            }
            observedRevision = observed.revision();
            dirty = pending;
        }

        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("UI subscription outside owner thread");
        }

        private void detach() {
            if (source == null) return;
            for (FieldLink link : links) link.detach(source);
            links = EMPTY;
            if (previous == null) source.subscriptions = next;
            else previous.next = next;
            if (next != null) next.previous = previous;
            previous = next = null;
            source = null;
            dirty = true;
        }

        @Override public void close() {
            checkThread();
            detach();
            owner = null;
            dirty = false;
        }
    }
}
