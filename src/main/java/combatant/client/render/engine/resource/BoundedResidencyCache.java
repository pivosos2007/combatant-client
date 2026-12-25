/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.resource;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Bounded render-thread cache keyed by object identity, typically owning native GPU residency
 * such as persistent meshes or imported-model resources. Hits refresh LRU order; replacement
 * and capacity eviction hand ownership to the supplied retirer, while explicit clears release
 * every entry even when one release action fails.
 */
public final class BoundedResidencyCache<K, V> {
    public record Stats(int size, int capacity, long hits, long misses, long creations,
                        long evictions, long invalidations) { }

    private static final class Entry<K, V> {
        final K key;
        final V value;
        @Nullable Entry<K, V> previous;
        @Nullable Entry<K, V> next;

        Entry(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }

    private final int capacity;
    private final IdentityHashMap<K, Entry<K, V>> entries = new IdentityHashMap<>();
    private @Nullable Entry<K, V> head;
    private @Nullable Entry<K, V> tail;
    private long hits;
    private long misses;
    private long creations;
    private long evictions;
    private long invalidations;

    public BoundedResidencyCache(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    /**
     * Returns the live value for an identity-equal key or creates one through {@code loader}.
     * A closed/unusable existing value is retired and replaced. Capacity eviction happens
     * only after a successful load so loader failures do not discard valid residents.
     */
    public @Nullable V acquire(K key,
                               Function<? super K, ? extends V> loader,
                               Consumer<? super V> retirer,
                               Predicate<? super V> usable) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(loader, "loader");
        Objects.requireNonNull(retirer, "retirer");
        Objects.requireNonNull(usable, "usable");
        Entry<K, V> existing = entries.get(key);
        if (existing != null) {
            if (usable.test(existing.value)) {
                hits++;
                moveToTail(existing);
                return existing.value;
            }
            unlink(existing);
            entries.remove(key);
            evictions++;
            retirer.accept(existing.value);
        }
        misses++;
        V created = loader.apply(key);
        if (created == null) return null;
        Entry<K, V> evicted = null;
        if (entries.size() >= capacity) {
            evicted = head;
            if (evicted != null) {
                unlink(evicted);
                entries.remove(evicted.key);
                evictions++;
            }
        }
        Entry<K, V> entry = new Entry<>(key, created);
        entries.put(key, entry);
        appendToTail(entry);
        creations++;
        if (evicted != null) retirer.accept(evicted.value);
        return created;
    }

    /**
     * Removes one identity entry and transfers it to the retirer. State remains consistent
     * when the retirer throws.
     */
    public boolean remove(K key, Consumer<? super V> retirer) {
        if (key == null) return false;
        Objects.requireNonNull(retirer, "retirer");
        Entry<K, V> entry = entries.remove(key);
        if (entry == null) return false;
        unlink(entry);
        retirer.accept(entry.value);
        return true;
    }

    /**
     * Removes every entry and retires all values. Other values are still released if one
     * retirer invocation fails; the first failure is rethrown with later failures suppressed.
     */
    public void clear(Consumer<? super V> retirer) {
        Objects.requireNonNull(retirer, "retirer");
        if (entries.isEmpty()) return;
        ArrayList<V> values = new ArrayList<>(entries.size());
        for (Entry<K, V> entry = head; entry != null; entry = entry.next) values.add(entry.value);
        entries.clear();
        head = null;
        tail = null;
        invalidations++;
        Throwable failure = null;
        for (V value : values) {
            try {
                retirer.accept(value);
            } catch (RuntimeException | Error next) {
                if (failure == null) failure = next;
                else if (failure != next) failure.addSuppressed(next);
            }
        }
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    public @Nullable V peek(K key) {
        Entry<K, V> entry = key != null ? entries.get(key) : null;
        return entry != null ? entry.value : null;
    }

    public boolean containsKey(K key) {
        return key != null && entries.containsKey(key);
    }

    public int size() {
        return entries.size();
    }

    public int capacity() {
        return capacity;
    }

    /** Returns a detached list of resident values in LRU order, oldest first. */
    public List<V> values() {
        ArrayList<V> values = new ArrayList<>(entries.size());
        for (Entry<K, V> entry = head; entry != null; entry = entry.next) values.add(entry.value);
        return values;
    }

    public Stats stats() {
        return new Stats(entries.size(), capacity, hits, misses, creations, evictions, invalidations);
    }

    private void appendToTail(Entry<K, V> entry) {
        entry.previous = tail;
        entry.next = null;
        if (tail != null) tail.next = entry;
        else head = entry;
        tail = entry;
    }

    private void unlink(Entry<K, V> entry) {
        if (entry.previous != null) entry.previous.next = entry.next;
        else if (head == entry) head = entry.next;
        if (entry.next != null) entry.next.previous = entry.previous;
        else if (tail == entry) tail = entry.previous;
        entry.previous = null;
        entry.next = null;
    }

    private void moveToTail(Entry<K, V> entry) {
        if (entry == tail) return;
        unlink(entry);
        appendToTail(entry);
    }
}
