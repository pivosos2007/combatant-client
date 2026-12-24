/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import net.minecraft.util.Mth;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.ActionBind;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;

@ModuleInfo(
        id = "zoom",
        displayName = "Zoom",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.zoom.description")
public final class Zoom extends Module {
    private static final String ACTION_ZOOM_HOLD = "zoom_hold";
    private static final float EPSILON = 0.0005f;
    private static final float MAX_DIVISOR = 50.0f;

    @BindSetting @SettingId(ACTION_ZOOM_HOLD) private final ActionBind zoomHoldAction = new ActionBind(new KeyBindValue(ACTION_ZOOM_HOLD, "C"), BindMode.HOLD);
    @SettingId private final NumberValue<Float> zoomDivisor = new NumberValue<Float>("zoom_divisor", 4.0f, 1.0f, 30.0f);
    @SettingId("animation") private final EnumValue<AnimationMode> animation = new EnumValue<>("zoom_animation", AnimationMode.EASE_OUT_CUBIC, AnimationMode.values());
    @SettingId("smooth_in") private final NumberValue<Float> smoothIn = new NumberValue<Float>("zoom_smooth_in", 0.25f, 0.0f, 1.0f);
    @SettingId("smooth_out") private final NumberValue<Float> smoothOut = new NumberValue<Float>("zoom_smooth_out", 0.25f, 0.0f, 1.0f);
    @SettingId("sensitivity_percent") private final NumberValue<Integer> sensitivityPercent = new NumberValue<Integer>("zoom_sensitivity_percent", 100, 0, 100);
    @SettingId("scroll_zoom") private final BooleanValue scrollZoom = new BooleanValue("zoom_scroll", false);
    @SettingId("scroll_step_percent") private final NumberValue<Integer> scrollStepPercent = new NumberValue<Integer>("zoom_scroll_step_percent", 15, 5, 50).visibleWhen(scrollZoom::get);

    private boolean zooming;
    private float progress;
    private float currentDivisor = 1.0f;
    private float scrollFactor = 1.0f;

    @Override
    public void onFrame(float tickDelta) {
        boolean held = zoomHoldAction.isHeld();
        zooming = held;

        float targetProgress = held ? 1.0f : 0.0f;
        float smooth = Math.clamp(held ? smoothIn.get() : smoothOut.get(), 0.0f, 1.0f);
        if (smooth <= EPSILON) {
            progress = targetProgress;
        } else {
            float dt = FastFps.frameTiming().frameDeltaSeconds();
            float speed = Mth.lerp(smooth, 5.0f, 28.0f);
            progress = ScalarInterpolation.stepByRateIeee(progress, targetProgress, dt, speed);
            progress = ScalarInterpolation.snapWithinIeee(progress, targetProgress, 0.001f);
        }

        progress = ScalarInterpolation.clampUnitIeee(progress);
        // Forget the scrolled level only once fully zoomed out, so releasing the key does not jump.
        if (!held && progress <= EPSILON) scrollFactor = 1.0f;

        float targetDivisor = Math.clamp(zoomDivisor.get() * scrollFactor, 1.0f, MAX_DIVISOR);
        float eased = animation.get().apply(progress);
        currentDivisor = Math.max(1.0f, ScalarInterpolation.lerpClampedNativePrecision(1.0f, targetDivisor, eased));
    }

    @Override
    public void onDisable() {
        zooming = false;
        progress = 0.0f;
        currentDivisor = 1.0f;
        scrollFactor = 1.0f;
    }

    /** Mouse wheel while the zoom key is held; returns true when the scroll was used (hotbar stays put). */
    public boolean onScroll(double vertical) {
        if (!isEnabled() || !scrollZoom.get() || !zooming || vertical == 0.0) return false;
        float step = 1.0f + scrollStepPercent.get() / 100.0f;
        float next = vertical > 0.0 ? scrollFactor * step : scrollFactor / step;
        scrollFactor = Math.clamp(next, 1.0f / zoomDivisor.get(), MAX_DIVISOR / zoomDivisor.get());
        return true;
    }

    public boolean isZooming() {
        return zooming;
    }

    public boolean shouldApplyZoom() {
        return zooming || currentDivisor > 1.0005f || progress > EPSILON;
    }

    public float getZoomDivisor() {
        return Math.max(1.0f, currentDivisor);
    }

    public float getSensitivityPercent() {
        return Math.clamp(sensitivityPercent.get(), 0, 100);
    }

    public enum AnimationMode {
        LINEAR,
        SMOOTHSTEP,
        EASE_IN_CUBIC,
        EASE_OUT_CUBIC,
        EASE_IN_OUT_CUBIC,
        EASE_OUT_BACK,
        EASE_IN_BACK;

        public float apply(float value) {
            return switch (this) {
                case LINEAR -> ScalarInterpolation.clampUnitIeee(value);
                case SMOOTHSTEP -> Easing.SMOOTHSTEP.applyClampedIeee(value);
                case EASE_IN_CUBIC -> Easing.IN_CUBIC.applyClampedIeee(value);
                case EASE_OUT_CUBIC -> Easing.OUT_CUBIC.applyClampedIeee(value);
                case EASE_IN_OUT_CUBIC -> Easing.IN_OUT_CUBIC.applyClampedIeee(value);
                case EASE_OUT_BACK -> Easing.OUT_BACK.applyBackClampedIeee(value, 0.95f);
                case EASE_IN_BACK -> Easing.IN_BACK.applyBackClampedIeee(value, 0.95f);
            };
        }
    }
}
