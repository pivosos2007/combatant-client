/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Backend-neutral description of the inputs required by a blur/glass material.
 *
 * <p>The request contains no framebuffer or texture handles. The UI pass compiler
 * can group compatible requests, while the executor resolves the logical sources to backend
 * resources without leaking GL/Vulkan details into feature code.</p>
 */
public record UiBackdropRequest(SceneSource sceneSource,
                                UiUnderlayMode uiUnderlayMode,
                                BlurParameters sceneBlur,
                                BlurParameters uiBlur,
                                float sceneMix,
                                float uiMix,
                                @Nullable UiRect captureBounds,
                                @Nullable UiContentBlur spatialBackdrop) {
    /** Creates a request using the existing scalar blur profile. */
    public UiBackdropRequest(SceneSource sceneSource, UiUnderlayMode uiUnderlayMode,
                             BlurParameters sceneBlur, BlurParameters uiBlur,
                             float sceneMix, float uiMix, @Nullable UiRect captureBounds) {
        this(sceneSource, uiUnderlayMode, sceneBlur, uiBlur, sceneMix, uiMix, captureBounds, null);
    }
    public static final UiBackdropRequest NONE = new UiBackdropRequest(
            SceneSource.NONE,
            UiUnderlayMode.NONE,
            BlurParameters.NONE,
            BlurParameters.NONE,
            0.0f,
            0.0f,
            null
    );

    public UiBackdropRequest {
        sceneSource = sceneSource != null ? sceneSource : SceneSource.NONE;
        uiUnderlayMode = uiUnderlayMode != null ? uiUnderlayMode : UiUnderlayMode.NONE;
        sceneBlur = sceneBlur != null ? sceneBlur : BlurParameters.NONE;
        uiBlur = uiBlur != null ? uiBlur : BlurParameters.NONE;
        sceneMix = clamp01(sceneMix);
        uiMix = clamp01(uiMix);
        if (captureBounds != null && captureBounds.empty()) captureBounds = null;
        if (spatialBackdrop != null && (!spatialBackdrop.active()
                || (sceneSource != SceneSource.CURRENT_TARGET && sceneSource != SceneSource.CAPTURED_SCENE)
                || uiUnderlayMode != UiUnderlayMode.NONE || sceneBlur.enabled() || uiBlur.enabled()))
            throw new IllegalArgumentException("Spatial backdrop requires one active scene-only filter");

        if (sceneSource == SceneSource.NONE) {
            sceneBlur = BlurParameters.NONE;
            sceneMix = 0.0f;
        }
        if (uiUnderlayMode == UiUnderlayMode.NONE) {
            uiBlur = BlurParameters.NONE;
            uiMix = 0.0f;
        } else if (uiUnderlayMode == UiUnderlayMode.PASS_THROUGH) {
            // Pass-through must stay cheap: it never schedules a UI blur chain.
            uiBlur = BlurParameters.NONE;
        } else if (!uiBlur.enabled()) {
            uiBlur = sceneBlur.enabled() ? sceneBlur : BlurParameters.defaults();
        }
    }

    /**
     * Creates a scene-only spatial request. Full-frame sampling is independent of the final shape
     * bounds and must not be included in the scalar blur pyramid demand.
     */
    public static UiBackdropRequest spatialBlur(SceneSource source, @Nullable UiRect bounds, UiContentBlur filter) {
        return new UiBackdropRequest(source, UiUnderlayMode.NONE, BlurParameters.NONE,
                BlurParameters.NONE, 1f, 0f, bounds, Objects.requireNonNull(filter));
    }

    /** Blurs the accumulated color at the ordered draw boundary, including earlier UI. */
    public static UiBackdropRequest currentTargetBlur(@Nullable UiRect bounds,
                                                      UiBlurQuality quality,
                                                      float offsetPx) {
        BlurParameters blur = BlurParameters.of(quality, offsetPx);
        return new UiBackdropRequest(
                SceneSource.CURRENT_TARGET,
                UiUnderlayMode.NONE,
                blur,
                BlurParameters.NONE,
                1.0f,
                0.0f,
                bounds
        );
    }

    /** Existing liquid-glass semantics: use the scene captured before accumulated HUD/UI. */
    public static UiBackdropRequest capturedSceneGlass(@Nullable UiRect bounds,
                                                       UiBlurQuality quality,
                                                       float offsetPx) {
        return new UiBackdropRequest(
                SceneSource.CAPTURED_SCENE,
                UiUnderlayMode.NONE,
                BlurParameters.of(quality, offsetPx),
                BlurParameters.NONE,
                1.0f,
                0.0f,
                bounds
        );
    }

    /**
     * Liquid-glass semantics for a surface that must refract the color already accumulated in the
     * active UI target at its exact ordered draw boundary. The executor snapshots the target before
     * drawing the glass, so the material never samples from the attachment it is writing to.
     */
    public static UiBackdropRequest currentTargetGlass(@Nullable UiRect bounds,
                                                       UiBlurQuality quality,
                                                       float offsetPx) {
        return new UiBackdropRequest(
                SceneSource.CURRENT_TARGET,
                UiUnderlayMode.NONE,
                BlurParameters.of(quality, offsetPx),
                BlurParameters.NONE,
                1.0f,
                0.0f,
                bounds
        );
    }

    /**
     * Stacked optics keep captured-world blur distinct from the already-composited UI.
     * A current-target snapshot is only taken by the batcher when glass regions overlap.
     */
    public static UiBackdropRequest stackedGlass(@Nullable UiRect bounds,
                                                 UiBlurQuality quality,
                                                 float offsetPx) {
        return new UiBackdropRequest(SceneSource.STACKED_LENSES, UiUnderlayMode.NONE,
                BlurParameters.of(quality, offsetPx), BlurParameters.NONE, 1.0f, 0.0f, bounds);
    }

    /**
     * Liquid-glass semantics for UI-native surfaces: the already accumulated UI underlay is the
     * optical scene itself. Both the sharp refraction/rim source and the prepared blur therefore
     * come from UI content instead of the pre-HUD world capture.
     */
    public static UiBackdropRequest uiUnderlayGlass(@Nullable UiRect bounds,
                                                    UiBlurQuality quality,
                                                    float offsetPx) {
        return new UiBackdropRequest(
                SceneSource.UI_UNDERLAY,
                UiUnderlayMode.NONE,
                BlurParameters.of(quality, offsetPx),
                BlurParameters.NONE,
                1.0f,
                0.0f,
                bounds
        );
    }

    /** Cheap backdrop blur: sample only the scene captured before HUD/UI, with no glass material. */
    public static UiBackdropRequest capturedSceneBlur(@Nullable UiRect bounds,
                                                      UiBlurQuality quality,
                                                      float offsetPx) {
        return capturedSceneGlass(bounds, quality, offsetPx);
    }

    public UiBackdropRequest withUiUnderlay(UiUnderlayMode mode,
                                            @Nullable BlurParameters blur,
                                            float mix) {
        return new UiBackdropRequest(
                sceneSource,
                mode,
                sceneBlur,
                blur,
                sceneMix,
                mix,
                captureBounds, spatialBackdrop
        );
    }

    public UiBackdropRequest withCaptureBounds(@Nullable UiRect bounds) {
        return new UiBackdropRequest(
                sceneSource,
                uiUnderlayMode,
                sceneBlur,
                uiBlur,
                sceneMix,
                uiMix,
                bounds, spatialBackdrop
        );
    }

    /** Requests that depend on preceding target writes cannot share an arbitrary draw boundary. */
    public boolean requiresOrderedTargetRead() {
        return sceneSource == SceneSource.CURRENT_TARGET || sceneSource == SceneSource.STACKED_LENSES;
    }

    public boolean requiresCapturedScene() {
        return sceneSource == SceneSource.CAPTURED_SCENE || sceneSource == SceneSource.STACKED_LENSES;
    }

    public boolean requiresUiUnderlayCapture() {
        return sceneSource == SceneSource.UI_UNDERLAY || uiUnderlayMode != UiUnderlayMode.NONE;
    }

    public boolean usesUiUnderlayAsScene() {
        return sceneSource == SceneSource.UI_UNDERLAY;
    }

    /** The scene and UI-mix chains need simultaneously readable results in distinct scratch domains. */
    public boolean requiresIndependentUnderlayBlur() {
        return usesUiUnderlayAsScene() && sceneBlur.enabled()
                && uiUnderlayMode == UiUnderlayMode.BLUR;
    }

    /** Compatibility key for sharing one capture/blur preparation across adjacent effects. */
    public boolean compatibleInputs(UiBackdropRequest other) {
        return other != null
                && sceneSource == other.sceneSource
                && uiUnderlayMode == other.uiUnderlayMode
                && sceneBlur.equals(other.sceneBlur)
                && uiBlur.equals(other.uiBlur)
                && Objects.equals(spatialBackdrop, other.spatialBackdrop);
    }

    public enum SceneSource {
        /** Base scene plus the bounded composited snapshot of earlier glass surfaces. */
        STACKED_LENSES,
        NONE,
        /** Scene/target captured before HUD/UI accumulation. */
        CAPTURED_SCENE,
        /** Color accumulated in the active target before this ordered effect. */
        CURRENT_TARGET,
        /** UI accumulated into the dedicated underlay target for this deferred layer. */
        UI_UNDERLAY
    }

    public enum UiUnderlayMode {
        NONE,
        PASS_THROUGH,
        BLUR
    }

    public record BlurParameters(boolean enabled,
                                 UiBlurQuality quality,
                                 float offsetPx) {
        public static final BlurParameters NONE = new BlurParameters(
                false,
                UiBlurQuality.MEDIUM,
                1.0f
        );

        public BlurParameters {
            quality = quality != null ? quality : UiBlurQuality.MEDIUM;
            offsetPx = Float.isFinite(offsetPx)
                    ? Math.max(0.0f, offsetPx)
                    : 1.0f;
        }

        public static BlurParameters of(UiBlurQuality quality, float offsetPx) {
            return new BlurParameters(true, quality, offsetPx);
        }

        public static BlurParameters defaults() {
            return of(UiBlurQuality.MEDIUM, 1.0f);
        }
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value)) return 0.0f;
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
