/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Controlled resolved straight ARGB presentation. The native owner decides whether and how to edit. */
@FunctionalInterface
public interface UiColorControl<S extends UiColorControl.Snapshot> extends UiValueControl<Integer, S> {
    enum Channel {
        HUE("hue"), ALPHA("alpha"), AREA("area");
        private final String scriptName;
        Channel(String scriptName) { this.scriptName = scriptName; }
        public String scriptName() { return scriptName; }
    }

    interface Snapshot extends UiValueControl.Snapshot<Integer> {
        String key();
        Channel channel();
        /** Hue hint when the resolved RGB has no chromatic hue; owned by the host. */
        double hueHint();
        boolean supportsAlpha();
        String onClick();
    }

    record State(String key, Integer value, Channel channel, double hueHint, boolean supportsAlpha,
                 String onClick, boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot {
        public State {
            requireFields(key, value, channel, hueHint, onClick);
        }
    }

    @Override
    default UiNodeSpec render(S snapshot) {
        Objects.requireNonNull(snapshot, "color snapshot");
        requireFields(snapshot.key(), snapshot.value(), snapshot.channel(), snapshot.hueHint(), snapshot.onClick());
        boolean blocked = snapshot.disabled() || snapshot.readOnly()
                || (snapshot.channel() == Channel.ALPHA && !snapshot.supportsAlpha());
        var activation = new UiButton.State(snapshot.key(), new UiButton.Actions(snapshot.onClick()),
                blocked, snapshot.reducedMotion());
        UiNodeSpec root = UiValueControl.super.render(snapshot);
        ButtonContract.validate(root, activation, UiButton.stateValues(activation));
        return root;
    }

    private static void requireFields(String key, Integer value, Channel channel, double hueHint, String action) {
        Objects.requireNonNull(key, "color key");
        Objects.requireNonNull(value, "resolved color");
        Objects.requireNonNull(channel, "color channel");
        if (!Double.isFinite(hueHint)) throw new IllegalArgumentException("Nonfinite color hue hint");
        if (action == null || action.isBlank()) throw new IllegalArgumentException("Blank color activation action");
    }
}
