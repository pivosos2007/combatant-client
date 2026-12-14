/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import combatant.client.render.engine.ui.geometry.UiRect;

import java.util.Objects;

/** Placement of sampled image content in a render-space reference box. No GPU resource ownership. */
public record UiTexturePlacement(Fit fit, Uv source, float positionX, float positionY,
                                 UiAssetRef.Sampling sampling, Tile tile) {
    public enum Fit { STRETCH, CONTAIN, COVER }

    public static final UiTexturePlacement DEFAULT = new UiTexturePlacement(
            Fit.STRETCH, Uv.FULL, .5f, .5f, UiAssetRef.Sampling.DEFAULT);

    public UiTexturePlacement {
        Objects.requireNonNull(fit, "fit");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(sampling, "sampling");
        unit(positionX);
        unit(positionY);
        if (tile != null && (fit != Fit.STRETCH || !source.equals(Uv.FULL)
                || sampling != UiAssetRef.Sampling.DEFAULT || positionX != 0f || positionY != 0f))
            throw new IllegalArgumentException("Tiling uses the whole resident texture and its native sampling policy");
    }

    public UiTexturePlacement(Fit fit, Uv source, float positionX, float positionY,
                              UiAssetRef.Sampling sampling) {
        this(fit, source, positionX, positionY, sampling, null);
    }

    /** Period and origin are logical lengths relative to the reference box's top-left. */
    public record Tile(float width, float height, float originX, float originY) {
        public Tile {
            if (!(width > 0f) || !(height > 0f) || !Float.isFinite(width) || !Float.isFinite(height)
                    || !Float.isFinite(originX) || !Float.isFinite(originY))
                throw new IllegalArgumentException("Invalid texture tile geometry");
        }
    }

    public static UiTexturePlacement tiled(Tile tile) {
        return new UiTexturePlacement(Fit.STRETCH, Uv.FULL, 0f, 0f,
                UiAssetRef.Sampling.DEFAULT, Objects.requireNonNull(tile, "tile"));
    }

    public sealed interface SampleUv permits Uv, TileUv {
        double u0(); double v0(); double u1(); double v1();
    }

    /**
     * Normalized coordinates of the resident view. Reversed axes mirror the sampled image.
     * A subregion limits the coordinate domain, not the sampler footprint; atlas providers
     * must supply isolated or padded regions for filtered sampling.
     */
    public record Uv(double u0, double v0, double u1, double v1) implements SampleUv {
        public static final Uv FULL = new Uv(0, 0, 1, 1);

        public Uv {
            unit(u0);
            unit(v0);
            unit(u1);
            unit(v1);
            if ((float) u0 == (float) u1 || (float) v0 == (float) v1) {
                throw new IllegalArgumentException("Texture UV region has no representable area");
            }
        }
    }

    /** The provider's explicit sampling policy cannot be overridden by a draw request. */
    public UiAssetRef.Sampling effectiveSampling(UiAssetRef.Sampling declared) {
        return effectiveSampling(declared, sampling);
    }

    public static UiAssetRef.Sampling effectiveSampling(UiAssetRef.Sampling declared, UiAssetRef.Sampling requested) {
        Objects.requireNonNull(declared, "declared");
        Objects.requireNonNull(requested, "requested");
        if (requested == UiAssetRef.Sampling.DEFAULT) return declared;
        return declared == UiAssetRef.Sampling.DEFAULT || declared == requested ? requested : null;
    }

    /**
     * Computes the drawn rectangle and source UVs from the actual resident view dimensions.
     * Positions are fractions of the unused destination space (contain) or cropped source space
     * (cover), in displayed orientation. Stretch does not use position. The result is image
     * content geometry, not an outer background clip; the caller owns any independent coverage.
     */
    public Resolved resolve(UiRect bounds, int textureWidth, int textureHeight) {
        Objects.requireNonNull(bounds, "bounds");
        if (textureWidth <= 0 || textureHeight <= 0) {
            throw new IllegalArgumentException("Positive resident texture dimensions required");
        }
        validateBounds(bounds);
        if (tile != null) throw new IllegalArgumentException("Tiling requires native whole-texture sampling");
        if (fit == Fit.STRETCH) return new Resolved(bounds, source);

        double imageWidth = Math.abs(source.u1 - source.u0) * textureWidth;
        double imageHeight = Math.abs(source.v1 - source.v0) * textureHeight;
        double imageAspect = imageWidth / imageHeight;
        double boxAspect = (double) bounds.width() / bounds.height();
        if (imageAspect == boxAspect) return new Resolved(bounds, source);

        if (fit == Fit.CONTAIN) {
            double w = bounds.width();
            double h = bounds.height();
            if (imageAspect > boxAspect) h = w / imageAspect;
            else w = h * imageAspect;
            UiRect fitted = UiRect.of(bounds.x() + (bounds.width() - w) * positionX,
                    bounds.y() + (bounds.height() - h) * positionY, w, h);
            validateBounds(fitted);
            return new Resolved(fitted, source);
        }

        double fx = imageAspect > boxAspect ? boxAspect / imageAspect : 1.0;
        double fy = imageAspect < boxAspect ? imageAspect / boxAspect : 1.0;
        double x = (1.0 - fx) * positionX;
        double y = (1.0 - fy) * positionY;
        return new Resolved(bounds, new Uv(
                mix(source.u0, source.u1, x), mix(source.v0, source.v1, y),
                mix(source.u0, source.u1, x + fx), mix(source.v0, source.v1, y + fy)));
    }

    /** The native sampler handles addressing; no shader-side modulo or additional geometry. */
    public Resolved resolve(UiRect bounds, int textureWidth, int textureHeight,
                            float renderScale, RhiSamplerSpec nativeSampling) {
        if (tile == null) return resolve(bounds, textureWidth, textureHeight);
        Objects.requireNonNull(bounds, "bounds");
        validateBounds(bounds);
        if (nativeSampling == null || textureWidth < 1 || textureHeight < 1
                || !Float.isFinite(renderScale) || !(renderScale > 0f))
            throw new IllegalArgumentException("Tiling requires valid native residency and scale");
        if (nativeSampling.u() == RhiSamplerSpec.Address.CLAMP_TO_EDGE
                && nativeSampling.v() == RhiSamplerSpec.Address.CLAMP_TO_EDGE)
            throw new IllegalArgumentException("Tiling requires repeat, mirror clamp or border addressing on at least one axis");
        double u0 = phase(tile.originX(), tile.width(), nativeSampling.u());
        double v0 = phase(tile.originY(), tile.height(), nativeSampling.v());
        double u1 = u0 + bounds.width() / ((double) tile.width() * renderScale);
        double v1 = v0 + bounds.height() / ((double) tile.height() * renderScale);
        return new Resolved(bounds, new TileUv(u0, v0, u1, v1));
    }

    private static double phase(double origin, double length, RhiSamplerSpec.Address address) {
        if (!address.periodic())
            return -origin / length;
        // Reduce logical lengths before division to preserve mirrored parity for distant origins.
        double period = address == RhiSamplerSpec.Address.REPEAT ? length : length * 2.0;
        double offset = -origin % period;
        return (offset < 0.0 ? offset + period : offset) / length;
    }

    private record TileUv(double u0, double v0, double u1, double v1) implements SampleUv {
        private TileUv {
            if (!Float.isFinite((float) u0) || !Float.isFinite((float) v0)
                    || !Float.isFinite((float) u1) || !Float.isFinite((float) v1)
                    || !((float) u1 > (float) u0) || !((float) v1 > (float) v0)
                    || Math.ulp((float) u0) >= 1f || Math.ulp((float) v0) >= 1f
                    || Math.ulp((float) u1) >= 1f || Math.ulp((float) v1) >= 1f)
                throw new IllegalArgumentException("Unrepresentable tile coordinates");
        }
    }

    public record Resolved(UiRect bounds, SampleUv uv) {
        public Resolved {
            Objects.requireNonNull(bounds, "bounds");
            Objects.requireNonNull(uv, "uv");
            validateBounds(bounds);
        }
    }

    private static double mix(double a, double b, double t) {
        if (t <= 0.0) return a;
        if (t >= 1.0) return b;
        return a + (b - a) * t;
    }

    private static void validateBounds(UiRect bounds) {
        float right = bounds.x() + bounds.width();
        float bottom = bounds.y() + bounds.height();
        if (!Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(right) || !Float.isFinite(bottom)
                || !(bounds.width() > 0f) || !(bounds.height() > 0f)
                || !(right > bounds.x()) || !(bottom > bounds.y())) {
            throw new IllegalArgumentException("Positive representable texture bounds required");
        }
    }

    private static void unit(double value) {
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException("Texture coordinate or position outside [0,1]");
        }
    }
}
