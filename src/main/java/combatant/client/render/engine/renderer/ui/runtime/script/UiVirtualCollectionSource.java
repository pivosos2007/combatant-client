/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.runtime.OwnerScope;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Objects;

/**
 * Describes one ordered authoritative collection. Keep this definition stable for the
 * lifetime of its cached document. The index factory runs on the owner only when one
 * of the declared fields changes; its keys must follow the collection's exact order.
 * Only the collection window and explicitly selected context fields reach the script.
 */
public final class UiVirtualCollectionSource {
    private static final int MAX_FIELDS = 4096;
    private final UiScriptSources.ReadView source;
    private final int collectionField;
    private final int[] contextFields, dependencies;
    private final IndexFactory factory;

    /**
     * Index fields contain any additional inputs read by the index factory. They are
     * subscribed but not transported unless also selected as context fields.
     */
    public UiVirtualCollectionSource(UiScriptSources.ReadView source, int collectionField,
                                     int[] contextFields, int[] indexFields, IndexFactory factory) {
        this.source = Objects.requireNonNull(source);
        this.factory = Objects.requireNonNull(factory);
        if (collectionField < 0 || collectionField >= MAX_FIELDS) throw new IllegalArgumentException("Invalid collection field");
        this.collectionField = collectionField;
        this.contextFields = uniqueFields(contextFields);
        int[] index = uniqueFields(indexFields);
        int[] all = Arrays.copyOf(this.contextFields, this.contextFields.length + index.length + 1);
        System.arraycopy(index, 0, all, this.contextFields.length, index.length);
        all[all.length - 1] = collectionField;
        this.dependencies = uniqueFields(all, 2 * MAX_FIELDS + 1);
    }

    private static int[] uniqueFields(int[] fields) { return uniqueFields(fields, MAX_FIELDS); }

    private static int[] uniqueFields(int[] fields, int limit) {
        Objects.requireNonNull(fields);
        if (fields.length > limit) throw new IllegalArgumentException("Too many virtual source fields");
        int[] sorted = fields.clone();
        Arrays.sort(sorted);
        int count = 0;
        for (int field : sorted) {
            if (field < 0 || field >= MAX_FIELDS) throw new IllegalArgumentException("Invalid virtual source field");
            if (count == 0 || sorted[count - 1] != field) sorted[count++] = field;
        }
        return Arrays.copyOf(sorted, count);
    }

    @FunctionalInterface
    public interface IndexFactory {
        Index describe(UiScriptDataStore.Snapshot source);
    }

    /** Transient descriptor. Arrays and disabled bits are consumed synchronously and
     * detached by the native index. Null disabled means all items are enabled. */
    public record Index(String[] keys, float[] estimates, float gap, boolean retainMeasurements, BitSet disabled) {
        public Index(String[] keys, float[] estimates, float gap, boolean retainMeasurements) {
            this(keys, estimates, gap, retainMeasurements, null);
        }
    }

    Binding bind(OwnerScope owner, UiVirtualWindowBinding window) {
        return new Binding(owner, window);
    }

    /** Owner-confined source leases. No full source snapshot is attached to a worker ticket. */
    final class Binding implements AutoCloseable, CachedUiScriptRuntime.VirtualProjection {
        private final OwnerScope owner;
        private final UiVirtualWindowBinding window;
        private final UiVirtualViewport viewport;
        private UiScriptSources.Subscription subscription;
        private UiScriptDataStore.Snapshot committed, candidate;
        private long committedGeneration, candidateGeneration;
        private UiScriptDataStore projectedStore;
        private UiVirtualViewport.Window projectedWindow;
        private boolean closed;

        private Binding(OwnerScope owner, UiVirtualWindowBinding window) {
            this.owner = Objects.requireNonNull(owner);
            owner.requireOpen();
            this.window = Objects.requireNonNull(window);
            this.viewport = window.viewport();
            if (viewport.pendingGeneration() != 0) {
                throw new IllegalStateException("Cancel manually staged virtual replacement before binding its source");
            }
        }

        boolean matches(UiVirtualCollectionSource definition) { return UiVirtualCollectionSource.this == definition; }

