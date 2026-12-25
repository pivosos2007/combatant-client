/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

final class HotbarItemMotion {
    private static final float STEP = 20f;
    private static final float SWAY_RANGE = 34f;
    private static final float LIFT = 4f;
    private float track;
    private int selected = -1;
    private boolean using;
    private boolean swinging;
    private float swingPhase;
    private Object item;
    private float pressure;
    private float impulse;
    private float age;
    private float response;

    void reset() {
        selected = -1;
        item = null;
        using = swinging = false;
        swingPhase = pressure = impulse = age = response = 0f;
    }

    void advance(int slot, Object heldItem, boolean use, boolean swing, float phase, float seconds,
                 boolean actionResponse) {
        float dt = Math.max(0f, Math.min(seconds, 0.05f));
        if (selected < 0) {
            track = slot * STEP;
            selected = slot;
            item = heldItem;
            using = use;
            swinging = swing;
            swingPhase = phase;
            return;
        }
        if (selected != slot) {
            selected = slot;
            item = heldItem;
        } else if (item != heldItem) {
            item = heldItem;
            if (actionResponse) excite(0.26f);
        }
        // Integrate the selection track in small time steps so rapid retargeting preserves its current position.
        float remaining = dt;
        float target = slot * STEP;
        while (remaining > 0f) {
            float slice = Math.min(remaining, 1f / 120f);
            float distance = target - track;
            float speed = Math.max(distance > 0f ? 27.5f : 13.75f, Math.abs(distance) * 13.75f);
            track += Math.copySign(Math.min(Math.abs(distance), speed * slice), distance);
            remaining -= slice;
        }
        track = ScalarInterpolation.snapWithinIeee(track, target, 0.001f);
        if (actionResponse) {
            if (use != using) excite(use ? 0.18f : 0.14f);
            if (swing && (!swinging || phase + 0.001f < swingPhase)) excite(-0.10f);
            pressure = ScalarInterpolation.lerpClampedNativePrecision(pressure, use ? 1f : 0f,
                    (float) -Math.expm1(-dt * (use ? 24f : 11f)));
            age += dt;
            response = age >= 0.65f ? 0f : (float) (impulse * Math.exp(-9.5f * age) * Math.sin(33f * age));
        } else {
            pressure = impulse = age = response = 0f;
        }
        using = use;
        swinging = swing;
        swingPhase = phase;
    }

    private void excite(float amount) {
        impulse = amount;
        age = 0f;
    }

    float visualSlot() { return track / STEP; }

    private float weight(int slot) {
        float t = Math.max(0f, 1f - Math.abs(slot * STEP - track) / SWAY_RANGE);
        return t * t * t;
    }

    float lift(int slot) {
        return weight(slot) * LIFT + (slot == selected ? response * 12f - pressure * 0.6f : 0f);
    }

    float tilt(int slot, float strength) {
        return (slot * STEP - track) * 5f * strength * weight(slot)
                + (slot == selected ? response * 20f : 0f);
    }
}
