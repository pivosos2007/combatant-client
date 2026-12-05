/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.runtime.time.MonotonicClock;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Thread-safe bounded storage of immutable entries. Overflow evicts the oldest insertion and
 * increments the snapshot's eviction count. Only explicit upserts coalesce, by source and key.
 * Expiration is applied on reads and writes; no timer or unbounded delivery queue is retained.
 * Presenters pull snapshots on their owner thread; producers never invoke presenter callbacks.
 */
public final class NotificationCollector implements AutoCloseable {
    private final NotificationChannelDefinition definition;
    private final UUID instanceId = UUID.randomUUID();
    private final LongSupplier clock;
    private final Consumer<NotificationCollector> onClose;
    private final LinkedHashMap<NotificationEntry.Handle, NotificationEntry> entries = new LinkedHashMap<>();
    private final Set<Subscription> subscriptions = new HashSet<>();
    private long sequence;
    private long revision;
    private long evicted;
    private long expired;
    private boolean closed;
    private Snapshot cached;

    public NotificationCollector(NotificationChannelDefinition definition) {
        this(definition, MonotonicClock::nowNanos);
    }

    NotificationCollector(NotificationChannelDefinition definition, LongSupplier clock) {
        this(definition, clock, ignored -> { });
    }

    NotificationCollector(NotificationChannelDefinition definition, LongSupplier clock,
                          Consumer<NotificationCollector> onClose) {
        this.definition = Objects.requireNonNull(definition, "definition");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.onClose = Objects.requireNonNull(onClose, "onClose");
    }

    public NotificationChannelDefinition definition() { return definition; }

    public synchronized NotificationEntry publish(NotificationMessage message) {
        return upsert(null, message);
    }

    /** A null key always appends. Updating an existing key preserves its insertion order and handle. */
    public synchronized NotificationEntry upsert(Enum<?> key, NotificationMessage message) {
        ensureOpen();
        Objects.requireNonNull(message, "message");
        if (message.lifetime() == NotificationMessage.Lifetime.UNTIL_REMOVED && key == null)
            throw new IllegalArgumentException("Persistent notifications require a typed key");
        long now = clock.getAsLong();
        expire(now);
        if (key != null) {
            for (NotificationEntry entry : entries.values()) {
                if (key.equals(entry.key()) && message.source().equals(entry.message().source())) {
                    return replace(entry, message, now);
                }
            }
        }
        if (entries.size() == definition.capacity()) {
            entries.pollFirstEntry();
            evicted++;
        }
        NotificationEntry entry = new NotificationEntry(new NotificationEntry.Handle(instanceId, ++sequence),
                key, 1, message, now, now, false);
        entries.put(entry.handle(), entry);
        changed();
        return entry;
    }

    /** Returns null if removed, expired, foreign, or revised since the caller observed the entry. */
    public synchronized NotificationEntry update(NotificationEntry.Handle handle, long expectedRevision,
                                                   NotificationMessage message) {
        ensureOpen();
        Objects.requireNonNull(message, "message");
        long now = clock.getAsLong();
        expire(now);
        NotificationEntry entry = entries.get(handle);
        if (entry == null || entry.revision() != expectedRevision) return null;
        if (!entry.message().source().equals(message.source())) {
            throw new IllegalArgumentException("An update cannot change the notification source");
        }
        if (message.lifetime() == NotificationMessage.Lifetime.UNTIL_REMOVED && entry.key() == null)
            throw new IllegalArgumentException("Persistent notifications require a typed key");
        return replace(entry, message, now);
    }

    public synchronized boolean markRead(NotificationEntry.Handle handle, long expectedRevision) {
        ensureOpen();
        expire(clock.getAsLong());
        NotificationEntry entry = entries.get(handle);
        if (entry == null || entry.revision() != expectedRevision) return false;
        if (!entry.read()) {
            if (definition.retention() == NotificationChannelDefinition.Persistent.UNTIL_READ
                    && entry.message().lifetime() == NotificationMessage.Lifetime.TRANSIENT) {
                entries.remove(handle);
            } else {
                entries.put(handle, new NotificationEntry(handle, entry.key(), entry.revision() + 1,
                        entry.message(), entry.createdNanos(), entry.updatedNanos(), true));
            }
            changed();
        }
        return true;
    }

