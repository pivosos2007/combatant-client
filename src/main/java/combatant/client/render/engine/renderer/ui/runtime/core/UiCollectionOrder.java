/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Pure order proposals for the complete authoritative collection, never a projected window.
 * The model owner must check revision and permission and commit via its own mutation boundary.
 */
public final class UiCollectionOrder {
    private UiCollectionOrder() { }

    public enum Direction { EARLIER, LATER }
    public enum Placement { BEFORE, AFTER }

    /** Immutable order (same item references), not a commit result. */
    public record Proposal<T>(List<T> items, boolean changed) {
        public Proposal { items = List.copyOf(items); }
    }

    /** Move by one position, preserving identity. At the outer boundary the proposal is unchanged. */
    public static <T> Proposal<T> step(List<T> items, Function<? super T, ?> keyOf,
                                       Object itemKey, Direction direction) {
        Objects.requireNonNull(direction, "direction");
        var scan = scan(items, keyOf, UiCollectionKeys.encoded(itemKey), null);
        int target = scan.from + (direction == Direction.EARLIER ? -1 : 1);
        return target < 0 || target >= scan.items.size()
                ? new Proposal<>(scan.items, false) : moveTo(scan, target);
    }

    /** Move relative to a stable anchor; both keys must exist in the full current source.
     * Self-anchor and already-adjacent moves are no-ops. No index from the UI is trusted.
     */
    public static <T> Proposal<T> move(List<T> items, Function<? super T, ?> keyOf,
                                       Object itemKey, Object anchorKey, Placement placement) {
        Objects.requireNonNull(placement, "placement");
        var scan = scan(items, keyOf, UiCollectionKeys.encoded(itemKey), UiCollectionKeys.encoded(anchorKey));
        if (scan.from == scan.anchor) return new Proposal<>(scan.items, false);
        // Destination index in the list after removal, not the pre-removal anchor index.
        int target = scan.anchor - (scan.from < scan.anchor ? 1 : 0)
                + (placement == Placement.AFTER ? 1 : 0);
        return moveTo(scan, target);
    }

    private record Scan<T>(ArrayList<T> items, int from, int anchor) { }

    private static <T> Scan<T> scan(List<T> items, Function<? super T, ?> keyOf, String fromKey, String anchorKey) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(keyOf, "keyOf");
        var ordered = new ArrayList<T>(items.size());
        var seen = new HashSet<String>();
        int from = -1, anchor = -1;
        for (T item : items) {
            Objects.requireNonNull(item, "collection item");
            String key = UiCollectionKeys.encoded(keyOf.apply(item));
            if (!seen.add(key)) throw new IllegalArgumentException("Duplicate collection key: " + key);
            if (fromKey.equals(key)) from = ordered.size();
            if (anchorKey != null && anchorKey.equals(key)) anchor = ordered.size();
            ordered.add(item);
        }
        if (from < 0 || anchorKey != null && anchor < 0) {
            throw new IllegalArgumentException("Reorder key absent from current collection");
        }
        return new Scan<>(ordered, from, anchor);
    }

    private static <T> Proposal<T> moveTo(Scan<T> scan, int target) {
        if (scan.from == target) return new Proposal<>(scan.items, false);
        T item = scan.items.remove(scan.from);
        scan.items.add(target, item);
        return new Proposal<>(scan.items, true);
    }
}
