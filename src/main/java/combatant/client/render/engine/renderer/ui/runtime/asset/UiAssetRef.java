/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import java.util.Objects;

/**
 * Detached reference metadata; READY permits resolution by the renderer but is not a GPU lease.
 * Generation is registry-local; zero denotes an unversioned reference. Provider revisions describe
 * changes to an ID's content or metadata. Registry-generated absence/failure has revision zero;
 * consumers must consider availability as well as generation and revision.
 */
public record UiAssetRef(UiAssetKind kind, String id, float intrinsicWidth, float intrinsicHeight,
                         Availability availability, long generation, long revision,
                         Sampling sampling, ColorEncoding colorEncoding) {
    public enum Availability { READY, PENDING, ABSENT, FAILED }
    public enum Sampling { DEFAULT, NEAREST, LINEAR }
    public enum ColorEncoding { UNSPECIFIED, SRGB, LINEAR }

    public UiAssetRef {
        Objects.requireNonNull(availability);
        Objects.requireNonNull(sampling);
        Objects.requireNonNull(colorEncoding);
        if (generation < 0 || revision < 0) throw new IllegalArgumentException("Negative asset version");
    }

    public UiAssetRef(UiAssetKind kind, String id, float intrinsicWidth, float intrinsicHeight) {
        this(kind, id, intrinsicWidth, intrinsicHeight, Availability.READY, 0L, 0L,
                Sampling.DEFAULT, ColorEncoding.UNSPECIFIED);
    }

    public boolean isReady() { return availability == Availability.READY; }

    UiAssetRef withGeneration(long value) {
        return generation == value ? this : new UiAssetRef(kind, id, intrinsicWidth, intrinsicHeight,
                availability, value, revision, sampling, colorEncoding);
    }

    public static UiAssetRef texture(String id, float width, float height) {
        return new UiAssetRef(UiAssetKind.TEXTURE, id, width, height);
    }

    public String getId() {
        return id;
    }
}
