/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ConfigValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;

import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/** Projects owner-thread scalar binding views into plain script snapshot values. */
public final class UiScriptSettingViews {
    private static final Pattern ACTION_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}");

    private UiScriptSettingViews() { }

    /** Null denotes an unavailable setting. Capture on the owner before handing props to the script lane. */
    public static Map<String, Object> snapshot(UiSettingBinding<?> binding) {
        var view = binding.read();
        if (view == null) return null;
        return Map.of("revision", view.revision(), "committed", view.committed(), "display", view.display(),
                "editing", view.editing(), "writable", view.writable());
    }

    /**
     * Mount once on a committed component. The component owns both the binding and registration.
     * The lexical primary-click argument is the displayed nonnegative model revision in canonical
     * decimal. A stale revision, unavailable setting or active draft cannot be toggled.
     * The model normalizes and publishes the edit through its existing setter.
     */
    public static UiSettingBinding<Boolean> openBooleanToggle(UiActionRegistry registry, UiComponentIdentity component,
            String name, ConfigValue<Boolean> model, BooleanSupplier available, BooleanSupplier writable) {
        if (!component.acceptsInput()) throw new IllegalArgumentException("Toggle requires a mounted component");
        var registrations = registry.scoped(component.owner());
        if (registrations.hasMounted(component, name)) throw new IllegalStateException("Mounted toggle already registered");
        var binding = UiSettingBinding.open(component.owner(), model, Boolean.class, available, writable);
        try {
            registrations.registerMounted(component, name, UiPointerEvent.class,
                    ref -> revision(ref.argument()) >= 0,
                    (context, pointer) -> pointer.button() == 0 && toggle(registry, context, binding));
            return binding;
        } catch (RuntimeException failure) {
            binding.close();
            throw failure;
        }
    }

    private static String reference(UiActionContext context) {
        return context.ref().key() + ":" + context.ref().argument();
    }

    private static boolean toggle(UiActionRegistry registry, UiActionContext context, UiSettingBinding<Boolean> binding) {
        String reference = reference(context);
        var capture = registry.capture(reference, context.node());
        long expected = revision(context.ref().argument());
        var view = binding.read();
        if (capture == null || view == null || !view.writable() || view.editing() || view.revision() != expected) return false;
        return binding.applyMountedActivation(registry, capture, context.node(), reference, expected,
                new UiSettingEditCommand.Bool(!view.committed())) == UiSettingBinding.Result.COMMITTED;
    }

    private static UiSettingEditCommand.Value numericProposal(Number value) {
        return switch (value) {
            case Integer i -> new UiSettingEditCommand.Int32(i);
            case Float f -> new UiSettingEditCommand.Float32(f);
            case Double d -> new UiSettingEditCommand.Float64(d);
            default -> throw new IllegalArgumentException("Unsupported numeric step proposal");
        };
    }

    /**
     * Mounts two primary-click actions on one committed component. The policies must be pure,
     * deterministic functions of the committed value, returning null when no step is available.
     * Their proposals are re-evaluated at dispatch, and ConfigValue.set owns normalization.
     * Policies are fixed for the mount; external inputs require a new authoritative view and
     * registration lifetime. Action names are distinct and reserved by this component's host.
     */
    public static <N extends Number> NumericStepper<N> openNumericStepper(UiActionRegistry registry,
            UiComponentIdentity component, String incrementName, String decrementName, ConfigValue<N> model,
            Class<N> type, BooleanSupplier available, BooleanSupplier writable,
            UnaryOperator<N> increment, UnaryOperator<N> decrement) {
        Objects.requireNonNull(registry);
        Objects.requireNonNull(component);
        Objects.requireNonNull(increment);
        Objects.requireNonNull(decrement);
        if (!Integer.class.equals(type) && !Float.class.equals(type) && !Double.class.equals(type)) {
            throw new IllegalArgumentException("Stepper requires an int, float or double binding");
        }
        if (incrementName == null || decrementName == null || incrementName.equals(decrementName)
                || !ACTION_NAME.matcher(incrementName).matches() || !ACTION_NAME.matcher(decrementName).matches()) {
            throw new IllegalArgumentException("Distinct mounted step action names required");
        }
        if (!component.acceptsInput()) throw new IllegalArgumentException("Stepper requires a mounted component");
        var registrations = registry.scoped(component.owner());
        if (registrations.hasMounted(component, incrementName) || registrations.hasMounted(component, decrementName)) {
            throw new IllegalStateException("Mounted step action already registered");
        }
        var binding = UiSettingBinding.open(component.owner(), model, type, available, writable);
        var stepper = new NumericStepper<>(binding, type, increment, decrement);
        boolean registeredIncrement = false;
        try {
            registrations.registerMounted(component, incrementName, UiPointerEvent.class,
                    ref -> revision(ref.argument()) >= 0,
                    (context, pointer) -> pointer.button() == 0 && stepper.step(registry, context, true));
            registeredIncrement = true;
            registrations.registerMounted(component, decrementName, UiPointerEvent.class,
                    ref -> revision(ref.argument()) >= 0,
                    (context, pointer) -> pointer.button() == 0 && stepper.step(registry, context, false));
            return stepper;
        } catch (RuntimeException failure) {
            try {
                if (registeredIncrement && component.acceptsInput()) registrations.unregisterMounted(component, incrementName);
            } finally { binding.close(); }
            throw failure;
        }
    }

    /** Owner-confined presentation and dispatch over the same binding and step policies. */
    public static final class NumericStepper<N extends Number> {
        private final UiSettingBinding<N> binding;
        private final Class<N> type;
        private final UnaryOperator<N> increment, decrement;

        private NumericStepper(UiSettingBinding<N> binding, Class<N> type,
                               UnaryOperator<N> increment, UnaryOperator<N> decrement) {
            this.binding = binding;
            this.type = type;
            this.increment = increment;
            this.decrement = decrement;
        }

        public UiSettingBinding<N> binding() { return binding; }

        /** Null hides unavailable values. An active edit or read-only model blocks both steps. */
        public Map<String, Object> snapshot() {
            var view = binding.read();
            if (view == null) return null;
            boolean writable = view.writable() && !view.editing();
            return Map.of("revision", view.revision(), "committed", view.committed(), "display", view.display(),
                    "editing", view.editing(), "writable", view.writable(),
                    "canIncrement", writable && proposal(view.committed(), true) != null,
                    "canDecrement", writable && proposal(view.committed(), false) != null);
        }

        private N proposal(N value, boolean up) {
            N next = (up ? increment : decrement).apply(value);
            if (next == null) return null;
            if (!type.isInstance(next) || !Double.isFinite(next.doubleValue())) {
                throw new IllegalArgumentException("Invalid numeric step proposal");
            }
            int direction = Double.compare(next.doubleValue(), value.doubleValue());
            return (up ? direction > 0 : direction < 0) ? next : null;
        }

        private boolean step(UiActionRegistry registry, UiActionContext context, boolean up) {
            String reference = reference(context);
            var capture = registry.capture(reference, context.node());
            long expected = revision(context.ref().argument());
            var view = binding.read();
            if (capture == null || view == null || !view.writable() || view.editing() || view.revision() != expected) return false;
            N next = proposal(view.committed(), up);
            return next != null && binding.applyMountedActivation(registry, capture, context.node(), reference,
                    expected, numericProposal(next)) == UiSettingBinding.Result.COMMITTED;
        }
    }

    private static long revision(String text) {
        if (text.isEmpty() || text.length() > 19 || text.length() > 1 && text.charAt(0) == '0') return -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return -1;
        }
        try { return Long.parseLong(text); }
        catch (NumberFormatException ignored) { return -1; }
    }
}