        /** Called before sampling the request and accepting any worker result. */
        boolean synchronize() {
            requireOpen();
            if (!window.isLive()) {
                suspend();
                return false;
            }
            observePublication();
            UiScriptDataStore.Snapshot observed = source.snapshot();
            if (observed == null) {
                suspend();
                return false;
            }
            boolean first = subscription == null;
            if (first) {
                if (observed.schema().kind(collectionField) != UiScriptDataStore.Kind.VALUE) {
                    throw new IllegalArgumentException("Virtual source collection must be a VALUE field");
                }
                subscription = source.subscribeRuntime(owner, observed, dependencies);
            } else if (!subscription.isDirty()) return true;

            // A newer authoritative revision supersedes the older candidate even if its
            // index construction fails. The committed index and rows are never cleared here.
            discardCandidate();
            try {
                int size = observed.orderedCollection(collectionField).size();
                if (size > UiVirtualViewport.MAX_ITEMS) throw new IllegalArgumentException("Virtual source exceeds item limit");
                Index next = Objects.requireNonNull(factory.describe(observed), "Virtual source index");
                if (next.keys() == null || next.estimates() == null || next.keys().length != size || next.estimates().length != size) {
                    throw new IllegalArgumentException("Virtual source index does not match the ordered collection");
                }
                if (!viewport.windowLayout()) window.sample();
                long generation = viewport.stageReplacement(next.keys(), next.estimates(), next.gap(),
                        committed != null && next.retainMeasurements(), next.disabled());
                candidate = observed;
                candidateGeneration = generation;
                // Reject impossible visible ranges before the worker receives the candidate.
                window.sample();
            } catch (RuntimeException failure) {
                discardCandidate();
                throw failure;
            } finally {
                // A deterministic bad revision is attempted once. Publication may have
                // advanced since observed; replace() preserves the dirty latch in that case.
                subscription.replace(observed, dependencies);
            }
            return true;
        }

        /** Resolves source leases according to the actual committed/pending index generations. */
        void observePublication() {
            if (candidate == null) return;
            if (viewport.generation() == candidateGeneration) {
                committed = candidate;
                committedGeneration = candidateGeneration;
            } else if (viewport.pendingGeneration() == candidateGeneration) return;
            candidate = null;
            candidateGeneration = 0L;
            if (projectedWindow != null && projectedWindow.generation() != committedGeneration) {
                projectedWindow = null;
                releaseProjection();
            }
        }

        boolean hasSnapshot(UiVirtualViewport.Window ticket) {
            return snapshotFor(ticket) != null;
        }

        /** A pending native admission must not outlive the exact projected window or a dirty source lease. */
        boolean acceptsScalarPublication(UiVirtualViewport.Window ticket) {
            return !closed && owner.isActive() && window.isLive()
                    && subscription != null && !subscription.isDirty()
                    && projectedWindow == ticket && projectedStore != null && snapshotFor(ticket) != null;
        }

        private UiScriptDataStore.Snapshot snapshotFor(UiVirtualViewport.Window ticket) {
            if (ticket == null || closed) return null;
            if (candidate != null && ticket.generation() == candidateGeneration && viewport.pendingGeneration() == candidateGeneration) return candidate;
            return committed != null && ticket.generation() == committedGeneration && viewport.generation() == committedGeneration
                    ? committed : null;
        }

        @Override public UiScriptDataStore.Snapshot project(UiVirtualViewport.Window ticket) {
            requireOpen();
            UiScriptDataStore.Snapshot snapshot = snapshotFor(ticket);
            if (snapshot == null) throw new IllegalStateException("Virtual source generation is unavailable");
            if (projectedWindow == ticket && projectedStore != null) return projectedStore.snapshot();
            if (projectedStore == null) projectedStore = new UiScriptDataStore(snapshot.schema());
            if (projectedStore.snapshot().schema() != snapshot.schema()) throw new IllegalStateException("Virtual source schema changed");
            try (var update = projectedStore.begin(projectedStore.snapshot().revision())) {
                for (int field : contextFields) if (field != collectionField) update.copyProjectedField(snapshot, field);
                update.copyProjectedWindow(snapshot, collectionField, ticket.first(), ticket.end());
                var result = update.commit();
                projectedWindow = ticket;
                return result;
            } catch (RuntimeException failure) {
                if (ticket.generation() == candidateGeneration) discardCandidate();
                throw failure;
            }
        }

        private void discardCandidate() {
            if (candidate != null && viewport.pendingGeneration() == candidateGeneration) {
                viewport.cancelReplacement(candidateGeneration);
            }
            if (projectedWindow != null && projectedWindow.generation() == candidateGeneration) releaseProjection();
            candidate = null;
            candidateGeneration = 0L;
        }

        private void releaseProjection() {
            projectedWindow = null;
            if (projectedStore != null) projectedStore.close();
            projectedStore = null;
        }

        /** Retirement retains the last rendered tree but cannot issue requests from a retired source. */
        void suspend() {
            discardCandidate();
            if (subscription != null) subscription.close();
            subscription = null;
            committed = null;
            committedGeneration = 0L;
            releaseProjection();
        }

        private void requireOpen() {
            if (closed) throw new IllegalStateException("Virtual source binding closed");
            owner.requireOpen();
        }

        @Override public void close() {
            if (closed) return;
            suspend();
            closed = true;
        }
    }
}
