/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;

import java.math.BigInteger;
import java.util.BitSet;
import java.util.Objects;

/**
 * Owner-side direct item-root keys for collection.virtual in collection.js.
 * Create once per index definition; encode exactly the data key read by JS keyOf.
 * These are authored keys, not mounted identities or action capabilities.
 */
public final class UiVirtualCollectionKeys {
    private final String prefix;

    public UiVirtualCollectionKeys(String collectionId) {
        prefix = UiCollectionKeys.virtualPrefix(collectionId);
    }

    public String key(String value) { return UiCollectionKeys.prefixed(prefix, value); }

    /** I64 is decoded as Number only inside the transport's safe-integer range. */
    public String key(long value) { return UiCollectionKeys.prefixed(prefix, value); }

    /** FLOAT/DOUBLE are always JS Numbers; an unsafe or fractional key is invalid. */
    public String key(double value) { return UiCollectionKeys.prefixed(prefix, value); }

    /** The BIGINT transport tag stays BigInt even inside the safe Number range. */
    public String key(BigInteger value) { return UiCollectionKeys.prefixed(prefix, value); }

    /** For detached VALUE records and packed lists; never coerce arbitrary objects. */
    public String key(Object value) { return UiCollectionKeys.prefixed(prefix, value); }

    /** Pure owner-side callbacks; read only fields declared to UiVirtualCollectionSource. */
    @FunctionalInterface
    public interface RowKey {
        Object key(Object row, UiScriptDataStore.Snapshot snapshot);
    }

    @FunctionalInterface
    public interface RowEstimate {
        float extent(Object row, UiScriptDataStore.Snapshot snapshot);
    }

    /** Source-level availability, not a predicate evaluated against mounted row nodes. */
    @FunctionalInterface
    public interface RowEnabled {
        boolean enabled(Object row, UiScriptDataStore.Snapshot snapshot);
    }

    /**
     * Build the exact ordered keys/estimates on relevant authoritative source revisions.
     * The native source/viewport remains responsible for uniqueness, finite positive
     * extents, gap, measurement validity, publication and window projection.
     * Set retainMeasurements only if every reused row measurement remains compatible.
     */
    public UiVirtualCollectionSource.IndexFactory indexFactory(int collectionField, RowKey keyOf,
                                                                RowEstimate estimateOf, float gap,
                                                                boolean retainMeasurements) {
        return indexFactory(collectionField, keyOf, estimateOf, gap, retainMeasurements, null);
    }

    /** Optional availability uses the same authoritative ordered snapshot and declared dependencies. */
    public UiVirtualCollectionSource.IndexFactory indexFactory(int collectionField, RowKey keyOf,
                                                                RowEstimate estimateOf, float gap,
                                                                boolean retainMeasurements, RowEnabled enabled) {
        if (collectionField < 0) throw new IllegalArgumentException("Invalid virtual collection field");
        Objects.requireNonNull(keyOf, "row key");
        Objects.requireNonNull(estimateOf, "row estimate");
        return snapshot -> {
            var rows = snapshot.orderedCollection(collectionField);
            int size = rows.size();
            if (size > UiVirtualViewport.MAX_ITEMS) throw new IllegalArgumentException("Virtual source exceeds item limit");
            String[] keys = new String[size];
            float[] estimates = new float[size];
            BitSet disabled = null;
            for (int i = 0; i < size; i++) {
                Object row = rows.get(i);
                keys[i] = key(keyOf.key(row, snapshot));
                estimates[i] = estimateOf.extent(row, snapshot);
                if (enabled != null && !enabled.enabled(row, snapshot)) {
                    if (disabled == null) disabled = new BitSet();
                    disabled.set(i);
                }
            }
            return new UiVirtualCollectionSource.Index(keys, estimates, gap, retainMeasurements, disabled);
        };
    }

}
