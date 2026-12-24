/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentTypedStateTest {
    private static final String KEY = "@component:5:Outer:1:a:";
    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        return runtime;
    }

    @Test void doubleGraphPublishesOnlyChangedResults() {
        var a = UiComponentIdentity.doubleState(2.5);
        var b = UiComponentIdentity.doubleState(1.5);
        var unrelated = UiComponentIdentity.booleanState(false);
        var calls = new AtomicInteger();
        var sum = UiComponentIdentity.derivedDoubleState(a, b, (x, y) -> { calls.incrementAndGet(); return x + y; });
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var projections = new AtomicInteger();
            runtime.bindComponentDouble(c, sum, "intrinsicWidth", x -> { projections.incrementAndGet(); return x; });
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(unrelated).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(a).set(3.5); c.state(b).set(.5);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(2, calls.get()); assertEquals(1, projections.get());
            c.state(b).set(2.5);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(6f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void conditionalDoesNotEvaluateInactiveBranchAndRecoversAfterSwitchFailure() {
        var flag = UiComponentIdentity.booleanState(false);
        var input = UiComponentIdentity.doubleState(0);
        var safe = UiComponentIdentity.doubleState(.25);
        var calls = new AtomicInteger();
        var risky = UiComponentIdentity.derivedDoubleState(input, x -> {
            calls.incrementAndGet(); if (x == 0) throw new IllegalArgumentException("bad branch"); return x;
        });
        var selected = UiComponentIdentity.selectDoubleState(flag, risky, safe);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, selected, "opacity", x -> x);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(0, calls.get());
            c.state(input).set(-1); c.state(input).set(0);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(0, calls.get());
            c.state(flag).set(true);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
            c.state(input).set(.75);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.75f, runtime.root().props().number("opacity", -1));
            c.state(flag).set(false);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void signedZeroAndNaNPayloadRetainEffectiveStateRevision() {
        var input = UiComponentIdentity.doubleState(0.0);
        var derived = UiComponentIdentity.derivedDoubleState(input, x -> x);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var d = c.state(derived);
            long rev = d.revision();
            c.state(input).set(-0.0);
            assertEquals(rev + 1, d.revision());
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(d.get()));
            c.state(input).set(Double.longBitsToDouble(0x7ff8000000000001L));
            assertEquals(rev + 2, d.revision());
            c.state(input).set(Double.longBitsToDouble(0x7ff8000000000002L));
            assertEquals(rev + 3, d.revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void floatOverflowRejectedAndBooleanMappingSharesPublicationQueue() {
        var input = UiComponentIdentity.doubleState(Double.MAX_VALUE);
        var flag = UiComponentIdentity.booleanState(false);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, input, "intrinsicWidth", x -> x);
            runtime.bindComponentBoolean(c, flag, "opacity", .8f, .2f);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(input).set(10.5); c.state(flag).set(true);
            assertEquals(2, runtime.flushComponentStateBindings());
            assertEquals(10.5f, runtime.root().props().number("intrinsicWidth", -1));
            assertEquals(.8f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void typedColorAndVectorCellsPreserveBitsSubscriptionsAndOwnerLifetime() {
        var colorKey = UiComponentIdentity.colorState(0x80112233);
        var v2Key = UiComponentIdentity.vector2State(1.0f, -0.0f);
        var v3Key = UiComponentIdentity.vector3State(0.25f, 0.5f, 0.75f);
        var v4Key = UiComponentIdentity.vector4State(1.0f, 2.0f, 3.0f, 4.0f);
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            var component = runtime.root().componentIdentities().getFirst();
            var color = component.state(colorKey);
            var v2 = component.state(v2Key);
            var v3 = component.state(v3Key);
            var v4 = component.state(v4Key);
            assertEquals(0x80112233, color.get());
            assertEquals(1.0f, v2.x());
            assertEquals(Float.floatToRawIntBits(-0.0f), Float.floatToRawIntBits(v2.y()));
            assertEquals(0.75f, v3.z());
            assertEquals(4.0f, v4.w());
            assertFalse(color.set(0x80112233));
            assertTrue(color.set(0xFF112233));
            assertTrue(color.set(0x7F112233));
            assertEquals(0x7F112233, color.get());
            assertFalse(v2.set(1.0f, -0.0f));
            assertTrue(v2.set(-0.0f, 0.5f));
            assertEquals(Float.floatToRawIntBits(-0.0f), Float.floatToRawIntBits(v2.x()));
            assertThrows(IllegalArgumentException.class, () -> v2.set(Float.NaN, 0f));
            assertThrows(IllegalArgumentException.class, () -> v3.set(0f, Float.POSITIVE_INFINITY, 0f));
            assertThrows(IllegalArgumentException.class, () -> v4.set(0f, 0f, 0f, Float.NaN));
            assertThrows(IllegalArgumentException.class,
                    () -> component.state(UiComponentIdentity.vector2State(Float.NaN, 0f)));

            var colorReceipt = color.subscribe(component.owner());
            var vectorReceipt = v3.subscribe(component.owner());
            assertTrue(colorReceipt.hasChanges());
            assertTrue(vectorReceipt.hasChanges());
            long colorRevision = colorReceipt.revision();
            assertTrue(colorReceipt.acknowledge(colorRevision));
            assertFalse(colorReceipt.hasChanges());
            assertTrue(color.set(0x80112234));
            assertFalse(colorReceipt.acknowledge(colorRevision));
            assertTrue(colorReceipt.hasChanges());
            assertTrue(v3.set(0.5f, 0.5f, 0.5f));
            long vectorRevision = vectorReceipt.revision();
            assertFalse(v3.set(0.5f, 0.5f, 0.5f));
            assertTrue(vectorReceipt.acknowledge(vectorRevision));
            assertFalse(vectorReceipt.hasChanges());

            runtime.setTree(UiNodeSpec.fromDetachedSnapshot("@component:5:Other:1:b:", UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "opacity", 0f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            assertFalse(colorReceipt.isActive());
            assertFalse(vectorReceipt.isActive());
            assertThrows(IllegalStateException.class, color::get);
            assertThrows(IllegalStateException.class, v3::z);
            var fresh = runtime.root().componentIdentities().getFirst();
            assertEquals(0x80112233, fresh.state(colorKey).get());
            assertEquals(0.5f, fresh.state(v3Key).y());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void exactLongProjectionDoesNotRoundBeforeMapping() {
        var input = UiComponentIdentity.longState(Long.MAX_VALUE);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentFloat(c, input, "opacity", x -> (x & 1L) == 1L ? 1 : 0);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(input).set(Long.MAX_VALUE - 1);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(0f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }
}
