/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.*;
import static org.junit.jupiter.api.Assertions.*;

class UiMountedScalarBindingTest {
    private static final String A = "@component:3:Row:1:a:", B = "@component:3:Row:1:b:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> VALUE =
            UiComponentIdentity.doubleState(.2);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> WIDTH =
            UiComponentIdentity.doubleState(10, LOGICAL_PX);
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.BooleanField("enabled", UiComponentIdentity.booleanState(true)),
            new UiMountedState.DoubleField("value", VALUE),
            new UiMountedState.DoubleField("width", WIDTH));
    private static final UiMountedState.ScalarBinding ALPHA = STATE.scalarBinding(RUNTIME_OPACITY,
            compile(1, Instruction.input(0), Instruction.constant(2), Instruction.binary(MULTIPLY, 0, 1)), 1);
    private static final UiMountedState.ScalarBinding SIZE = STATE.scalarBinding(INTRINSIC_WIDTH,
            compile(new Unit[]{LOGICAL_PX}, Instruction.input(0)), 2);

    private static OwnerScope sources() {
        var owner = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        new UiScriptSources().start(owner);
        return owner;
    }

    private static UiNodeSpec root(String key, UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(key, kind,
                UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f, "intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiNode node) { return node.componentIdentities().getFirst(); }
    private static float alpha(UiNode node) { return node.props().number("runtimeOpacity", -1); }
    private static float width(UiNode node) { return node.props().number("intrinsicWidth", -1); }

    @Test void existingMountedWriteUpdatesNativeExpressionsWithoutScriptExecution() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(A, UiNodeType.SHAPE));
                var c = component(runtime.root());
                var mounted = STATE.bind(c);
                var writer = mounted.bindScalar(runtime, ALPHA);
                assertSame(writer, mounted.bindScalar(runtime, ALPHA));
                mounted.bindScalar(runtime, SIZE);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, alpha(runtime.root()));
                assertEquals(10f, width(runtime.root()));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(c.instanceId(), observed.revision(), 1, .3));
                assertEquals(STALE, mounted.writeDouble(c.instanceId(), observed.revision(), 1, .9));
                var next = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(c.instanceId(), next.revision(), 2, 25));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, alpha(runtime.root()));
                assertEquals(25f, width(runtime.root()));
                assertFalse(writer.publish());
                assertEquals(.3, c.state(VALUE).get());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void stableDeclarationReusesWriterAcrossReplacementButNotRetirement() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(root(A, UiNodeType.SHAPE), root(B, UiNodeType.SHAPE)));
                var a = component(runtime.root().children().get(0));
                var b = component(runtime.root().children().get(1));
                var av = STATE.bind(a);
                var bv = STATE.bind(b);
                var aw = av.bindScalar(runtime, ALPHA);
                var bw = bv.bindScalar(runtime, ALPHA);
                assertNotSame(aw, bw);
                a.state(VALUE).set(.1);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.2f, alpha(runtime.root().children().get(0)));
                assertEquals(.4f, alpha(runtime.root().children().get(1)));
                runtime.setTree(UiNodeSpec.root(root(B, UiNodeType.SHAPE), root(A, UiNodeType.IMAGE)));
                assertSame(a, component(runtime.root().children().get(1)));
                assertSame(aw, STATE.bind(a).bindScalar(runtime, ALPHA));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.2f, alpha(runtime.root().children().get(1)));
                runtime.setTree(root(B, UiNodeType.SHAPE));
                assertFalse(aw.isActive());
                assertThrows(IllegalStateException.class, () -> av.bindScalar(runtime, ALPHA));
                runtime.setTree(root(A, UiNodeType.SHAPE));
                var replacement = STATE.bind(component(runtime.root()));
                assertNotSame(aw, replacement.bindScalar(runtime, ALPHA));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, alpha(runtime.root()));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void validatesDeclarationFieldTypeUnitsAndOwner() {
        var identity = compile(1, Instruction.input(0));
        assertThrows(IllegalArgumentException.class, () -> STATE.scalarBinding(RUNTIME_OPACITY, identity, 0));
        assertThrows(IllegalArgumentException.class, () -> STATE.scalarBinding(RUNTIME_OPACITY, identity, -1));
        assertThrows(IllegalArgumentException.class, () -> STATE.scalarBinding(RUNTIME_OPACITY, identity, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> STATE.scalarBinding(INTRINSIC_WIDTH, identity, 1));
        var wrongUnit = STATE.scalarBinding(RUNTIME_OPACITY, identity, 2);
        try (var services = sources()) {
            var runtime = new UiRuntime(); var foreign = new UiRuntime();
            try {
                runtime.setTree(root(A, UiNodeType.SHAPE));
                foreign.setTree(root(B, UiNodeType.SHAPE));
                var mounted = STATE.bind(component(runtime.root()));
                var other = new UiMountedState.Definition(new UiMountedState.DoubleField("value", VALUE));
                var foreignDeclaration = other.scalarBinding(RUNTIME_OPACITY, identity, 0);
                assertThrows(IllegalArgumentException.class, () -> mounted.bindScalar(runtime, foreignDeclaration));
                assertThrows(IllegalArgumentException.class, () -> mounted.bindScalar(runtime, wrongUnit));
                assertThrows(IllegalArgumentException.class, () -> mounted.bindScalar(foreign, ALPHA));
                var writer = mounted.bindScalar(runtime, ALPHA);
                assertThrows(IllegalArgumentException.class, () -> mounted.bindScalar(foreign, ALPHA));
                writer.close();
                assertThrows(IllegalStateException.class, () -> mounted.bindScalar(runtime, ALPHA));
            } finally { foreign.releaseDocument(); runtime.releaseDocument(); }
        }
    }

    @Test void retiredProjectionRejectsNewAdmissionWhileExistingWriterHasDocumentLifetime() {
        var runtime = new UiRuntime();
        try {
            UiMountedState.Binding mounted;
            try (var services = sources()) {
                runtime.setTree(root(A, UiNodeType.SHAPE));
                mounted = STATE.bind(component(runtime.root()));
                mounted.bindScalar(runtime, ALPHA);
            }
            assertNull(mounted.view().snapshot());
            assertThrows(IllegalStateException.class, () -> mounted.bindScalar(runtime, SIZE));
            component(runtime.root()).state(VALUE).set(.35);
            runtime.layout(null, 0, 0, 100, 100);
            assertEquals(.7f, alpha(runtime.root()));
            assertEquals(1f, width(runtime.root()));
        } finally { runtime.releaseDocument(); }
    }
}