    public synchronized boolean dismiss(NotificationEntry.Handle handle, long expectedRevision) {
        ensureOpen();
        expire(clock.getAsLong());
        NotificationEntry entry = entries.get(handle);
        if (entry == null || entry.revision() != expectedRevision) return false;
        entries.remove(handle);
        changed();
        return true;
    }

    /** Explicit producer removal of the current source/key, regardless of its revision. */
    public synchronized boolean remove(Class<?> source, Enum<?> key) {
        ensureOpen();
        Objects.requireNonNull(source, "source");
        if (key == null) return false;
        expire(clock.getAsLong());
        boolean removed = entries.values().removeIf(entry -> key.equals(entry.key())
                && source.equals(entry.message().source()));
        if (removed) changed();
        return removed;
    }

    synchronized boolean route(Enum<?> key, NotificationMessage message) {
        if (closed) return false;
        upsert(key, message);
        return true;
    }

    synchronized boolean removeRouted(Class<?> source, Enum<?> key) {
        return !closed && remove(source, key);
    }

    public synchronized void clear() {
        ensureOpen();
        if (!entries.isEmpty()) {
            entries.clear();
            changed();
        }
    }

    /** Reuses the immutable snapshot until content, read state, expiration or lifetime changes. */
    public synchronized Snapshot snapshot() {
        if (!closed) expire(clock.getAsLong());
        if (cached == null) {
            cached = new Snapshot(instanceId, revision, List.copyOf(entries.values()), evicted, expired, closed);
        }
        return cached;
    }

    /** The creating thread owns dispatch; close is allowed on any thread. Initial dispatch includes a snapshot. */
    public synchronized Subscription subscribe(Consumer<Snapshot> listener) {
        ensureOpen();
        Subscription subscription = new Subscription(Objects.requireNonNull(listener, "listener"));
        subscriptions.add(subscription);
        return subscription;
    }

    /** Idempotently releases entries and callbacks. Later writes fail; reads return an empty closed snapshot. */
    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            entries.clear();
            for (Subscription subscription : subscriptions) subscription.listener = null;
            subscriptions.clear();
            changed();
        }
        onClose.accept(this);
    }

    private NotificationEntry replace(NotificationEntry entry, NotificationMessage message, long now) {
        NotificationEntry updated = new NotificationEntry(entry.handle(), entry.key(), entry.revision() + 1,
                message, entry.createdNanos(), now, false);
        entries.put(entry.handle(), updated);
        changed();
        return updated;
    }

    private void expire(long now) {
        if (!(definition.retention() instanceof NotificationChannelDefinition.Timed timed)) return;
        int before = entries.size();
        long retention = timed.duration().toNanos();
        entries.values().removeIf(entry -> entry.message().lifetime() == NotificationMessage.Lifetime.TRANSIENT
                && now - entry.updatedNanos() >= retention);
        if (entries.size() != before) {
            expired += before - entries.size();
            changed();
        }
    }

    private void changed() {
        revision++;
        cached = null;
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Notification collector is closed");
    }

    public record Snapshot(UUID instanceId, long revision, List<NotificationEntry> entries,
                           long evicted, long expired, boolean closed) {
        public Snapshot { entries = List.copyOf(entries); }
    }

    /**
     * Pull subscription, coalescing intermediate revisions. A listener failure propagates only to
     * its dispatch caller and consumes that revision. No callback runs under the collector lock.
     * Closing prevents future dispatches; a callback already obtained by dispatch may finish.
     */
    public final class Subscription implements AutoCloseable {
        private final Thread owner = Thread.currentThread();
        private volatile Consumer<Snapshot> listener;
        private long deliveredRevision = -1;

        private Subscription(Consumer<Snapshot> listener) { this.listener = listener; }

        public boolean dispatch() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Subscription owner thread required");
            Consumer<Snapshot> target = listener;
            if (target == null) return false;
            Snapshot current = snapshot();
            if (current.closed() || current.revision() == deliveredRevision) return false;
            deliveredRevision = current.revision();
            target.accept(current);
            return true;
        }

        @Override
        public void close() {
            synchronized (NotificationCollector.this) {
                listener = null;
                subscriptions.remove(this);
            }
        }
    }
}
